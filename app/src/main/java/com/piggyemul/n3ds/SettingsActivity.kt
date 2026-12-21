package com.piggyemul.n3ds

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import java.io.File

/** 전역 설정: 새 게임의 기본 실행 모드, 화면 방향, 콘솔 키, 롬 폴더, 업데이트. */
class SettingsActivity : RowsActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page("설정", "Piggy 3DS " + packageManager.getPackageInfo(packageName, 0).versionName)

        section("실행")
        row("기본 실행 모드", "게임별 설정이 없는 게임에 적용됩니다.", { if (Library.global(this, "recompile", false)) "리컴파일 실행" else "일반 실행" }) {
            Library.setGlobal(this, "recompile", !Library.global(this, "recompile", false))
        }
        val orientations = listOf("auto" to "자동", "landscape" to "가로", "portrait" to "세로")
        row("화면 방향", null, { orientations.first { it.first == Library.orientation(this) }.second }) {
            val i = orientations.indexOfFirst { it.first == Library.orientation(this) }
            Library.prefs(this).edit().putString("orientation", orientations[(i + 1) % orientations.size].first).apply()
        }

        section("파일")
        row("롬 폴더", null, { "${Library.romFolders(this).size}개" }) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1)
        }
        row("콘솔 키 (aes_keys.txt)", "암호화된 게임과 .cia를 리컴파일할 때 필요합니다.", { if (Library.keysFile(this).isFile) "있음" else "없음" }) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2)
        }

        section("업데이트")
        row("지금 업데이트 확인", "GitHub 릴리스(ccs21/piggy_emul)에서 받습니다.") { Updater.check(this, force = true, then = null) }
        row("앱을 켤 때 자동 확인", null, { if (Library.global(this, "autoUpdate", true)) "켬" else "끔" }) {
            Library.setGlobal(this, "autoUpdate", !Library.global(this, "autoUpdate", true))
        }
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        when (request) {
            1 -> Library.addRomFolder(this, uri)
            2 -> try {
                contentResolver.openInputStream(uri)?.use { input ->
                    val to = Library.keysFile(this)
                    File(to.path + ".part").outputStream().use { input.copyTo(it) }
                    File(to.path + ".part").renameTo(to)
                }
                Toast.makeText(this, "콘솔 키를 넣었습니다", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "읽을 수 없음: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
        refreshAll()
    }
}
