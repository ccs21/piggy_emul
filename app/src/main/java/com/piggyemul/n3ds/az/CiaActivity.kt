package com.piggyemul.n3ds.az

import com.piggyemul.n3ds.L

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.piggyemul.n3ds.Library
import com.piggyemul.n3ds.Rom
import com.piggyemul.n3ds.Ui
import kotlin.concurrent.thread

/** CIA(업데이트·DLC·게임) 설치 화면. 일반 실행 엔진(Azahar 코어)의 설치 기능을 쓴다(:az 프로세스). */
class CiaActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val pad = Ui.dp(this, 24)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Ui.BG)
            setPadding(pad, pad, pad, pad)
        }
        root.addView(Ui.text(this, L.t("CIA 설치"), Ui.SIZE_TITLE, Ui.TEXT, bold = true))
        status = Ui.text(this, L.t("준비 중…"), Ui.SIZE_LABEL, Ui.TEXT)
        root.addView(status)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        root.addView(bar, LinearLayout.LayoutParams(-1, Ui.dp(this, 12)).apply { topMargin = Ui.dp(this@CiaActivity, 12) })
        root.addView(Ui.text(this, L.t("설치하는 동안 앱을 끄지 마세요."), Ui.SIZE_HELP, Ui.MUTED))
        setContentView(root)

        @Suppress("DEPRECATION")
        val uris: List<Uri> = intent.getParcelableArrayListExtra<Uri>("uris") ?: listOfNotNull(intent.data)
        if (uris.isEmpty()) { finish(); return }

        AzConfig.write(this, null, null, false)  // 콘솔 키 복사
        AzNative.load(AzConfig.userDir(this).absolutePath, false)
        AzNative.init()
        thread {
            val results = ArrayList<String>()
            for ((n, uri) in uris.withIndex()) {
                val name = Rom.nameOf(this, uri)
                runOnUiThread { status.text = "(${n + 1}/${uris.size}) ${name}"; bar.progress = 0 }
                AzNative.ciaProgress = AzNative.CiaProgress { done, total ->
                    if (total > 0) runOnUiThread { bar.progress = (done * 1000 / total).toInt() }
                }
                val code = try {
                    contentResolver.openFileDescriptor(uri, "r")?.use { fd -> AzNative.installCia("!/proc/self/fd/" + fd.fd) } ?: 1
                } catch (e: Exception) { 1 }
                // 업데이트·DLC는 리컴파일 실행에도 쓰도록 한 부 보관한다(Extras)
                if (code == 0) {
                    runOnUiThread { status.text = L.f("({0}/{1}) {2}\n리컴파일 실행용으로 보관하는 중", n + 1, uris.size, name); bar.progress = 0 }
                    com.piggyemul.n3ds.Extras.keep(this, uri) { done, total ->
                        if (total > 0) runOnUiThread { bar.progress = (done * 1000 / total).toInt() }
                    }
                }
                results.add("${name}: " + when (code) {
                    0 -> L.t("설치했어요")
                    1, 2 -> L.t("파일을 열 수 없어요")
                    3 -> L.t("취소됐어요")
                    4 -> L.t("CIA 파일이 아니에요")
                    5 -> L.t("암호화돼 있어요(설정 › 파일 › 콘솔 키 필요)")
                    else -> L.f("실패 ({0})", code)
                })
            }
            AzNative.ciaProgress = null
            runOnUiThread {
                bar.progress = 1000
                status.text = results.joinToString("\n")
                Library.prefs(this).edit().putLong("ciaInstalled", System.currentTimeMillis()).apply()
                root.addView(Ui.button(this, L.t("닫기")) { finish() }.apply { requestFocus() },
                    LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dp(this@CiaActivity, 16) })
            }
        }
    }
}
