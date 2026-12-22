package com.piggyemul.n3ds

import android.content.Context

/**
 * 앱 설정 값: 전역 값 + 게임별 값(게임별 값이 있으면 그게 우선, 없으면 "공통 설정 따름").
 * 모두 문자열로 저장한다(prefs "opt.<키>", "game.<게임>.opt.<키>").
 */
object Options {
    class Choice(val value: String, val label: String)

    class Opt(
        val key: String,
        val label: String,
        val help: String?,
        val choices: List<Choice>,
        val default: String,
        /** 게임별로 바꿀 수 있는지(드라이버 추가, 업데이트 같은 건 전역만). */
        val perGame: Boolean = true,
    )

    private fun c(vararg pairs: Pair<String, String>) = pairs.map { Choice(it.first, it.second) }
    private val ON_OFF = c("1" to "켬", "0" to "끔")

    // ── 디스플레이 ──
    val RESOLUTION = Opt("resolution", "내부 해상도", "높을수록 선명하지만 무거워요.", c("1" to "1배", "2" to "2배", "3" to "3배", "4" to "4배"), "2")
    val LAYOUT = Opt("layout", "가로일 때 화면 배치", "기기를 가로로 들었을 때 3DS 두 화면을 한 화면에 놓는 방식이에요.",
        c("0" to "위아래", "2" to "큰 화면 + 작은 화면", "3" to "좌우", "1" to "한 화면씩"), "0")
    val PORTRAIT_LAYOUT = Opt("portrait_layout", "세로일 때 화면 배치", "기기를 세로로 들었을 때 3DS 두 화면을 위아래로 놓는 방식이에요.",
        c("0" to "폭에 꽉 차게", "2" to "3DS 원래 크기 비율"), "0")
    val RIGHT_EYE = Opt("no_right_eye", "오른쪽 눈 그리기 끄기", "입체 3D의 오른쪽 눈 화면을 그리지 않아 GPU 부담을 줄여요. 2D로만 보면 차이가 없어요.", ON_OFF, "1")
    val FILTER = Opt("linear_filter", "화면 부드럽게", "확대할 때 픽셀 경계를 부드럽게 해요.", ON_OFF, "1")
    val VSYNC = Opt("vsync", "수직 동기화", "화면 찢김을 막아요.", ON_OFF, "1")
    val SHOW_FPS = Opt("show_fps", "FPS 표시", "게임 화면 오른쪽 위에 초당 프레임과 속도를 표시해요.", ON_OFF, "0")

    // ── 오디오 ──
    val VOLUME = Opt("volume", "음량", null, c("100" to "100%", "75" to "75%", "50" to "50%", "25" to "25%", "0" to "끔"), "100")
    val STRETCH = Opt("audio_stretch", "소리 늘이기", "게임이 느려질 때 소리가 끊기는 대신 늘어나요.", ON_OFF, "0")
    val REALTIME = Opt("realtime_audio", "실시간 오디오", "게임 속도가 떨어져도 소리를 원래 속도로 내요.", ON_OFF, "0")

    // ── 게임패드 ──
    val BUTTONS = Opt("button_layout", "버튼 배치", "Xbox 배치는 A↔B, X↔Y를 바꿔요.", c("nintendo" to "닌텐도", "xbox" to "Xbox"), "nintendo")
    val DEAD_ZONE = Opt("dead_zone", "스틱 데드존", "스틱이 저절로 움직이면 올리세요.", c("5" to "5%", "10" to "10%", "15" to "15%", "20" to "20%", "25" to "25%"), "10")
    // 가상 패드: 두 실행 모드가 같은 값·같은 배치 파일(공통 files/config/touch.toml, 게임별 files/config/touch/<게임>.toml, 리컴파일 엔진 형식)을 쓴다
    val TOUCH_PAD = Opt("touch_pad", "가상 패드", "화면에 버튼을 그려 손가락으로 조작해요. 게임패드를 누르면 저절로 숨고, 화면을 터치하면 다시 나와요.", ON_OFF, "1")
    val TOUCH_ALPHA = Opt("touch_alpha", "가상 패드 진하기", "버튼이 게임 화면을 가리는 정도예요.", c("100" to "보통", "60" to "연하게", "160" to "진하게"), "100")

    // ── 그래픽 ──
    val RENDERER = Opt("renderer", "그래픽 백엔드", null, c("vulkan" to "Vulkan", "opengl" to "OpenGL ES"), "vulkan")
    val ASYNC_SHADERS = Opt("async_shaders", "비동기 셰이더", "처음 보는 장면에서 멈추는 대신 잠깐 덜 그려져요.", ON_OFF, "1")
    val SHADER_CACHE = Opt("shader_cache", "셰이더 캐시", "만든 셰이더를 저장해 다음 실행부터 바로 써요.", ON_OFF, "1")
    val ACCURATE_MUL = Opt("accurate_mul", "정확한 셰이더 계산", "그래픽이 깨지는 게임에서만 켜세요. 느려져요.", ON_OFF, "0")
    val CUSTOM_TEX = Opt("custom_textures", "텍스처 교체", "텍스처 팩 폴더의 그림으로 게임 텍스처를 바꿔요.", ON_OFF, "0")
    val PRELOAD_TEX = Opt("preload_textures", "교체 텍스처 미리 불러오기", "게임을 켤 때 텍스처 팩을 다 읽어 둬요. 끊김이 줄지만 켜는 데 오래 걸리고 메모리를 많이 써요.", ON_OFF, "0")
    val DUMP_TEX = Opt("dump_textures", "텍스처 덤프", "게임이 쓰는 텍스처를 PNG로 저장해요. 텍스처 팩을 만들 때만 켜세요. 느려져요.", ON_OFF, "0")

    // ── 시스템 ──
    val NEW3DS = Opt("new3ds", "New 3DS 모드", "자동: 게임에 New 3DS 기능이 있을 때만 켜요. New 3DS 전용 게임은 끔이어도 켜진 채로 실행해요.",
        c("auto" to "자동", "1" to "켬", "0" to "끔"), "auto")
    val REGION = Opt("region", "지역", "게임이 그 지역을 지원하지 않으면 게임의 지역으로 켜요.",
        c("5" to "한국", "0" to "일본", "1" to "미국", "2" to "유럽", "3" to "호주", "4" to "중국", "6" to "대만"), "5")
    val LANGUAGE = Opt("language", "언어", "게임에 그 언어가 없으면 게임이 다른 언어를 골라요.",
        c("7" to "한국어", "0" to "일본어", "1" to "영어", "2" to "프랑스어", "3" to "독일어", "4" to "이탈리아어", "5" to "스페인어",
            "6" to "중국어(간체)", "8" to "네덜란드어", "9" to "포르투갈어", "10" to "러시아어", "11" to "중국어(번체)"), "7")
    const val NAME_KEY = "username"
    const val NAME_DEFAULT = "Piggy"

    // ── 성능 ──
    val SPEED = Opt("speed", "게임 속도 제한", "100% = 원래 속도(60fps). 무제한은 빨리 감기처럼 돌아요.",
        c("100" to "100% (60fps)", "50" to "50% (30fps)", "150" to "150%", "200" to "200%", "0" to "무제한"), "100")
    val CPU_CLOCK = Opt("cpu_clock", "CPU 클럭", "낮추면 가벼워지지만 게임이 느려질 수 있어요. 높이면 끊김이 줄 수 있어요.",
        c("100" to "100%", "50" to "50%", "75" to "75%", "125" to "125%", "150" to "150%", "200" to "200%"), "100")
    val SKIP_DUPLICATE = Opt("skip_duplicate", "같은 프레임 건너뛰기", "바뀌지 않은 프레임은 다시 내보내지 않아요.", ON_OFF, "0")

    private fun globalKey(key: String) = "opt.$key"
    private fun gameKey(game: String, key: String) = "game.$game.opt.$key"

    fun global(context: Context, opt: Opt) = Library.prefs(context).getString(globalKey(opt.key), null) ?: opt.default
    fun own(context: Context, game: String, opt: Opt): String? = Library.prefs(context).getString(gameKey(game, opt.key), null)
    fun get(context: Context, game: String?, opt: Opt): String = game?.let { own(context, it, opt) } ?: global(context, opt)
    fun on(context: Context, game: String?, opt: Opt) = get(context, game, opt) == "1"
    fun setGlobal(context: Context, opt: Opt, value: String) = Library.prefs(context).edit().putString(globalKey(opt.key), value).apply()
    fun setOwn(context: Context, game: String, opt: Opt, value: String?) {
        val e = Library.prefs(context).edit()
        if (value == null) e.remove(gameKey(game, opt.key)) else e.putString(gameKey(game, opt.key), value)
        e.apply()
    }

    fun label(opt: Opt, value: String) = opt.choices.firstOrNull { it.value == value }?.label ?: value

    /** 값 고르기 순서: 게임별이면 "공통 설정 따름"(null) → 선택지들. */
    fun next(context: Context, game: String?, opt: Opt) {
        if (game == null) {
            val i = opt.choices.indexOfFirst { it.value == global(context, opt) }
            setGlobal(context, opt, opt.choices[(i + 1) % opt.choices.size].value)
            return
        }
        val current = own(context, game, opt)
        val i = if (current == null) -1 else opt.choices.indexOfFirst { it.value == current }
        setOwn(context, game, opt, if (i + 1 >= opt.choices.size) null else opt.choices[i + 1].value)
    }

    fun name(context: Context): String = Library.prefs(context).getString(globalKey(NAME_KEY), null) ?: NAME_DEFAULT
    fun setName(context: Context, name: String) = Library.prefs(context).edit().putString(globalKey(NAME_KEY), name.take(10)).apply()

    /** 앞 버전 설정(불리언·문자열 키)을 한 번 옮긴다. */
    fun migrate(context: Context) {
        val p = Library.prefs(context)
        if (p.getBoolean("opt.migrated", false)) return
        val e = p.edit()
        for ((old, opt) in listOf("renderer" to RENDERER, "resolution" to RESOLUTION, "cpu_clock" to CPU_CLOCK)) {
            p.all["global.$old"]?.let { if (it is String) e.putString(globalKey(opt.key), it) }
        }
        p.all["global.driver"]?.let { if (it is String) e.putString(globalKey("driver"), it) }
        for ((old, opt) in listOf("async_shaders" to ASYNC_SHADERS, "shader_cache" to SHADER_CACHE, "show_fps" to SHOW_FPS)) {
            p.all["global.$old"]?.let { if (it is Boolean) e.putString(globalKey(opt.key), if (it) "1" else "0") }
        }
        e.putBoolean("opt.migrated", true).apply()
    }

    // ── 드라이버(값이 목록에서 오는 특별한 항목) ──
    fun driver(context: Context, game: String?): String =
        game?.let { Library.prefs(context).getString(gameKey(it, "driver"), null) }
            ?: Library.prefs(context).getString(globalKey("driver"), null) ?: "system"
    fun ownDriver(context: Context, game: String): String? = Library.prefs(context).getString(gameKey(game, "driver"), null)
    fun setDriver(context: Context, game: String?, value: String?) {
        val e = Library.prefs(context).edit()
        val k = if (game == null) globalKey("driver") else gameKey(game, "driver")
        if (value == null) e.remove(k) else e.putString(k, value)
        e.apply()
    }
}
