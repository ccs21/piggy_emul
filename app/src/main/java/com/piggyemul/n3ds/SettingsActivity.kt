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

        section("일반 실행 (그래픽)")
        cycle("렌더러", "renderer", listOf("vulkan" to "Vulkan", "opengl" to "OpenGL ES"))
        row("그래픽 드라이버", "Vulkan일 때 씁니다. Turnip이 앱에 기본으로 들어 있어요.", { driverName() }) {
            Drivers.ensureBundled(this)
            val ids = listOf("system") + Drivers.list(this).map { it.id }
            val i = ids.indexOf(Library.globalStr(this, "driver", Drivers.BUNDLED))
            Library.setGlobalStr(this, "driver", ids[(i + 1) % ids.size])
        }
        row("드라이버 추가", "드라이버 zip 파일을 고릅니다.") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 3)
        }
        cycle("내부 해상도", "resolution", listOf("1" to "1배 (가장 가벼움)", "2" to "2배", "3" to "3배"))
        toggle("비동기 셰이더 컴파일", "처음 보는 장면에서 멈추는 대신 잠깐 덜 그려집니다.", "async_shaders", true)
        toggle("FPS 표시", "게임 화면 오른쪽 위에 초당 프레임과 속도를 표시합니다. 게임 메뉴에서도 켜고 끌 수 있어요.", "show_fps", false)
        toggle("셰이더 캐시", "한 번 만든 셰이더를 저장해 다음 실행부터 바로 씁니다.", "shader_cache", true)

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

    private fun driverName(): String {
        val id = Library.globalStr(this, "driver", Drivers.BUNDLED)
        if (id == "system" || id.isEmpty()) return "기기 기본"
        return Drivers.list(this).firstOrNull { it.id == id }?.name ?: "기기 기본"
    }

    private fun cycle(label: String, key: String, options: List<Pair<String, String>>, help: String? = null) {
        row(label, help, { options.firstOrNull { it.first == Library.globalStr(this, key, options[0].first) }?.second ?: options[0].second }) {
            val i = options.indexOfFirst { it.first == Library.globalStr(this, key, options[0].first) }
            Library.setGlobalStr(this, key, options[(i + 1) % options.size].first)
        }
    }

    private fun toggle(label: String, help: String?, key: String, default: Boolean) {
        row(label, help, { if (Library.global(this, key, default)) "켬" else "끔" }) {
            Library.setGlobal(this, key, !Library.global(this, key, default))
        }
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        when (request) {
            1 -> Library.addRomFolder(this, uri)
            3 -> {
                val id = try { Drivers.import(this, uri) } catch (e: Exception) { null }
                if (id == null) {
                    Toast.makeText(this, "드라이버 zip을 읽을 수 없습니다 (meta.json 필요)", Toast.LENGTH_LONG).show()
                } else {
                    Library.setGlobalStr(this, "driver", id)
                    Toast.makeText(this, "드라이버를 넣었습니다", Toast.LENGTH_SHORT).show()
                }
            }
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
