package com.piggyemul.n3ds.az

import com.piggyemul.n3ds.L

import android.content.Context
import com.piggyemul.n3ds.Library
import com.piggyemul.n3ds.Options
import java.io.File

/**
 * Piggy 설정을 Azahar 코어의 config.ini로 옮긴다. 게임을 켤 때마다 다시 쓴다.
 * 저사양 기본값: Vulkan, 내부 해상도 2배, 비동기 셰이더 컴파일, 디스크 셰이더 캐시, 오디오 늘이기 끔.
 */
object AzConfig {
    fun userDir(context: Context): File = File(context.filesDir, "az").apply { mkdirs() }

    private const val LOADING = "-loading.flag"

    private fun loadingFlags(context: Context): List<File> =
        File(userDir(context), "shaders/vulkan/pipeline").listFiles { f -> f.name.endsWith(LOADING) }.orEmpty().toList()

    /**
     * 엔진은 셰이더를 준비하는 동안 "<제목 ID>-loading.flag"를 두고, 다음에 켤 때 그게 남아 있으면 코드 17로 멈춘다.
     * 스스로는 지우지 않아 계속 막히므로, 엔진을 켜기 전에 그 게임의 셰이더 캐시와 함께 지워 새로 만들게 한다.
     */
    fun recoverShaderCache(context: Context) {
        for (flag in loadingFlags(context)) {
            val id = flag.name.removeSuffix(LOADING)
            if (!id.matches(Regex("[0-9A-Fa-f]{16}"))) continue
            val vulkan = File(userDir(context), "shaders/vulkan")
            // 표시는 마지막에: 지우다 꺼져도 다음에 다시 지운다
            File(vulkan, "pipeline").listFiles { f -> f.name.startsWith("${id}-") && f.name.endsWith(".bin") }?.forEach { it.delete() }
            File(vulkan, "transferable").listFiles { f -> f.name.startsWith("${id}_") && f.name.endsWith(".vkch") }?.forEach { it.delete() }
            flag.delete()
            android.util.Log.w("PiggyAz", "셰이더 준비 중 꺼진 게임의 캐시를 지움: ${id}")
        }
    }

    /** 지난 실행의 일반 실행 엔진 로그를 Android/data/<앱>/files/logs/로 복사한다. 엔진을 켜기 전에 부를 것(켜면 새로 쓴다). */
    fun copyLog(context: Context) {
        try {
            val out = context.getExternalFilesDir("logs") ?: return
            val log = File(userDir(context), "log/azahar_log.txt")
            if (log.isFile && log.length() < 20_000_000) log.copyTo(File(out, "general-log.txt"), overwrite = true)
        } catch (e: Exception) {
            android.util.Log.w("PiggyAz", "로그를 복사하지 못함: ${e}")
        }
    }

    /** 셰이더를 준비하는 중에 정상으로 끝냈으면 꺼진 게 아니므로 표시만 지운다(캐시는 그대로). */
    fun clearLoadingFlags(context: Context) = loadingFlags(context).forEach { it.delete() }

    /**
     * 텍스처 팩·덤프 폴더: PC나 파일 관리자로 넣고 뺄 수 있게 외부 앱 폴더에 둔다.
     * Android/data/<앱>/files/load/textures/<게임 ID>/ (교체), .../dump/textures/<게임 ID>/ (덤프)
     */
    fun textureRoot(context: Context): File = (context.getExternalFilesDir(null) ?: context.filesDir).apply { mkdirs() }
    fun loadDir(context: Context): File = File(textureRoot(context), "load").apply { File(this, "textures").mkdirs() }
    fun dumpDir(context: Context): File = File(textureRoot(context), "dump").apply { File(this, "textures").mkdirs() }

    /**
     * 덤프 폴더마다 pack.json(새 해시 방식)을 둔다. 코어는 게임 시작 때 만들려 하지만 그때는 게임 폴더가 아직 없어
     * 못 만들고, pack.json 없이 교체 폴더에 넣으면 옛 해시로 찾아 덤프한 파일이 안 맞는다.
     */
    fun writePackConfigs(context: Context) {
        val games = File(dumpDir(context), "textures").listFiles() ?: return
        for (game in games) {
            val config = File(game, "pack.json")
            if (!game.isDirectory || config.exists()) continue
            try {
                config.writeText("{\n    \"author\": \"\",\n    \"version\": \"1.0.0\",\n    \"description\": \"\",\n" +
                    "    \"options\": {\n        \"skip_mipmap\": false,\n        \"flip_png_files\": true,\n        \"use_new_hash\": true\n    }\n}\n")
            } catch (_: Exception) {
            }
        }
    }

    /**
     * regions: 게임의 지역 잠금 비트(-1 모름). n3ds: 0 없음, 1 New 3DS 강화, 2 New 3DS 메모리 모드 필요.
     * 돌려주는 값: 실제로 New 3DS 모드를 켰는지와, 사용자가 끔인데 켠 경우의 안내.
     */
    fun write(context: Context, gameKey: String?, titleId: String?, secondScreen: Boolean, regions: Int = -1, n3ds: Int = 0): String? {
        val user = userDir(context)
        fun s(opt: Options.Opt) = Options.get(context, gameKey, opt)
        fun b(opt: Options.Opt) = if (Options.on(context, gameKey, opt)) "1" else "0"

        var notice: String? = null
        val new3ds = when (s(Options.NEW3DS)) {
            "1" -> true
            "0" -> if (n3ds == 2) { notice = L.t("이 게임은 New 3DS가 필요해서 New 3DS 모드로 켰어요"); true } else false
            else -> n3ds > 0
        }
        // 지역: 게임이 고른 지역을 지원하면 그 지역, 아니면 게임의 지역(자동)
        val preferred = s(Options.REGION).toIntOrNull() ?: -1
        val region = when {
            preferred < 0 -> -1
            regions < 0 -> preferred
            regions and (1 shl preferred) != 0 -> preferred
            else -> -1
        }
        val speed = s(Options.SPEED).toIntOrNull() ?: 100
        val ini = buildString {
            appendLine("[Core]")
            appendLine("use_cpu_jit = 1")
            appendLine("cpu_clock_percentage = ${s(Options.CPU_CLOCK)}")
            appendLine("[Renderer]")
            appendLine("graphics_api = ${if (s(Options.RENDERER) == "opengl") 1 else 2}")
            appendLine("resolution_factor = ${s(Options.RESOLUTION)}")
            appendLine("async_shader_compilation = ${b(Options.ASYNC_SHADERS)}")
            appendLine("use_disk_shader_cache = ${b(Options.SHADER_CACHE)}")
            appendLine("use_hw_shader = 1")
            appendLine("shaders_accurate_mul = ${b(Options.ACCURATE_MUL)}")
            appendLine("use_vsync = ${b(Options.VSYNC)}")
            appendLine("frame_limit = ${speed}")
            appendLine("use_skip_duplicate_frames = ${b(Options.SKIP_DUPLICATE)}")
            appendLine("disable_right_eye_render = ${b(Options.RIGHT_EYE)}")
            appendLine("filter_mode = ${b(Options.FILTER)}")
            appendLine("texture_filter = ${s(Options.TEXTURE_FILTER)}")
            appendLine("[Utility]")
            appendLine("custom_textures = ${b(Options.CUSTOM_TEX)}")
            appendLine("preload_textures = ${b(Options.PRELOAD_TEX)}")
            appendLine("dump_textures = ${b(Options.DUMP_TEX)}")
            appendLine("async_custom_loading = 1")
            appendLine("[Layout]")
            // 화면이 두 개인 기기: 첫 화면엔 위 화면만(SingleScreen), 아래 화면은 두 번째 화면에.
            appendLine("layout_option = ${if (secondScreen) 1 else s(Options.LAYOUT)}")
            // 세로로 들었을 때는 Azahar가 portrait_layout_option을 쓴다(0 폭에 꽉 차게, 2 원래 크기 비율)
            appendLine("portrait_layout_option = ${s(Options.PORTRAIT_LAYOUT)}")
            appendLine("[Audio]")
            appendLine("enable_audio_stretching = ${b(Options.STRETCH)}")
            appendLine("enable_realtime_audio = ${b(Options.REALTIME)}")
            appendLine("volume = ${(s(Options.VOLUME).toIntOrNull() ?: 100) / 100.0}")
            appendLine("[Camera]")
            appendLine("camera_outer_right_name = blank")
            appendLine("camera_outer_left_name = blank")
            appendLine("camera_inner_name = blank")
            appendLine("[System]")
            appendLine("is_new_3ds = ${if (new3ds) 1 else 0}")
            appendLine("region_value = ${region}")
        }
        File(user, "config").apply { mkdirs() }.resolve("config.ini").writeText(ini)

        // 콘솔 키: 사용자가 설정에서 가져온 파일만 쓴다(앱에 키를 넣지 않음).
        val keys = Library.keysFile(context)
        val target = File(user, "sysdata/aes_keys.txt")
        if (keys.isFile) {
            target.parentFile?.mkdirs()
            keys.copyTo(target, overwrite = true)
        }
        return notice
    }
}
