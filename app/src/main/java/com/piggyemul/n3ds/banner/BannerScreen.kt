package com.piggyemul.n3ds.banner

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.piggyemul.n3ds.Icons
import com.piggyemul.n3ds.Rom
import com.piggyemul.n3ds.Ui
import kotlin.concurrent.thread

/**
 * 화면이 둘인 기기에서 게임 목록에서 고른 게임의 3D 배너를 아래(두 번째) 화면에 띄운다.
 * 목록 화면에서만 살아 있고, 게임을 켜거나 앱을 벗어나면(onPause) 바로 모두 해제한다.
 * 배너를 못 읽는 게임은 아이콘과 제목을 보여 준다.
 */
class BannerScreen(private val activity: Activity) {
    private var presentation: Presentation? = null
    private var gl: GLSurfaceView? = null
    private var renderer: BannerRenderer? = null
    private var fallback: LinearLayout? = null
    private var icon: ImageView? = null
    private var title: android.widget.TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var generation = 0
    private var shownKey: String? = null

    private fun secondDisplay(): Display? {
        val dm = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val own = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        return dm.displays.firstOrNull { it.displayId != own }
    }

    /** onResume에서. 두 번째 화면이 없으면 아무것도 안 한다. */
    fun start() {
        if (presentation != null) return
        val other = secondDisplay() ?: return
        try {
            // 아래 화면을 터치해도 입력(방향키)이 목록 화면에 그대로 가게: 포커스를 받지 않고, 혹시 온 키는 목록으로 넘긴다
            val p = object : Presentation(activity, other, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {
                override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean = activity.dispatchKeyEvent(event)
                override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean = activity.dispatchGenericMotionEvent(ev)
            }
            p.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            val ctx = p.context
            val root = FrameLayout(ctx).apply { setBackgroundColor(Ui.BG) }
                        val r = BannerRenderer(bgImage(), BG_COLOR) { msg -> BannerLog.write(activity, msg); handler.post { showFallback(true) } }
            val view = GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(3)
                setEGLConfigChooser(8, 8, 8, 8, 24, 0)
                preserveEGLContextOnPause = false
                setRenderer(r)
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
            root.addView(view, FrameLayout.LayoutParams(-1, -1))
            // 배너가 없을 때도 같은 바탕(뒤의 GL 화면)이 보이게 투명
            val fb = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            fb.addView(iv, LinearLayout.LayoutParams(Ui.dp(ctx, 144), Ui.dp(ctx, 144)))
            val tv = Ui.text(ctx, "", 22f, if (Ui.light) 0xFF2A2F38.toInt() else 0xFFE6E8EE.toInt(), bold = true).apply {
                gravity = Gravity.CENTER
                maxLines = 3
                val pad = Ui.dp(ctx, 24)
                setPadding(pad, Ui.dp(ctx, 16), pad, 0)
            }
            fb.addView(tv)
            root.addView(fb, FrameLayout.LayoutParams(-1, -1))
            p.setContentView(root)
            p.show()
            presentation = p; gl = view; renderer = r; fallback = fb; icon = iv; title = tv
            shownKey = null
        } catch (e: Exception) {
            BannerLog.write(activity, "start: $e")
            stop()
        }
    }

    /** 사용자가 만든 아래 화면 배경 그림(res/drawable-nodpi/banner_bg). */
    private fun bgImage(): android.graphics.Bitmap? = try {
        android.graphics.BitmapFactory.decodeResource(activity.resources, if (com.piggyemul.n3ds.Ui.light) com.piggyemul.n3ds.R.drawable.banner_bg else com.piggyemul.n3ds.R.drawable.banner_bg_dark,
            android.graphics.BitmapFactory.Options().apply { inScaled = false })
    } catch (_: Throwable) { null }

    /** onPause·게임 시작 때. 두 번째 화면을 바로 놓아준다. */
    fun stop() {
        generation++
        pending?.let { handler.removeCallbacks(it) }
        pending = null
        try { gl?.onPause() } catch (_: Exception) {}
        try { presentation?.dismiss() } catch (_: Exception) {}
        presentation = null; gl = null; renderer = null; fallback = null; icon = null; title = null
        shownKey = null
    }

    /** 목록에서 고른 게임이 바뀌었을 때. 0.3초 뒤에 갱신(빠르게 넘길 때 헛일 안 하게). */
    fun select(rom: Rom?) {
        if (presentation == null) return
        val key = rom?.uri?.toString()
        if (key == shownKey) return
        pending?.let { handler.removeCallbacks(it) }
        val job = Runnable { show(rom) }
        pending = job
        handler.postDelayed(job, 300)
    }

    private fun show(rom: Rom?) {
        pending = null
        shownKey = rom?.uri?.toString()
        val gen = ++generation
        // 읽는 동안엔 아이콘+제목
        icon?.setImageBitmap(rom?.let { Icons.load(activity, it.titleId) })
        title?.text = rom?.displayName ?: ""
        showFallback(true)
        renderer?.setModel(null)
        gl?.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        gl?.requestRender()
        if (rom == null) return
        val app = activity.applicationContext
        thread(name = "banner") {
            val t0 = android.os.SystemClock.uptimeMillis()
            val model = Banner.load(app, rom)
            handler.post {
                if (gen != generation) return@post
                BannerLog.write(app, "${rom.titleId}: ${if (model.isEmpty()) "no banner" else model.joinToString(" + ") { "meshes=${it.meshes.size} bones=${it.bones.size} anim=${it.anim != null} matAnim=${it.matAnim != null}" }} ${android.os.SystemClock.uptimeMillis() - t0}ms")
                if (model.isEmpty()) return@post
                renderer?.setModel(model)
                showFallback(false)
                gl?.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            }
        }
    }

    private fun showFallback(on: Boolean) {
        fallback?.visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE
        if (on) gl?.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
    }

    companion object {
        private val BG_COLOR get() = if (com.piggyemul.n3ds.Ui.light) 0xFFE4E3E8.toInt() else 0xFF2A2C33.toInt()
    }
}
