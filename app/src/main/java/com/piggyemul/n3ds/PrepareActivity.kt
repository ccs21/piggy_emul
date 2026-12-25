package com.piggyemul.n3ds

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.view.Gravity
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.github.pocketnative.Builder

/**
 * 처음 실행하는 게임의 "최적화" 화면: 기기에서 리컴파일(Builder 서비스)하고, 끝나면 바로 게임을 켠다.
 * 리컴파일은 이 화면(진행률)에서만 한다. 화면을 잠깐 나가도 빌드는 알림과 함께 계속된다.
 */
class PrepareActivity : Activity() {
    private lateinit var rom: Rom
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private var finished = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Ui.load(this)
        val uri = intent.data ?: return finish()
        rom = Rom.read(this, uri, intent.getStringExtra("name"))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@PrepareActivity, 32), 0, Ui.dp(this@PrepareActivity, 32), 0)
            setBackgroundColor(Ui.BG)
        }
        mascot = android.widget.ImageView(this).apply { setImageResource(R.drawable.piggy_mascot) }
        root.addView(mascot,
            LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 96)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        title = Ui.text(this, L.f("{0}\n처음 실행 준비 중", rom.displayName), 23f, Ui.TEXT, bold = true).apply { gravity = Gravity.CENTER }
        root.addView(title)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            progressTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT)
        }
        root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 24)).apply { topMargin = Ui.dp(this@PrepareActivity, 24) })
        status = Ui.text(this, L.t("게임 코드를 이 기기에 맞게 리컴파일합니다. 한 번만 하면 다음부터 바로 켜집니다."), 17f, Ui.MUTED).apply { gravity = Gravity.CENTER }
        root.addView(status)
        hint = Ui.text(this, L.t("B 버튼: 뒤에서 계속하기"), 15f, Ui.MUTED)
        root.addView(hint.apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@PrepareActivity, 24), 0, 0)
        })
        // 글이 길거나 글자가 커도 버튼이 눌리지 않게: 글은 스크롤, 버튼은 아래 고정
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }
        scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            isFocusable = false // 포커스를 가져가면 패드로 버튼을 고를 수 없다
            // 넘칠 때는 아래에 글이 더 있다는 게 보이게: 스크롤 막대를 계속 두고 가장자리를 흐린다
            isScrollbarFadingEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(Ui.dp(this@PrepareActivity, 28))
            addView(root, android.widget.FrameLayout.LayoutParams(-1, -2))
        }
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@PrepareActivity, 32), 0, Ui.dp(this@PrepareActivity, 32), Ui.dp(this@PrepareActivity, 16))
        }
        outer.addView(bottom, LinearLayout.LayoutParams(-1, -2))
        setContentView(outer)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (state != null) return
        if (intent.getBooleanExtra("switchToRecompile", false)) {
            // 게임 메뉴의 "리컴파일하기": 이 게임을 리컴파일 모드로 바꾸고 바로 리컴파일만
            Library.setForGame(this, rom, "recompile", true)
            if (Library.isBuilt(this, rom)) {
                android.widget.Toast.makeText(this, L.t("이미 리컴파일되어 있어요. 다음 실행부터 리컴파일 모드로 켜집니다."), android.widget.Toast.LENGTH_LONG).show()
                return finish()
            }
            if (Library.isBuilding(this, rom)) {
                android.widget.Toast.makeText(this, L.t("이미 리컴파일 중이에요."), android.widget.Toast.LENGTH_LONG).show()
                return finish()
            }
        }
        if (intent.getBooleanExtra("ask", false)) ask(root) else startBuild()
    }

    /** 리컴파일 모드 첫 실행 안내: 오래 걸린다는 것을 알리고 고르게 한다(리컴파일하면서 게임하기는 뺌, 사용자 결정 2026-12-23). */
    private fun ask(root: LinearLayout) {
        asking = true
        title.text = L.f("{0}\n리컴파일 실행 모드", rom.displayName)
        bar.visibility = android.view.View.GONE
        // 안내 글이 다 보이게 그림은 빼고, 넓은 화면에서는 버튼을 한 줄로
        mascot.visibility = android.view.View.GONE
        // 진짜 암호화된 롬(표시만 남은 풀린 롬은 Rom.encrypted가 false): 복호화 사본을 내장 저장소에 둔다는 안내
        val encrypted = if (rom.encrypted) L.t("이 롬은 암호화가 되어있어서 바로 리컴파일 할 수 없습니다.\n복호화 후 복호화 된 롬을 기기 내부 저장소에 저장하고, 리컴파일을 진행 합니다.\n\n") else ""
        status.text = encrypted + L.t("처음 실행할 때 게임 코드를 이 기기에 맞게 리컴파일해요. 기기에 따라 시간이 오래 걸려요(수십 분 이상).\n") +
            L.t("리컴파일하는 동안 진행률이 보이고, 끝나면 바로 게임이 켜져요.\n") +
            L.t("리컴파일이 끝나면 다음 실행부터 빠르게 켜져요.\n\n") +
            L.t("※ 세이브스테이트는 실행 모드마다 따로예요. 일반 실행에서 만든 세이브스테이트는 리컴파일 모드에서 불러올 수 없어요(반대도 마찬가지). ") +
            L.t("모드를 바꾸기 전에 게임 안에서 저장해 두세요. 게임 안 저장은 두 모드가 같이 써요.")
        hint.visibility = android.view.View.GONE
        val buttons = LinearLayout(this).apply { isBaselineAligned = false }
        askButtons = buttons
        fun add(label: String, action: () -> Unit) = buttons.addView(Ui.button(this, label, action))
        add(L.t("리컴파일하기")) {
            asking = false
            title.text = L.f("{0}\n처음 실행 준비 중", rom.displayName)
            bar.visibility = android.view.View.VISIBLE
            mascot.visibility = android.view.View.VISIBLE
            hint.visibility = android.view.View.VISIBLE
            buttons.visibility = android.view.View.GONE
            startBuild()
        }
        add(L.t("이번엔 일반 실행으로 하기")) {
            Launch.start(this, rom, forceNormal = true)
            finish()
        }
        add(L.t("취소")) { finish() }
        arrangeButtons()
        bottom.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(this@PrepareActivity, 6) })
        buttons.getChildAt(0).isFocusedByDefault = true
        buttons.getChildAt(0).requestFocus()
    }

    /** 넓은 화면(가로)은 버튼을 한 줄로, 좁은 화면(세로)은 위아래로. */
    private fun arrangeButtons() {
        val buttons = askButtons ?: return
        val row = resources.configuration.screenWidthDp >= 600
        buttons.orientation = if (row) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        val gap = Ui.dp(this, 10)
        val weights = floatArrayOf(1f, 1.5f, 0.7f)
        for (i in 0 until buttons.childCount) {
            buttons.getChildAt(i).layoutParams =
                if (row) LinearLayout.LayoutParams(0, -1, weights[i]).apply { topMargin = gap; if (i > 0) marginStart = gap }
                else LinearLayout.LayoutParams(-1, -2).apply { topMargin = gap }
        }
    }

    override fun onConfigurationChanged(config: android.content.res.Configuration) {
        super.onConfigurationChanged(config)
        arrangeButtons()
    }

    /** 버튼이 한 줄일 때 위·아래 키는 안내 글을 스크롤한다(글이 넘칠 때만). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val way = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 1
            else -> 0
        }
        if (asking && way != 0 && askButtons?.orientation == LinearLayout.HORIZONTAL) {
            if (event.action == KeyEvent.ACTION_DOWN && scroll.canScrollVertically(way)) scroll.smoothScrollBy(0, way * scroll.height / 2)
            return true
        }
        // 화면을 터치한 뒤처럼 버튼에 포커스가 없으면 첫 방향키·A는 첫 버튼을 고르는 데 쓴다
        val first = askButtons?.getChildAt(0)
        if (asking && first != null && askButtons?.hasFocus() != true && event.keyCode in FOCUS_KEYS) {
            if (event.action == KeyEvent.ACTION_DOWN) first.requestFocus()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private val FOCUS_KEYS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER)
    private var askButtons: LinearLayout? = null
    private lateinit var scroll: android.widget.ScrollView
    private lateinit var mascot: android.view.View
    private var asking = false
    private lateinit var bottom: LinearLayout
    private lateinit var hint: TextView

    private fun startBuild() {
        Library.markBuilding(this, rom, true)
        val verdict = try { Builder.judgeText().split("\n", limit = 3) } catch (_: Throwable) { listOf("fine", "1", "") }
        // 리컴파일만 할 때는 코어를 다 쓴다: 남은 메모리 300MB당 하나, 코어 수까지(작은 파일·-O1이라 clang 하나가 가볍다)
        val mem = android.app.ActivityManager.MemoryInfo().also { (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }
        val byMemory = (mem.availMem / (300L shl 20)).toInt().coerceAtLeast(1)
        val jobs = minOf(Runtime.getRuntime().availableProcessors(), byMemory).coerceAtLeast(verdict.getOrNull(1)?.toIntOrNull() ?: 1)
        if (verdict[0] == "blocked") {
            status.text = L.f("이 기기는 리컴파일이 오래 걸릴 수 있습니다. ({0})", verdict.getOrNull(2) ?: "")
        }
        val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(code: Int, data: Bundle) = onProgress(code, data)
        }
        val build = Intent(this, Builder::class.java)
            .putStringArrayListExtra("roms", arrayListOf(rom.uri.toString()))
            .putStringArrayListExtra("names", arrayListOf(rom.fileName))
            .putExtra("receiver", receiver)
            .putExtra("jobs", jobs)
            .putExtra("precache", true)
            .putExtra("games", Library.gamesDir(this).path)
            .putExtra("keys", Library.keysFile(this).takeIf { it.isFile }?.path)
            .putExtra("titleId", rom.titleId)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        build.clipData = android.content.ClipData.newRawUri("rom", rom.uri)
        startForegroundService(build)
    }

    private fun onProgress(code: Int, data: Bundle) {
        when (code) {
            1 -> { // PROGRESS
                val done = data.getInt("done")
                val of = data.getInt("of")
                status.text = data.getString("note") ?: ""
                if (of > 0) {
                    bar.isIndeterminate = false
                    bar.max = of
                    bar.progress = done
                } else {
                    bar.isIndeterminate = true
                }
            }
            2 -> { // GAME_DONE
                val error = data.getString("error")
                if (error != null) {
                    finished = true
                    title.text = L.f("{0}\n리컴파일 실패", rom.displayName)
                    status.text = L.f("{0}\n\nA: 일반 실행으로 실행   B: 돌아가기", error)
                    bar.isIndeterminate = false
                    bar.progress = 0
                    failed = true
                }
            }
            3 -> { // FINISHED
                if (!failed) {
                    finished = true
                    Library.settle(this, rom)
                    Launch.start(this, rom)
                    finish()
                }
            }
        }
    }

    private var failed = false

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (asking) return super.onKeyDown(keyCode, event)
        if (failed && (keyCode == KeyEvent.KEYCODE_BUTTON_A || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER)) {
            Launch.start(this, rom, forceNormal = true)
            finish()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BACK) {
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
