package com.piggyemul.n3ds.az

import com.piggyemul.n3ds.L as Tr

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
import com.piggyemul.n3ds.Options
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
    private lateinit var fps: TextView
    private val fpsTick = object : Runnable {
        override fun run() {
            val r = AzNative.perfStats()
            // 리컴파일 실행(엔진 상태 표시)과 같은 글: "60 fps · 100% · 45°C"
            if (r.size >= 3) {
                var line = "${Math.round(r[1])} fps · ${Math.round(r[2] * 100)}%"
                try {
                    val milli = java.io.File("/sys/class/thermal/thermal_zone0/temp").readText().trim().toLong()
                    line += " · ${milli / 1000}°C"
                } catch (_: Exception) {}
                fps.text = line
            }
            fps.postDelayed(this, 1000)
        }
    }
    private var driverLabel = ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        when (intent.getStringExtra("orientation")) {
            "portrait" -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            "landscape" -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val user = AzConfig.userDir(this)
        AzConfig.copyLog(this)
        AzConfig.recoverShaderCache(this)
        val gameKey = intent.getStringExtra("key")
        val notice = AzConfig.write(this, gameKey, intent.getStringExtra("titleId"), secondDisplay() != null,
            intent.getIntExtra("regions", -1), intent.getIntExtra("n3ds", 0))
        loadButtons()
        deadZone = (Options.get(this, gameKey, Options.DEAD_ZONE).toIntOrNull() ?: 10) / 100f
        AzNative.portrait = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        AzNative.listener = this
        // RF 코어(아드레노 전용 튜닝)는 앱에 든 Turnip이나 Azahar용 Turnip + Vulkan일 때만. 기기 기본 드라이버와는 화면이 깨지는 게임이 있다
        // (사용자 결정 2026-12-23: 기본은 기기 기본 드라이버 + 정식 코어).
        AzNative.load(user.absolutePath,
            Options.get(this, gameKey, Options.RENDERER) != "opengl" && Drivers.wantsRfCore(this, Options.driver(this, gameKey)))
        AzNative.init()
        // "!"는 엔진에 사용자 폴더 기준이 아닌 실제 경로라는 표시
        AzNative.setTextureDirs("!" + AzConfig.dumpDir(this).absolutePath + "/", "!" + AzConfig.loadDir(this).absolutePath + "/")
        cheatsFile = com.piggyemul.n3ds.cheats.Cheats.file(this, gameKey)
        cheatsStamp = cheatsFile?.lastModified() ?: 0L
        com.piggyemul.n3ds.Ui.load(this)
        AzNative.setMicAllowed(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED)
        @Suppress("DEPRECATION") AzNative.setRotation(windowManager.defaultDisplay.rotation)
        AzNative.setCheatsDir("!" + com.piggyemul.n3ds.cheats.Cheats.dir(this).apply { mkdirs() }.absolutePath + "/")
        AzNative.setSystemInfo(Options.get(this, gameKey, Options.LANGUAGE).toIntOrNull() ?: -1, Options.name(this))
        val driver = Drivers.selected(this, intent.getStringExtra("key"))
        val custom = AzNative.initializeGpuDriver(
            applicationInfo.nativeLibraryDir + "/",
            driver?.parentFile?.absolutePath?.plus("/") ?: "",
            driver?.name ?: "",
        )
        driverLabel = when {
            driver == null -> Tr.t("기기 기본 드라이버")
            custom -> Tr.t("드라이버: ") + (driver.parentFile?.name ?: driver.name)
            else -> Tr.t("드라이버를 못 불러와 기기 기본으로 실행")
        }

        val root = FrameLayout(this)
        val view = SurfaceView(this)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {}
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) = AzNative.surfaceChanged(h.surface)
            override fun surfaceDestroyed(h: SurfaceHolder) = AzNative.surfaceChanged(null)
        })
        view.setOnTouchListener { _, e ->
            // 게임패드로 숨긴 가상 패드는 화면을 터치하면 다시 나온다
            if (e.actionMasked == MotionEvent.ACTION_DOWN) showPad()
            touch(false, e)
        }
        root.addView(view)
        root.addView(padHolder, FrameLayout.LayoutParams(-1, -1))
        status = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt()); textSize = 14f; setPadding(24, 16, 24, 16)
            setBackgroundColor(0x99000000.toInt())
        }
        // 알림은 리컴파일 실행처럼 위 가운데
        root.addView(status, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL))
        // FPS 표시: 리컴파일 실행과 같은 자리·글꼴·크기(엔진은 640x480 판을 화면 가운데에 맞춰 그리고,
        // 오른쪽 위 8px 안쪽에 높이 24px 칸, 글자 15px). 색만 다르게(일반 실행 = 초록, 리컴파일 = 흰색).
        fps = TextView(this).apply {
            setTextColor(STATUS_COLOR); visibility = View.GONE
            typeface = try { android.graphics.Typeface.createFromAsset(assets, "fonts/status.ttf") } catch (_: Exception) { null }
            gravity = android.view.Gravity.CENTER_VERTICAL
            includeFontPadding = false
            background = android.graphics.drawable.ColorDrawable(0xA0000000.toInt())
        }
        root.addView(fps, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP or android.view.Gravity.END))
        root.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val w = (r - l).toFloat(); val h = (b - t).toFloat()
            if (w <= 0f || h <= 0f) return@addOnLayoutChangeListener
            val scale = minOf(w / 640f, h / 480f)
            val left = (w - 640f * scale) / 2f; val top = (h - 480f * scale) / 2f
            fps.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 15f * scale)
            val pad = (6f * scale).toInt()
            fps.setPadding(pad, 0, pad, 0)
            fps.height = (24f * scale).toInt()
            (fps.layoutParams as FrameLayout.LayoutParams).apply {
                topMargin = (top + 8f * scale).toInt()
                fpsRight = (left + 8f * scale).toInt()
            }
            placeFps()
            fps.post { fps.requestLayout() }
        }
        setContentView(root)
        setFps(Options.on(this, gameKey, Options.SHOW_FPS))
        setPad()
        status.text = if (notice != null) "${driverLabel}\n${notice}" else driverLabel
        status.postDelayed({ if (status.text == driverLabel) status.visibility = View.GONE }, 4000)
        // 고른 드라이버를 이 기기에서 못 써서 다른 걸로 넘어갔으면 알려 주기(조용히 느려지지 않게)
        for (delay in longArrayOf(1500, 5000)) status.postDelayed({ noticeFallback() }, delay)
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
                else -> "!${source}"
            }
        } catch (e: Exception) {
            Log.e(TAG, "롬을 열 수 없음: ${source}", e)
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
        // 아래 화면을 터치해도 버튼 입력이 게임 화면에 그대로 오게(리컴파일 쪽 SecondScreen과 같음)
        p.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        // 뒤로가기로 아래 화면이 닫히지 않게
        p.setCancelable(false)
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

    private var deadZone = 0.1f

    // ── 게임패드: 버튼 맵핑·단축키(리컴파일 엔진과 같은 파일 files/config/buttons*.toml, input/Buttons.kt) ──
    /** 누르고 있는 기기 키(단축키 글자: A, L1, FN, Up, LeftStickUp ...). */
    private val held = HashSet<String>()
    private val hotkeys = com.piggyemul.n3ds.input.Hotkeys()
    /** 3DS 입력 → 그걸 누르는 기기 키. */
    private var bound: Map<String, String> = emptyMap()
    private var combos: List<Pair<String, List<String>>> = emptyList()
    private var sent = HashSet<Int>()
    private var leftAnalog = 0f to 0f
    private var rightAnalog = 0f to 0f
    private var sentCircle = 0f to 0f
    private var sentCStick = 0f to 0f
    /** 단축키 상태: 십자를 슬라이드 패드로, 화면 바꿈, 배속, 한 화면. */
    private var dpadAsCircle = false
    private var swapped = false
    private var fast = false
    private var fastHeld = false
    private var fastPercent = 200.0
    private var holdCombos: List<List<String>> = emptyList()

    /** 맵핑·단축키 파일을 읽는다(게임별 → 공통 → 기본). */
    private fun loadButtons() {
        val B = com.piggyemul.n3ds.input.Buttons
        val shared = B.load(B.sharedFile(this))
        val own = intent.getStringExtra("key")?.let { B.load(B.gameFile(this, it)).mapping } ?: emptyMap()
        bound = B.INPUTS.mapNotNull { (input, _) -> B.bound(input, shared, own)?.let { input to it } }.toMap()
        // 누르는 동안 배속은 눌림 상태로 따로 본다(탭으로 실행하는 단축키 목록에서 뺌)
        combos = B.SHORTCUTS.filter { it.name != "FastForwardHold" }.flatMap { sc -> B.combos(shared, sc).map { sc.name to it } }
        holdCombos = B.SHORTCUTS.first { it.name == "FastForwardHold" }.let { B.combos(shared, it) }
        fastPercent = B.fastSpeed(shared).let { if (it >= 1000) 0.0 else it * 100.0 }
        if (fast) AzNative.fastForward(true, fastPercent)
        hotkeys.reset()
    }

    private fun taken(word: String) = bound.containsValue(word)

    private fun setFast(on: Boolean, quiet: Boolean = false) {
        fast = on
        AzNative.fastForward(on, fastPercent)
        if (!quiet) toast(if (on) Tr.t("배속: ") + (if (fastPercent == 0.0) Tr.t("무제한") else Tr.f("{0}배", (fastPercent / 100).toInt())) else Tr.t("배속: 끔"))
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val word = com.piggyemul.n3ds.input.Buttons.word(event.keyCode) ?: return super.dispatchKeyEvent(event)
        if (event.repeatCount > 0) return true
        when (event.action) {
            KeyEvent.ACTION_DOWN -> { hidePad(); held.add(word) }
            KeyEvent.ACTION_UP -> held.remove(word)
            else -> return true
        }
        update()
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK == 0 || event.action != MotionEvent.ACTION_MOVE) {
            return super.dispatchGenericMotionEvent(event)
        }
        if (listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y).any { Math.abs(event.getAxisValue(it)) > 0.5f }) hidePad()
        leftAnalog = dead(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))
        rightAnalog = dead(event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ))
        fun set(word: String, on: Boolean) { if (on) held.add(word) else held.remove(word) }
        val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        set("Left", hx < -0.5f); set("Right", hx > 0.5f); set("Up", hy < -0.5f); set("Down", hy > 0.5f)
        val (lx, ly) = event.getAxisValue(MotionEvent.AXIS_X) to event.getAxisValue(MotionEvent.AXIS_Y)
        val (rx, ry) = event.getAxisValue(MotionEvent.AXIS_Z) to event.getAxisValue(MotionEvent.AXIS_RZ)
        set("LeftStickLeft", lx < -0.5f); set("LeftStickRight", lx > 0.5f); set("LeftStickUp", ly < -0.5f); set("LeftStickDown", ly > 0.5f)
        set("RightStickLeft", rx < -0.5f); set("RightStickRight", rx > 0.5f); set("RightStickUp", ry < -0.5f); set("RightStickDown", ry > 0.5f)
        update()
        return true
    }

    /** 데드존 안의 작은 움직임은 0으로, 밖은 0..1로 다시 늘린다. */
    private fun dead(x: Float, y: Float): Pair<Float, Float> {
        val r = Math.hypot(x.toDouble(), y.toDouble()).toFloat()
        if (r <= deadZone) return 0f to 0f
        val k = ((r - deadZone) / (1f - deadZone)).coerceAtMost(1f) / r
        return x * k to y * k
    }

    /** 누른 키가 바뀔 때마다: 단축키 판정 → 게임에 갈 키 → 3DS 버튼·스틱 변화만 보낸다. */
    private fun update() {
        for (shortcut in hotkeys.update(held, android.os.SystemClock.uptimeMillis(), combos, ::taken)) runShortcut(shortcut)
        // 누르는 동안 배속: 누르면 켜고 떼면 원래대로
        val fastHolding = holdCombos.any { c -> c.isNotEmpty() && c.all { it in held } }
        if (fastHolding != fastHeld) { fastHeld = fastHolding; if (fastHolding != fast) setFast(fastHolding, quiet = true) }
        val keys = hotkeys.forGame(held)
        val buttons = HashSet<Int>()
        var cx = 0f; var cy = 0f; var sx = 0f; var sy = 0f
        for ((input, word) in bound) {
            if (word !in keys) continue
            when (input) {
                "CircleUp" -> cy -= 1f; "CircleDown" -> cy += 1f; "CircleLeft" -> cx -= 1f; "CircleRight" -> cx += 1f
                "CStickUp" -> sy -= 1f; "CStickDown" -> sy += 1f; "CStickLeft" -> sx -= 1f; "CStickRight" -> sx += 1f
                "Up", "Down", "Left", "Right" -> if (dpadAsCircle) when (input) {
                    "Up" -> cy -= 1f; "Down" -> cy += 1f; "Left" -> cx -= 1f; else -> cx += 1f
                } else INPUT_CODES[input]?.let { buttons.add(it) }
                else -> INPUT_CODES[input]?.let { buttons.add(it) }
            }
        }
        for (b in sent) if (b !in buttons) AzNative.button(b, false)
        for (b in buttons) if (b !in sent) AzNative.button(b, true)
        sent = buttons
        // 숫자 방향(맵핑·십자)이 있으면 그것, 없으면 아날로그 스틱. FN·L3를 누르는 동안은 0
        val holding = hotkeys.holding
        val circle = when { holding -> 0f to 0f; cx != 0f || cy != 0f -> cx.coerceIn(-1f, 1f) to cy.coerceIn(-1f, 1f); else -> leftAnalog }
        val cstick = when { holding -> 0f to 0f; sx != 0f || sy != 0f -> sx.coerceIn(-1f, 1f) to sy.coerceIn(-1f, 1f); else -> rightAnalog }
        if (circle != sentCircle) { AzNative.stick(STICK_LEFT, circle.first, circle.second); sentCircle = circle }
        if (cstick != sentCStick) { AzNative.stick(STICK_C, cstick.first, cstick.second); sentCStick = cstick }
    }

    private fun runShortcut(name: String) {
        val portrait = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        val dual = secondDisplay() != null
        when (name) {
            "Menu" -> showMenu()
            "Quit" -> confirm(Tr.t("끝내기"), Tr.t("게임을 끝낼까요?\n저장하지 않은 진행은 사라져요."), Tr.t("끝내기")) { quit() }
            "Swap" -> if (dual) toast(Tr.t("화면이 둘인 기기에서는 바꿀 수 없어요")) else { swapped = !swapped; AzNative.swapScreens(swapped, portrait) }
            "OneScreen", "Layout" -> if (dual) toast(Tr.t("화면이 둘인 기기에서는 바꿀 수 없어요")) else cycleLayout(name == "OneScreen", portrait)
            "Dpad" -> { dpadAsCircle = !dpadAsCircle; toast(if (dpadAsCircle) Tr.t("십자 버튼 = 슬라이드 패드") else Tr.t("십자 버튼 = 십자 버튼")) }
            "RightStick" -> toast(Tr.t("일반 실행에서는 오른쪽 스틱이 늘 C 스틱이에요"))
            "Fps" -> setFps(fps.visibility != View.VISIBLE)
            "FastForward" -> setFast(!fast)
            "SaveState" -> quickSave(1)
            "LoadState" -> quickLoad(1)
        }
    }

    /** 한 화면만 보기: 한 화면 ↔ 원래 배치. 화면 배치 바꾸기: 위아래 → 큰+작은 → 좌우 → 한 화면 순. */
    private var layoutNow = -1
    private fun cycleLayout(oneScreen: Boolean, portrait: Boolean) {
        val usual = Options.get(this, intent.getStringExtra("key"), Options.LAYOUT).toIntOrNull() ?: 0
        if (layoutNow < 0) layoutNow = usual
        layoutNow = if (oneScreen) { if (layoutNow == 1) usual else 1 } else listOf(0, 2, 3, 1).let { it[(it.indexOf(layoutNow) + 1) % it.size] }
        AzNative.updateLayout(layoutNow, portrait)
    }

    private fun toast(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
        status.removeCallbacks(hideStatus)
        status.postDelayed(hideStatus, 2000)
    }

    private val hideStatus = Runnable { status.visibility = View.GONE }

    private fun quickSave(slot: Int) {
        AzNative.saveState(slot)
        toast(Tr.f("상태 저장: 슬롯 {0}", slot))
    }

    /** 게임이 막 켜졌을 때 불러오면 화면 연결과 겹쳐 튕길 수 있어서, 첫 화면이 그려지고 몇 초 뒤부터 허용. */
    private var readyAt = Long.MAX_VALUE

    private fun quickLoad(slot: Int) {
        if (android.os.SystemClock.uptimeMillis() < readyAt) {
            toast(Tr.t("게임이 다 켜진 뒤에 불러올 수 있어요"))
            return
        }
        val times = AzNative.saveStateTimes(SLOTS)
        if (times.getOrElse(slot - 1) { 0L } == 0L) {
            toast(Tr.f("슬롯 {0} 은 비어 있어요", slot))
            return
        }
        AzNative.loadState(slot)
        toast(Tr.f("상태 불러오기: 슬롯 {0}", slot))
    }

    /** 게임 메뉴(앱 설정과 같은 모양): 열려 있는 동안 게임은 멈춘다. */
    private fun showMenu() {
        AzNative.pause(true)
        val canLoad = android.os.SystemClock.uptimeMillis() >= readyAt
        @Suppress("DEPRECATION")
        startActivityForResult(AzMenuActivity.intent(this, intent.getStringExtra("key"), intent.getStringExtra("name"), canLoad), REQ_MENU)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_MENU) return
        // 메뉴를 열 때 누르고 있던 버튼이 눌린 채 남지 않게
        releaseAll()
        applySettings()
        val slot = data?.getIntExtra("slot", 0) ?: 0
        when (data?.getStringExtra("action")) {
            AzMenuActivity.SAVE -> quickSave(slot)
            AzMenuActivity.LOAD -> quickLoad(slot)
            AzMenuActivity.RECOMPILE -> confirmRecompile()
            AzMenuActivity.AMIIBO -> data.getStringExtra("path")?.let { path ->
                val ok = AzNative.loadAmiibo("!${path}")
                android.widget.Toast.makeText(this, if (ok) Tr.t("amiibo를 올렸어요: ") + java.io.File(path).nameWithoutExtension
                    else Tr.t("지금은 올릴 수 없어요. 게임이 amiibo를 찾을 때 다시 해 주세요."), android.widget.Toast.LENGTH_SHORT).show()
            }
            AzMenuActivity.AMIIBO_OFF -> { AzNative.removeAmiibo(); android.widget.Toast.makeText(this, Tr.t("amiibo를 내렸어요"), android.widget.Toast.LENGTH_SHORT).show() }
            AzMenuActivity.QUIT -> quit()
            AzMenuActivity.RESET -> confirm(Tr.t("재시작"), Tr.t("게임을 처음부터 다시 켤까요?\n저장하지 않은 진행은 사라져요."), Tr.t("재시작")) { AzNative.reset() }
        }
    }

    private var cheatsFile: java.io.File? = null
    private var cheatsStamp = 0L

    /** 메뉴에서 바꾼 설정을 다시 읽어 바로 적용(config.ini 다시 쓰고 엔진에 알림). */
    private fun applySettings() {
        val gameKey = intent.getStringExtra("key")
        AzConfig.write(this, gameKey, intent.getStringExtra("titleId"), secondDisplay() != null,
            intent.getIntExtra("regions", -1), intent.getIntExtra("n3ds", 0))
        AzNative.reloadSettings()
        // 치트 파일이 메뉴에서 바뀌었으면 다시 읽기(안 바뀌면 아무것도 안 함)
        cheatsFile?.let { f -> val stamp = f.lastModified(); if (stamp != cheatsStamp) { cheatsStamp = stamp; AzNative.reloadCheats("!" + f.absolutePath) } }
        loadButtons()
        deadZone = (Options.get(this, gameKey, Options.DEAD_ZONE).toIntOrNull() ?: 10) / 100f
        setFps(Options.on(this, gameKey, Options.SHOW_FPS))
        setPad()
    }

    // ── 가상 패드(두 실행 모드 공통 배치: files/config/touch.toml) ──
    private val padHolder by lazy { FrameLayout(this) }
    private var pad: com.piggyemul.n3ds.pad.PadView? = null

    /** 설정대로 가상 패드를 켜고 끄고 진하기를 맞춘다. */
    private fun setPad() {
        val on = com.piggyemul.n3ds.pad.Pad.on(this, intent.getStringExtra("key"))
        if (!on) { pad?.releaseAll(); padHolder.removeAllViews(); pad = null; placeFps(); return }
        val p = pad ?: com.piggyemul.n3ds.pad.PadView(this, intent.getStringExtra("key"), secondDisplay() != null, object : com.piggyemul.n3ds.pad.PadView.Output {
            override fun button(code: Int, pressed: Boolean) { AzNative.button(code, pressed) }
            override fun stick(axis: Int, x: Float, y: Float) { AzNative.stick(if (axis == 0) STICK_LEFT else STICK_C, x, y) }
            override fun screenTouch(x: Float, y: Float, action: Int) { AzNative.touch(false, x, y, action) }
            override fun menu() = showMenu()
        }).also { pad = it; padHolder.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        p.setStrength(com.piggyemul.n3ds.pad.Pad.alpha(this, intent.getStringExtra("key")) / 100f)
        p.reload()
        placeFps()
    }

    private fun showPad() {
        if (pad != null && padHolder.visibility != View.VISIBLE) { padHolder.visibility = View.VISIBLE; placeFps() }
    }

    private var fpsRight = 0
    /** 가상 패드가 보이면 FPS 표시는 위 가운데로(오른쪽 위 R 버튼을 가리지 않게, 리컴파일과 같음). */
    private var fallbackShown = false
    private fun noticeFallback() {
        if (fallbackShown || isFinishing) return
        val why = when (try { AzNative.rendererFallback() } catch (_: Throwable) { 0 }) {
            1 -> Tr.t("고른 드라이버를 이 기기에서 쓸 수 없어서 기기 기본 드라이버로 켰어요. 설정 › 그래픽 › GPU 드라이버를 확인해 주세요.")
            2 -> Tr.t("Vulkan을 쓸 수 없어서 OpenGL ES로 켰어요. 설정 › 그래픽을 확인해 주세요.")
            else -> return
        }
        fallbackShown = true
        status.text = why
        status.visibility = View.VISIBLE
        status.postDelayed({ if (status.text == why) status.visibility = View.GONE }, 7000)
    }

    private fun placeFps() {
        val lp = fps.layoutParams as? FrameLayout.LayoutParams ?: return
        val centered = pad != null && padHolder.visibility == View.VISIBLE
        val gravity = android.view.Gravity.TOP or if (centered) android.view.Gravity.CENTER_HORIZONTAL else android.view.Gravity.END
        val right = if (centered) 0 else fpsRight
        if (lp.gravity != gravity || lp.rightMargin != right) { lp.gravity = gravity; lp.rightMargin = right; fps.layoutParams = lp }
        // FPS가 위 가운데에 있으면 알림은 그 아래로(리컴파일과 같음)
        val slp = status.layoutParams as? FrameLayout.LayoutParams ?: return
        val top = if (centered && fps.visibility == View.VISIBLE) fps.height.coerceAtLeast(lp.height) + lp.topMargin + 4 else 0
        if (slp.topMargin != top) { slp.topMargin = top; status.layoutParams = slp }
    }

    /** 게임패드를 쓰면 가상 패드를 숨긴다(리컴파일 엔진과 같음). */
    private fun hidePad() {
        if (pad != null && padHolder.visibility == View.VISIBLE) { pad?.releaseAll(); padHolder.visibility = View.GONE; placeFps() }
    }

    /** 끝내기·리셋 확인창. 메뉴가 맨 위에 끝내기를 두므로 실수로 누른 A 한 번에 게임이 꺼지지 않게. */
    private fun confirm(title: String, message: String, yes: String, action: () -> Unit) {
        AzNative.pause(true)
        holdPause = true
        var chosen = false
        android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(yes) { _, _ -> chosen = true }
            .setNegativeButton(Tr.t("취소"), null)
            .setOnDismissListener {
                holdPause = false
                AzNative.pause(false)
                hideBars()
                if (chosen) action()
            }
            .show()
    }

    /** 게임 중 "느리다, 리컴파일하자": 확인 후 게임을 끝내고 이 게임을 리컴파일 모드로 바꿔 바로 리컴파일한다. */
    private fun confirmRecompile() {
        AzNative.pause(true)
        holdPause = true
        android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(Tr.t("리컴파일하기"))
            .setMessage(Tr.t("이걸 누를 경우 게임이 종료됩니다.\n진행 중인 사항은 저장되지 않습니다.\n계속하시겠습니까?\n\n※ 세이브스테이트는 리컴파일 모드에서 불러올 수 없어요. 게임 안에서 저장한 데이터는 이어서 쓸 수 있어요."))
            .setPositiveButton(Tr.t("계속")) { _, _ ->
                val source = intent.getStringExtra("rom")
                if (source != null) {
                    val uri = Uri.parse(source)
                    val prepare = Intent(this, com.piggyemul.n3ds.PrepareActivity::class.java)
                        .setData(uri)
                        .putExtra("switchToRecompile", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if (uri.scheme == "content") prepare.clipData = android.content.ClipData.newRawUri("rom", uri)
                    startActivity(prepare, android.app.ActivityOptions.makeBasic().setLaunchDisplayId(android.view.Display.DEFAULT_DISPLAY).toBundle())
                }
                finish()
            }
            .setNegativeButton(Tr.t("취소"), null)
            .setOnDismissListener { holdPause = false; AzNative.pause(false); hideBars() }
            .show()
    }

    /** 게임 끝: 런처에서 켰으면 앱까지 닫아 런처로 돌아간다. */
    private fun quit() {
        if (intent.getBooleanExtra("fromLauncher", false)) com.piggyemul.n3ds.Launch.exitToLauncher(this)
        finish()
    }

    private fun setFps(on: Boolean) {
        fps.removeCallbacks(fpsTick)
        fps.visibility = if (on) View.VISIBLE else View.GONE
        if (on) { fps.text = "-- fps"; AzNative.perfStats(); fps.postDelayed(fpsTick, 1000) }
    }

    override fun onPause() {
        super.onPause()
        if (Options.get(this, intent.getStringExtra("key"), Options.DUMP_TEX) == "1") AzConfig.writePackConfigs(this)
        releaseAll()
        AzNative.pause(true)
    }

    /** 입력이 다른 창으로 넘어가면 누른 채 남은 버튼·스틱을 모두 뗀다(계속 눌린 채로 움직이는 것 방지). */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) releaseAll()
    }

    override fun onTopResumedActivityChanged(isTop: Boolean) {
        super.onTopResumedActivityChanged(isTop)
        if (!isTop) releaseAll()
    }

    private fun releaseAll() {
        pad?.releaseAll()
        held.clear()
        hotkeys.reset()
        for (b in sent) AzNative.button(b, false)
        sent = HashSet()
        AzNative.stick(STICK_LEFT, 0f, 0f)
        AzNative.stick(STICK_C, 0f, 0f)
        leftAnalog = 0f to 0f; rightAnalog = 0f to 0f; sentCircle = 0f to 0f; sentCStick = 0f to 0f
    }

    /** 확인 창이 떠 있는 동안은 돌아와도 게임을 멈춘 채로 둔다. */
    private var holdPause = false

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // 자이로 축 방향만 갱신(화면 처리는 그대로)
        @Suppress("DEPRECATION") AzNative.setRotation(windowManager.defaultDisplay.rotation)
    }

    override fun onResume() {
        super.onResume()
        if (!holdPause) AzNative.pause(false)
        @Suppress("DEPRECATION") AzNative.setRotation(windowManager.defaultDisplay.rotation)
        hideBars()
        // 배치를 고치고 돌아왔을 수 있다
        if (pad != null) setPad()
    }

    override fun onDestroy() {
        // 방에 있었으면 나가고 공유기에 연 포트도 닫기(방 안 썼으면 아무것도 안 함)
        if (com.piggyemul.n3ds.netplay.Netplay.state() != 0) Thread { com.piggyemul.n3ds.netplay.Netplay.leave() }.apply { start(); join(2000) }
        AzNative.stop()
        emuThread?.join(3000)
        if (emuThread?.isAlive == false) AzConfig.clearLoadingFlags(this)
        second?.dismiss()
        rom?.close()
        super.onDestroy()
        // 엔진은 프로세스당 한 번만 깨끗하게 켜지므로 게임이 끝나면 프로세스째 정리
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onExit(result: Int) {
        Log.i(TAG, "엔진 종료: ${result}")
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            val why = exitReason(result)
            if (why == null) { quit(); return@runOnUiThread }
            android.app.AlertDialog.Builder(this)
                .setTitle(Tr.t("게임을 켜지 못했어요"))
                .setMessage(why)
                .setPositiveButton(Tr.t("확인"), null)
                .setOnDismissListener { quit() }
                .show()
        }
    }

    /** Core::System::ResultStatus → 안내 문구. 정상 종료면 null. */
    private fun exitReason(result: Int): String? = when (result) {
        0, 16 -> null
        1, 2, 4 -> Tr.f("롬 파일을 읽지 못했어요. 파일이 손상됐거나 지원하지 않는 형식일 수 있어요. (코드 {0})", result)
        3 -> Tr.t("롬 파일을 해석하지 못했어요. 암호화된 롬이면 키가 맞지 않을 수 있어요. (코드 3)")
        5 -> Tr.t("암호화된 롬을 풀 키가 없어요. 설정 › 파일 › 콘솔 키에서 aes_keys.txt를 넣어 주세요. (코드 5)")
        6 -> Tr.t("3DS 롬 형식이 아니에요. (코드 6)")
        7 -> Tr.t("GBA 가상 콘솔 게임은 지원하지 않아요. (코드 7)")
        8, 9 -> Tr.f("게임 패치(모드) 파일에 문제가 있어요. (코드 {0})", result)
        10 -> Tr.t("필요한 시스템 파일이 없어요. (코드 10)")
        13 -> Tr.t("New 3DS 전용 게임이에요. 게임별 설정 › 시스템 › New 3DS 모드를 켜 주세요. (코드 13)")
        14 -> Tr.t("에뮬레이션 중 오류가 났어요. (코드 14)")
        17 -> Tr.t("지난번 셰이더 준비 중에 멈췄어요. 다시 켜 보세요. (코드 17)")
        else -> Tr.f("알 수 없는 오류로 게임이 꺼졌어요. (코드 {0})", result)
    }

    // ── 게임이 부르는 본체 글자 입력 창·Mii 선택(에뮬 스레드에서 불려 답이 올 때까지 기다림) ──

    /** 메인 스레드에서 창을 띄우고, 답이 올 때까지 에뮬 스레드를 막는다. */
    private fun <T> ask(fallback: T, show: ((T) -> Unit) -> Unit): T {
        val latch = java.util.concurrent.CountDownLatch(1)
        var answer = fallback
        runOnUiThread {
            try {
                show { answer = it; latch.countDown() }
            } catch (e: Exception) {
                Log.e(TAG, "창을 띄우지 못함", e); latch.countDown()
            }
        }
        latch.await()
        return answer
    }

    override fun keyboard(buttons: Int, maxLength: Int, multiline: Boolean, numbers: Boolean, hint: String?, buttonText: Array<String>?, text: String?, error: String?): String =
        ask("0\n") { done ->
            val input = android.widget.EditText(this).apply {
                setTextColor(com.piggyemul.n3ds.Ui.TEXT); setHintTextColor(com.piggyemul.n3ds.Ui.MUTED)
                // 이 화면의 옛 테마는 입력 칸이 흰 바탕이라 밝은 글자가 안 보였다: 칸 바탕을 직접 칠한다
                val d = resources.displayMetrics.density
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(com.piggyemul.n3ds.Ui.CARD)
                    cornerRadius = 8 * d
                    setStroke((1 * d).toInt().coerceAtLeast(1), com.piggyemul.n3ds.Ui.ACCENT)
                }
                setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                setText(text ?: "")
                setSelection(this.text.length)
                if (!hint.isNullOrEmpty()) this.hint = hint
                inputType = when {
                    numbers -> android.text.InputType.TYPE_CLASS_NUMBER
                    multiline -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    else -> android.text.InputType.TYPE_CLASS_TEXT
                }
                if (maxLength > 0) filters = arrayOf(android.text.InputFilter.LengthFilter(maxLength))
            }
            val pad = (20 * resources.displayMetrics.density).toInt()
            val box = FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
            fun label(i: Int, default: String) = buttonText?.getOrNull(i)?.takeIf { it.isNotBlank() } ?: default
            var sent = false
            fun send(button: Int) { if (!sent) { sent = true; done("${button}\n${input.text}") } }
            val b = android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                .setTitle(Tr.t("글자 입력"))
                .setView(box)
                .setCancelable(false)
            if (!error.isNullOrEmpty()) b.setMessage(error)
            // 3DS 버튼 순서: 취소 | (잊어버림) | 확인. 확인 번호 = 버튼 수 - 1
            when (buttons) {
                1 -> { b.setNegativeButton(label(0, Tr.t("취소"))) { _, _ -> send(0) }; b.setPositiveButton(label(1, Tr.t("확인"))) { _, _ -> send(1) } }
                2 -> {
                    b.setNegativeButton(label(0, Tr.t("취소"))) { _, _ -> send(0) }
                    b.setNeutralButton(label(1, Tr.t("잊어버렸어요"))) { _, _ -> send(1) }
                    b.setPositiveButton(label(2, Tr.t("확인"))) { _, _ -> send(2) }
                }
                else -> b.setPositiveButton(label(0, Tr.t("확인"))) { _, _ -> send(0) }
            }
            val dialog = b.create()
            dialog.setOnDismissListener { send(if (buttons in 1..2) buttons else 0); hideBars() }
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            dialog.show()
            input.requestFocus()
        }

    override fun miiSelect(cancel: Boolean, title: String?, names: Array<String>?, initial: Int): Int =
        ask(0) { done ->
            val list = listOf(Tr.t("기본 Mii")) + (names?.toList() ?: emptyList())
            var sent = false
            fun send(i: Int) { if (!sent) { sent = true; done(i) } }
            val b = android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                .setTitle(title?.takeIf { it.isNotBlank() } ?: Tr.t("Mii 고르기"))
                .setSingleChoiceItems(list.toTypedArray(), initial.coerceIn(0, list.size - 1)) { d, i -> send(i); d.dismiss() }
                .setCancelable(false)
            if (cancel) b.setNegativeButton(Tr.t("취소")) { _, _ -> send(-1) }
            val dialog = b.create()
            dialog.setOnDismissListener { send(if (cancel) -1 else 0); hideBars() }
            dialog.show()
        }

    override fun onProgress(stage: Int, value: Int, max: Int) {
        runOnUiThread {
            // 0 준비, 1 불러오기, 2 빌드(셰이더), 3 완료 (VideoCore::LoadCallbackStage)
            if (stage >= 3) readyAt = android.os.SystemClock.uptimeMillis() + 8000
            if (stage >= 3 || max <= 0) {
                status.visibility = View.GONE
            } else {
                status.visibility = View.VISIBLE
                status.text = Tr.f("셰이더 준비 중 {0}/{1}", value, max)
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
        /** 일반 실행 FPS 표시 색(리컴파일 실행은 흰색). Ui.OK와 같은 초록. */
        const val STATUS_COLOR = 0xFF7EE0B5.toInt()
        const val SLOTS = 5
        private const val REQ_MENU = 7
        // Azahar 버튼 번호 (NativeLibrary.ButtonType)
        const val A = 700; const val B = 701; const val X = 702; const val Y = 703
        const val START = 704; const val SELECT = 705; const val HOME = 706
        const val ZL = 707; const val ZR = 708
        const val DPAD_UP = 709; const val DPAD_DOWN = 710; const val DPAD_LEFT = 711; const val DPAD_RIGHT = 712
        const val STICK_LEFT = 713; const val STICK_C = 718
        const val L = 773; const val R = 774

        /** 3DS 입력 이름(엔진 MAPPED) → Azahar 버튼 번호. */
        val INPUT_CODES = mapOf(
            "A" to A, "B" to B, "X" to X, "Y" to Y, "L" to L, "R" to R, "ZL" to ZL, "ZR" to ZR,
            "Start" to START, "Select" to SELECT,
            "Up" to DPAD_UP, "Down" to DPAD_DOWN, "Left" to DPAD_LEFT, "Right" to DPAD_RIGHT,
        )
    }
}
