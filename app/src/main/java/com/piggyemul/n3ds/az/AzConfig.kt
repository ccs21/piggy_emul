package com.piggyemul.n3ds.az

import android.content.Context
import com.piggyemul.n3ds.Library
import java.io.File

/**
 * Piggy 설정을 Azahar 코어의 config.ini로 옮긴다. 게임을 켤 때마다 다시 쓴다.
 * 저사양 기본값: Vulkan, 내부 해상도 1배, 비동기 셰이더 컴파일, 디스크 셰이더 캐시, 오디오 늘이기 끔.
 */
object AzConfig {
    fun userDir(context: Context): File = File(context.filesDir, "az").apply { mkdirs() }

    fun write(context: Context, gameKey: String?, titleId: String?, secondScreen: Boolean) {
        val user = userDir(context)
        fun s(key: String, def: String) = Library.forGameStr(context, gameKey, key, def)
        fun b(key: String, def: Boolean) = if (Library.forGameKey(context, gameKey, key, def)) "1" else "0"

        val ini = buildString {
            appendLine("[Core]")
            appendLine("use_cpu_jit = 1")
            appendLine("cpu_clock_percentage = ${s("cpu_clock", "100")}")
            appendLine("[Renderer]")
            appendLine("graphics_api = ${if (s("renderer", "vulkan") == "opengl") 1 else 2}")
            appendLine("resolution_factor = ${s("resolution", "1")}")
            appendLine("async_shader_compilation = ${b("async_shaders", true)}")
            appendLine("use_disk_shader_cache = ${b("shader_cache", true)}")
            appendLine("use_hw_shader = 1")
            appendLine("shaders_accurate_mul = ${b("accurate_mul", false)}")
            appendLine("use_vsync = ${b("vsync", true)}")
            appendLine("frame_limit = ${s("frame_limit", "100")}")
            appendLine("texture_filter = 0")
            appendLine("[Layout]")
            // 화면이 두 개인 기기: 첫 화면엔 위 화면만(SingleScreen), 아래 화면은 두 번째 화면에.
            appendLine("layout_option = ${if (secondScreen) 1 else 0}")
            appendLine("[Audio]")
            appendLine("enable_audio_stretching = ${b("audio_stretch", false)}")
            appendLine("enable_realtime_audio = ${b("realtime_audio", false)}")
            appendLine("[Camera]")
            appendLine("camera_outer_right_name = blank")
            appendLine("camera_outer_left_name = blank")
            appendLine("camera_inner_name = blank")
            appendLine("[System]")
            appendLine("is_new_3ds = ${b("new3ds", true)}")
            appendLine("region_value = -1")
        }
        File(user, "config").apply { mkdirs() }.resolve("config.ini").writeText(ini)

        // 콘솔 키: 사용자가 설정에서 가져온 파일만 쓴다(앱에 키를 넣지 않음).
        val keys = Library.keysFile(context)
        val target = File(user, "sysdata/aes_keys.txt")
        if (keys.isFile) {
            target.parentFile?.mkdirs()
            keys.copyTo(target, overwrite = true)
        }
    }
}
