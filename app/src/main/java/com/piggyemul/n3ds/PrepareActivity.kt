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
 * 화면을 나가도 빌드는 알림과 함께 계속된다.
 */
class PrepareActivity : Activity() {
    private lateinit var rom: Rom
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private var finished = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val uri = intent.data ?: return finish()
        rom = Rom.read(this, uri, intent.getStringExtra("name"))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@PrepareActivity, 32), 0, Ui.dp(this@PrepareActivity, 32), 0)
            setBackgroundColor(Ui.BG)
        }
        root.addView(Ui.text(this, "🐷", 48f, Ui.ACCENT).apply { gravity = Gravity.CENTER })
        title = Ui.text(this, "${rom.displayName}\n처음 실행 준비 중", 20f, Ui.TEXT, bold = true).apply { gravity = Gravity.CENTER }
        root.addView(title)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            progressTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT)
        }
        root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 24)).apply { topMargin = Ui.dp(this@PrepareActivity, 24) })
        status = Ui.text(this, "게임 코드를 이 기기에 맞게 리컴파일합니다. 한 번만 하면 다음부터 바로 켜집니다.", 14f, Ui.MUTED).apply { gravity = Gravity.CENTER }
        root.addView(status)
        root.addView(Ui.text(this, "B 버튼: 뒤에서 계속하기", 12f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@PrepareActivity, 24), 0, 0)
        })
        setContentView(root)

        if (state == null) startBuild()
    }

    private fun startBuild() {
        val verdict = try { Builder.judgeText().split("\n", limit = 3) } catch (_: Throwable) { listOf("fine", "1", "") }
        val jobs = verdict.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        if (verdict[0] == "blocked") {
            status.text = "이 기기는 리컴파일이 오래 걸릴 수 있습니다. (${verdict.getOrNull(2) ?: ""})"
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
                    title.text = "${rom.displayName}\n리컴파일 실패"
                    status.text = "$error\n\nA: 일반 실행으로 실행   B: 돌아가기"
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
