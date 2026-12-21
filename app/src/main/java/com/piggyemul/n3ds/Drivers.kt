package com.piggyemul.n3ds

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

/**
 * 커스텀 GPU 드라이버(Turnip 등, adrenotools 형식 zip) 관리. 일반 실행(Azahar 코어, Vulkan)에서 쓴다.
 * zip 안의 meta.json "libraryName"이 드라이버 .so 이름. 풀어서 drivers/<이름>/ 에 둔다.
 * 설정 키 "driver": "" = 기기 기본 드라이버, 아니면 drivers/ 아래 폴더 이름. 전역 + 게임별.
 */
object Drivers {
    fun dir(context: Context): File = File(context.filesDir, "drivers").apply { mkdirs() }

    data class Driver(val id: String, val name: String, val library: File)

    /** 앱에 같이 넣은 드라이버(assets/drivers 의 zip, Mesa Turnip, MIT). 처음 한 번 풀어 둔다. */
    const val BUNDLED = "turnip-skull-v53"

    fun ensureBundled(context: Context) {
        val target = File(dir(context), BUNDLED)
        val stamp = File(target, ".version")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (stamp.isFile && stamp.readText() == version) return
        target.deleteRecursively()
        target.mkdirs()
        context.assets.open("drivers/$BUNDLED.zip").use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val name = File(e.name).name
                    if (e.isDirectory || name.isEmpty()) continue
                    File(target, name).outputStream().use { zip.copyTo(it) }
                }
            }
        }
        stamp.writeText(version)
    }

    fun list(context: Context): List<Driver> =
        dir(context).listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { load(it) }.sortedBy { it.name }

    private fun load(folder: File): Driver? {
        val meta = File(folder, "meta.json")
        return try {
            val j = JSONObject(meta.readText())
            val lib = File(folder, j.getString("libraryName"))
            if (!lib.isFile) null
            else Driver(folder.name, if (folder.name == BUNDLED) "Turnip (앱 기본 포함)" else j.optString("name", folder.name), lib)
        } catch (_: Exception) {
            null
        }
    }

    /** 이 게임(또는 전역)에 고른 드라이버의 .so. 없거나 기본이면 null. */
    fun selected(context: Context, gameKey: String?): File? {
        try { ensureBundled(context) } catch (_: Exception) {}
        // 기본값은 앱에 들어 있는 Turnip(듀오 라이트 측정: FPS는 같고 그래픽 스레드 CPU가 절반). "system" = 기기 기본.
        val id = Library.forGameStr(context, gameKey, "driver", BUNDLED).let { if (it == "system") "" else it }
        if (id.isEmpty()) return null
        return load(File(dir(context), id))?.library
    }

    /** SAF로 고른 드라이버 zip을 풀어 넣는다. 성공하면 드라이버 id. */
    fun import(context: Context, uri: Uri): String? {
        val tmp = File(context.cacheDir, "driver-import").apply { deleteRecursively(); mkdirs() }
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val name = File(e.name).name // 폴더 구조는 버림(경로 탈출 방지)
                    if (e.isDirectory || name.isEmpty()) continue
                    File(tmp, name).outputStream().use { zip.copyTo(it) }
                }
            }
        } ?: return null
        val driver = load(tmp) ?: run { tmp.deleteRecursively(); return null }
        val id = driver.name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "driver" }
        val target = File(dir(context), id)
        target.deleteRecursively()
        if (!tmp.renameTo(target)) return null
        return id
    }

    fun delete(context: Context, id: String) {
        File(dir(context), id).deleteRecursively()
    }
}
