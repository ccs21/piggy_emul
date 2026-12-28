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

    /**
     * 앱에 같이 넣은 드라이버(공식 Mesa Turnip을 저사양용으로 빌드, MIT). 리컴파일 엔진과 같은 자리(drivers/turnip)에
     * 같은 파일(assets/drivers/turnip)로 풀어, 두 모드의 드라이버 목록에 한 번씩만 나오게 한다.
     * 엔진처럼 meta.json이 다를 때만 다시 푼다.
     */
    const val BUNDLED = "turnip"

    /**
     * RF 코어 제작자가 공개한 Turnip(rfandango/azahar-rf 릴리스 turnip-v53, Mesa 기반 MIT). RF 코어는 이 드라이버에서만
     * 켜지는 최적화(깊이 먼저 그리기 등)가 있다. 내장 Turnip과 따로 두고 고른 게임에서만 쓴다.
     */
    const val BUNDLED_RF = "turnip-azahar"
    private val BUNDLES = listOf(BUNDLED, BUNDLED_RF)

    /** 예전 버전이 풀어 둔 드라이버(스컬에서 가져온 것 등). 더 이상 넣지 않으므로 지운다. */
    private val OLD = listOf("turnip-skull-v53", "turnip-piggy")

    fun ensureBundled(context: Context) {
        for (old in OLD) File(dir(context), old).deleteRecursively()
        for (id in BUNDLES) unpack(context, id)
    }

    private fun unpack(context: Context, id: String) {
        val target = File(dir(context), id)
        val meta = context.assets.open("drivers/${id}/meta.json").use { it.readBytes() }
        val have = File(target, "meta.json")
        if (have.isFile && have.readBytes().contentEquals(meta) && File(target, "libvulkan_freedreno.so").isFile) return
        target.deleteRecursively()
        target.mkdirs()
        context.assets.open("drivers/${id}/libvulkan_freedreno.so").use { input ->
            File(target, "libvulkan_freedreno.so").outputStream().use { input.copyTo(it) }
        }
        have.writeBytes(meta)
    }

    /** 내장 Turnip은 Adreno 전용: 다른 GPU(Mali 등)에서는 목록에 보이지 않게 한다. */
    fun list(context: Context): List<Driver> {
        val adreno = systemLabel().contains("Adreno")
        return dir(context).listFiles { f -> f.isDirectory && f.name !in OLD && (adreno || f.name !in BUNDLES) }
            .orEmpty().mapNotNull { load(it) }.sortedBy { it.name }
    }

    private fun load(folder: File): Driver? {
        val meta = File(folder, "meta.json")
        return try {
            val j = JSONObject(meta.readText())
            val lib = File(folder, j.getString("libraryName"))
            if (!lib.isFile) null
            else if (folder.name == BUNDLED) Driver(folder.name, L.f("Mesa Turnip {0} (내장)", shortVersion(j.optString("driverVersion", ""))).replace("  ", " "), lib)
            else if (folder.name == BUNDLED_RF) Driver(folder.name, L.f("Turnip Azahar v{0} (내장)", j.optString("packageVersion", "")), lib)
            else Driver(folder.name, label(j, folder.name), lib)
        } catch (_: Exception) {
            null
        }
    }

    /** 드라이버 이름 + 버전. "27.0.0-devel-a650-98bc…" 같은 긴 버전은 앞의 번호 부분만. */
    fun label(meta: JSONObject, fallback: String): String {
        val name = meta.optString("name", fallback).ifBlank { fallback }
        val version = shortVersion(meta.optString("driverVersion", ""))
        return if (version.isEmpty() || name.contains(version)) name else "${name} ${version}"
    }

    fun shortVersion(full: String): String {
        val parts = full.trim().split('-')
        val kept = parts.takeWhile { p -> p.isNotEmpty() && (p.all { it.isDigit() || it == '.' } || p == "devel" || p == "rc" || p.matches(Regex("rc\\d+"))) }
        return (if (kept.isEmpty()) full.trim() else kept.joinToString("-")).take(24)
    }

    /** 기기 기본 GPU 드라이버 이름·버전(예: "Qualcomm Adreno 610 · V@0615.65"). 처음 한 번 EGL로 읽는다. */
    @Volatile private var systemLabel: String? = null

    fun systemLabel(): String {
        systemLabel?.let { return it }
        val label = try { readSystemDriver() } catch (_: Throwable) { null } ?: L.t("기기 기본")
        systemLabel = label
        return label
    }

    private fun readSystemDriver(): String? {
        val egl = android.opengl.EGL14.eglGetDisplay(android.opengl.EGL14.EGL_DEFAULT_DISPLAY)
        if (!android.opengl.EGL14.eglInitialize(egl, IntArray(1), 0, IntArray(1), 0)) return null
        try {
            val attrs = intArrayOf(android.opengl.EGL14.EGL_RENDERABLE_TYPE, 4 /* ES2 */, android.opengl.EGL14.EGL_SURFACE_TYPE, android.opengl.EGL14.EGL_PBUFFER_BIT, android.opengl.EGL14.EGL_NONE)
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val n = IntArray(1)
            if (!android.opengl.EGL14.eglChooseConfig(egl, attrs, 0, configs, 0, 1, n, 0) || n[0] == 0) return null
            val ctx = android.opengl.EGL14.eglCreateContext(egl, configs[0], android.opengl.EGL14.EGL_NO_CONTEXT, intArrayOf(android.opengl.EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, android.opengl.EGL14.EGL_NONE), 0)
            val surf = android.opengl.EGL14.eglCreatePbufferSurface(egl, configs[0], intArrayOf(android.opengl.EGL14.EGL_WIDTH, 1, android.opengl.EGL14.EGL_HEIGHT, 1, android.opengl.EGL14.EGL_NONE), 0)
            try {
                if (!android.opengl.EGL14.eglMakeCurrent(egl, surf, surf, ctx)) return null
                val renderer = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER)?.trim().orEmpty()
                val version = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_VERSION).orEmpty()
                // "OpenGL ES 3.2 V@0615.65 (GIT@…)" → "V@0615.65", 다른 회사는 ES 버전 뒤 첫 낱말
                val driver = Regex("V@[0-9.]+").find(version)?.value
                    ?: version.removePrefix("OpenGL ES").trim().split(' ').drop(1).firstOrNull().orEmpty()
                return listOf(renderer, driver).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }
            } finally {
                android.opengl.EGL14.eglMakeCurrent(egl, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_CONTEXT)
                android.opengl.EGL14.eglDestroySurface(egl, surf)
                android.opengl.EGL14.eglDestroyContext(egl, ctx)
            }
        } finally {
            // eglTerminate는 하지 않는다: 같은 프로세스(:az)에서 게임이 EGL을 쓰고 있을 수 있다
        }
    }

    /** RF 코어(아드레노 전용)로 켤 드라이버인지: 앱에 든 Turnip 둘, 또는 직접 넣은 Azahar용 Turnip. */
    fun wantsRfCore(context: Context, id: String): Boolean {
        if (id in BUNDLES) return true
        if (id.isEmpty() || id == "system") return false
        return try {
            JSONObject(File(File(dir(context), id), "meta.json").readText()).optString("name").contains("Azahar", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    /** 이 게임(또는 전역)에 고른 드라이버의 .so. 없거나 기본이면 null. */
    fun selected(context: Context, gameKey: String?): File? {
        try { ensureBundled(context) } catch (_: Exception) {}
        // 기본값은 기기 기본 드라이버(사용자 결정: 여러 기기에서 쓰므로). 내장 Turnip은 고르면 쓴다.
        val id = Options.driver(context, gameKey).let { if (it == "system") "" else it }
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
