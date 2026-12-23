package com.piggyemul.n3ds

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import java.io.File

/**
 * 런처(피기런쳐A, ES-DE 등)의 기동 명령을 받는 곳:
 *   %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%   (content:// URI)
 *   또는 파일 경로(file:// 이거나 그냥 경로).
 * 업데이트를 먼저 확인하고(최대 2초, 오프라인이면 건너뜀), 그다음 게임을 켠다.
 */
class PlayActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val uri = romUri() ?: return finish()
        Launch.keepAccess(this, uri, intent.flags)
        Library.prefs(this).edit().putString("resume", uri.toString()).putBoolean("fromLauncher", true).apply()
        start = {
            Library.prefs(this).edit().remove("resume").apply()
            Launch.play(this, Rom.read(this, uri))
            finish()
        }
        Updater.check(this, force = false, then = start)
    }

    private var start: (() -> Unit)? = null

    // 업데이트 설치 허용 화면에서 돌아옴
    override fun onResume() {
        super.onResume()
        Updater.afterAllow(this, start)
    }

    private fun romUri(): Uri? {
        intent.data?.let { return it }
        // ES-DE 식 extra로 경로를 넘기는 런처
        for (key in listOf("rom", "ROM", "path", "file")) {
            intent.getStringExtra(key)?.let { s ->
                return if (s.startsWith("/")) Uri.fromFile(File(s)) else Uri.parse(s)
            }
        }
        return null
    }
}
