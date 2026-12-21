package com.piggyemul.n3ds.az

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.piggyemul.n3ds.Drivers
import com.piggyemul.n3ds.Library
import java.io.File

/**
 * "일반 실행" 모드: Azahar 코어(JIT)로 게임 하나를 별도 프로세스(:az)에서 돌린다.
 * 롬은 SD카드에 그대로 두고, 이 프로세스에서 연 fd 경로(/proc/self/fd/N)로 엔진에 넘긴다.
 * 두 번째 화면이 있는 기기(RP 듀오 등)는 아래 화면을 그쪽에 띄운다.
 */
class AzActivity : Activity(), AzNative.Listener {
    private var rom: ParcelFileDescriptor? = null
    private var emuThread: Thread? = null
    private var second: Presentation? = null
    private lateinit var status: TextView
    private var driverLabel = ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        when (intent.getStringExtra("orientation")) {
            "portrait" -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            "landscape" -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val user = AzConfig.userDir(this)
        AzConfig.write(this, intent.getStringExtra("key"), intent.getStringExtra("titleId"), secondDisplay() != null)
        AzNative.portrait = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        AzNative.listener = this
        AzNative.load(user.absolutePath)
        AzNative.init()
        val driver = Drivers.selected(this, intent.getStringExtra("key"))
        val custom = AzNative.initializeGpuDriver(
            applicationInfo.nativeLibraryDir + "/",
            driver?.parentFile?.absolutePath?.plus("/") ?: "",
            driver?.name ?: "",
        )
        driverLabel = when {
            driver == null -> "기기 기본 드라이버"
            custom -> "드라이버: " + (driver.parentFile?.name ?: driver.name)
            else -> "드라이버를 못 불러와 기기 기본으로 실행"
        }

        val root = FrameLayout(this)
        val view = SurfaceView(this)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {}
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) = AzNative.surfaceChanged(h.surface)
            override fun surfaceDestroyed(h: SurfaceHolder) = AzNative.surfaceChanged(null)
        })
        view.setOnTouchListener { _, e -> touch(false, e) }
        root.addView(view)
        status = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt()); textSize = 14f; setPadding(24, 16, 24, 16)
            setBackgroundColor(0x99000000.toInt())
        }
        root.addView(status, FrameLayout.LayoutParams(-2, -2))
        setContentView(root)
        status.text = driverLabel
        status.postDelayed({ if (status.text == driverLabel) status.visibility = View.GONE }, 4000)
        hideBars()
        showSecondScreen()

        val path = openRom() ?: run { finish(); return }
        emuThread = Thread({ AzNative.run(path) }, "PiggyAzEmu").apply { start() }
    }

    /** SD카드 롬(content URI)을 열어 두고 엔진이 읽을 경로를 준다. "!"는 엔진에 "그대로 쓰는 경로"라는 표시. */
    private fun openRom(): String? {
        val source = intent.getStringExtra("rom") ?: return null
        val uri = Uri.parse(source)
        return try {
            when (uri.scheme) {
                "content" -> {
                    rom = contentResolver.openFileDescriptor(uri, "r")
                    "!/proc/self/fd/" + rom!!.fd
                }
                "file" -> "!" + uri.path
                else -> "!$source"
            }
        } catch (e: Exception) {
            Log.e(TAG, "롬을 열 수 없음: $source", e)
            null
        }
    }

    private fun secondDisplay(): Display? {
        val displays = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val own = display?.displayId ?: Display.DEFAULT_DISPLAY
        return displays.displays.firstOrNull { it.displayId != own }
    }

    private fun showSecondScreen() {
        val other = secondDisplay() ?: return
        val p = Presentation(this, other, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val view = SurfaceView(p.context)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {}
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) = AzNative.secondarySurfaceChanged(h.surface)
            override fun surfaceDestroyed(h: SurfaceHolder) = AzNative.secondarySurfaceChanged(null)
        })
        view.setOnTouchListener { _, e -> touch(true, e) }
        p.setContentView(view)
        p.show()
        second = p
    }

    private fun touch(secondary: Boolean, e: MotionEvent): Boolean {
        val action = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> 1
            MotionEvent.ACTION_MOVE -> 2
            else -> return false
        }
        AzNative.touch(secondary, e.x, e.y, action)
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val button = BUTTONS[event.keyCode] ?: return super.dispatchKeyEvent(event)
        if (event.repeatCount > 0) return true
        when (event.action) {
            KeyEvent.ACTION_DOWN -> AzNative.button(button, true)
            KeyEvent.ACTION_UP -> AzNative.button(button, false)
        }
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK == 0 || event.action != MotionEvent.ACTION_MOVE) {
            return super.dispatchGenericMotionEvent(event)
        }
        AzNative.stick(STICK_LEFT, event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))
        AzNative.stick(STICK_C, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ))
        hat(event.getAxisValue(MotionEvent.AXIS_HAT_X), DPAD_LEFT, DPAD_RIGHT)
        hat(event.getAxisValue(MotionEvent.AXIS_HAT_Y), DPAD_UP, DPAD_DOWN)
        return true
    }

    private fun hat(v: Float, neg: Int, pos: Int) {
        AzNative.button(neg, v < -0.5f)
        AzNative.button(pos, v > 0.5f)
    }

    override fun onPause() {
        super.onPause()
        AzNative.pause(true)
    }

    override fun onResume() {
        super.onResume()
        AzNative.pause(false)
        hideBars()
    }

    override fun onDestroy() {
        AzNative.stop()
        emuThread?.join(3000)
        second?.dismiss()
        rom?.close()
        super.onDestroy()
        // 엔진은 프로세스당 한 번만 깨끗하게 켜지므로 게임이 끝나면 프로세스째 정리
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onExit(result: Int) {
        Log.i(TAG, "엔진 종료: $result")
        runOnUiThread { if (!isFinishing) finish() }
    }

    override fun onProgress(stage: Int, value: Int, max: Int) {
        runOnUiThread {
            // 0 준비, 1 불러오기, 2 빌드(셰이더), 3 완료 (VideoCore::LoadCallbackStage)
            if (stage >= 3 || max <= 0) {
                status.visibility = View.GONE
            } else {
                status.visibility = View.VISIBLE
                status.text = "셰이더 준비 중 $value/$max"
            }
        }
    }

    private fun hideBars() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        private const val TAG = "PiggyAz"
        // Azahar 버튼 번호 (NativeLibrary.ButtonType)
        const val A = 700; const val B = 701; const val X = 702; const val Y = 703
        const val START = 704; const val SELECT = 705; const val HOME = 706
        const val ZL = 707; const val ZR = 708
        const val DPAD_UP = 709; const val DPAD_DOWN = 710; const val DPAD_LEFT = 711; const val DPAD_RIGHT = 712
        const val STICK_LEFT = 713; const val STICK_C = 718
        const val L = 773; const val R = 774

        val BUTTONS = mapOf(
            KeyEvent.KEYCODE_BUTTON_A to A, KeyEvent.KEYCODE_BUTTON_B to B,
            KeyEvent.KEYCODE_BUTTON_X to X, KeyEvent.KEYCODE_BUTTON_Y to Y,
            KeyEvent.KEYCODE_BUTTON_L1 to L, KeyEvent.KEYCODE_BUTTON_R1 to R,
            KeyEvent.KEYCODE_BUTTON_L2 to ZL, KeyEvent.KEYCODE_BUTTON_R2 to ZR,
            KeyEvent.KEYCODE_BUTTON_START to START, KeyEvent.KEYCODE_BUTTON_SELECT to SELECT,
            KeyEvent.KEYCODE_BUTTON_MODE to HOME,
            KeyEvent.KEYCODE_DPAD_UP to DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN to DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT to DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT to DPAD_RIGHT,
        )
    }
}
