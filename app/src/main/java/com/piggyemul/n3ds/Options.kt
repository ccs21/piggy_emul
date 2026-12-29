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
    private val ON_OFF = c("1" to L.t("켬"), "0" to L.t("끔"))

    // ── 디스플레이 ──
    val RESOLUTION = Opt("resolution", L.t("내부 해상도"), L.t("높을수록 선명하지만 무거워요."), 
        // 2배까지는 0.25씩, 그 뒤로는 1씩(사용자 결정 2026-12-29). 리컴파일 엔진 메뉴(menu.rs RESOLUTIONS)와 같게
        c("1.25" to L.t("1.25배"), "1.5" to L.t("1.5배"), "1.75" to L.t("1.75배"), "2" to L.t("2배"), "3" to L.t("3배"), "4" to L.t("4배"), "5" to L.t("5배")), "2")
    val LAYOUT = Opt("layout", L.t("가로일 때 화면 배치"), L.t("기기를 가로로 들었을 때 3DS 두 화면을 한 화면에 놓는 방식이에요."),
        c("0" to L.t("위아래"), "2" to L.t("큰 화면 + 작은 화면"), "3" to L.t("좌우"), "1" to L.t("한 화면씩")), "0")
    val PORTRAIT_LAYOUT = Opt("portrait_layout", L.t("세로일 때 화면 배치"), L.t("기기를 세로로 들었을 때 3DS 두 화면을 위아래로 놓는 방식이에요."),
        c("0" to L.t("폭에 꽉 차게"), "2" to L.t("3DS 원래 크기 비율")), "0")
    val RIGHT_EYE = Opt("no_right_eye", L.t("오른쪽 눈 그리기 끄기"), L.t("입체 3D의 오른쪽 눈 화면을 그리지 않아 GPU 부담을 줄여요. 2D로만 보면 차이가 없어요."), ON_OFF, "1")
    val FILTER = Opt("linear_filter", L.t("화면 부드럽게"), L.t("확대할 때 픽셀 경계를 부드럽게 해요."), ON_OFF, "1")
    val TEXTURE_FILTER = Opt("texture_filter", L.t("텍스처 필터"), L.t("게임 텍스처를 확대할 때 매끈하게 다듬어요. 무거운 편이라 저사양 기기에선 느려질 수 있어요."),
        c("0" to L.t("없음"), "1" to "Anime4K", "2" to "Bicubic", "3" to "ScaleForce", "4" to "xBRZ", "5" to "MMPX"), "0")
    val VSYNC = Opt("vsync", L.t("수직 동기화"), L.t("화면 찢김을 막아요."), ON_OFF, "1")
    val SHOW_FPS = Opt("show_fps", L.t("FPS 표시"), L.t("게임 화면 오른쪽 위에 초당 프레임과 속도를 표시해요."), ON_OFF, "0")

    // ── 오디오 ──
    val VOLUME = Opt("volume", L.t("음량"), null, c("100" to "100%", "75" to "75%", "50" to "50%", "25" to "25%", "0" to L.t("끔")), "100")
    val STRETCH = Opt("audio_stretch", L.t("소리 늘이기"), L.t("게임이 느려질 때 소리가 끊기는 대신 늘어나요."), ON_OFF, "0")
    val REALTIME = Opt("realtime_audio", L.t("실시간 오디오"), L.t("게임 속도가 떨어져도 소리를 원래 속도로 내요."), ON_OFF, "0")

    // ── 게임패드 ──
    val BUTTONS = Opt("button_layout", L.t("버튼 배치"), L.t("Xbox 배치는 A↔B, X↔Y를 바꿔요."), c("nintendo" to L.t("닌텐도"), "xbox" to "Xbox"), "nintendo")
    val DEAD_ZONE = Opt("dead_zone", L.t("스틱 데드존"), L.t("스틱이 저절로 움직이면 올리세요."), c("5" to "5%", "10" to "10%", "15" to "15%", "20" to "20%", "25" to "25%"), "10")

    // ── 그래픽 ──
    val RENDERER = Opt("renderer", L.t("그래픽 백엔드"), null, c("vulkan" to "Vulkan", "opengl" to "OpenGL ES"), "vulkan")
    val ASYNC_SHADERS = Opt("async_shaders", L.t("비동기 셰이더"), L.t("처음 보는 장면에서 멈추는 대신 잠깐 덜 그려져요."), ON_OFF, "1")
    val SHADER_CACHE = Opt("shader_cache", L.t("셰이더 캐시"), L.t("만든 셰이더를 저장해 다음 실행부터 바로 써요."), ON_OFF, "1")
    val ACCURATE_MUL = Opt("accurate_mul", L.t("정확한 셰이더 계산"), L.t("그래픽이 깨지는 게임에서만 켜세요. 느려져요."), ON_OFF, "0")
    val CUSTOM_TEX = Opt("custom_textures", L.t("텍스처 교체"), L.t("텍스처 팩 폴더의 그림으로 게임 텍스처를 바꿔요."), ON_OFF, "0")
    val PRELOAD_TEX = Opt("preload_textures", L.t("교체 텍스처 미리 불러오기"), L.t("게임을 켤 때 텍스처 팩을 다 읽어 둬요. 끊김이 줄지만 켜는 데 오래 걸리고 메모리를 많이 써요."), ON_OFF, "0")
    val DUMP_TEX = Opt("dump_textures", L.t("텍스처 덤프"), L.t("게임이 쓰는 텍스처를 PNG로 저장해요. 텍스처 팩을 만들 때만 켜세요. 느려져요."), ON_OFF, "0")

    // ── 시스템 ──
    val NEW3DS = Opt("new3ds", L.t("New 3DS 모드"), L.t("자동: 게임에 New 3DS 기능이 있을 때만 켜요. New 3DS 전용 게임은 끔이어도 켜진 채로 실행해요."),
        c("auto" to L.t("자동"), "1" to L.t("켬"), "0" to L.t("끔")), "auto")
    val REGION = Opt("region", L.t("지역"), L.t("게임이 그 지역을 지원하지 않으면 게임의 지역으로 켜요."),
        c("5" to L.t("한국"), "0" to L.t("일본"), "1" to L.t("미국"), "2" to L.t("유럽"), "3" to L.t("호주"), "4" to L.t("중국"), "6" to L.t("대만")), L.consoleRegion())
    val LANGUAGE = Opt("language", L.t("언어"), L.t("게임에 그 언어가 없으면 게임이 다른 언어를 골라요."),
        c("7" to L.t("한국어"), "0" to L.t("일본어"), "1" to L.t("영어"), "2" to L.t("프랑스어"), "3" to L.t("독일어"), "4" to L.t("이탈리아어"), "5" to L.t("스페인어"),
            "6" to L.t("중국어(간체)"), "8" to L.t("네덜란드어"), "9" to L.t("포르투갈어"), "10" to L.t("러시아어"), "11" to L.t("중국어(번체)")), L.consoleLanguage())
    val THEME = Opt("theme", L.t("화면 배색"), L.t("앱 화면과 듀얼 화면 기기의 아래 화면 배경 색이에요."), c("dark" to L.t("다크"), "light" to L.t("라이트")), "dark", perGame = false)
    const val NAME_KEY = "username"
    const val NAME_DEFAULT = "Player"

    // ── 성능 ──
    val SPEED = Opt("speed", L.t("게임 속도 제한"), L.t("100% = 원래 속도(60fps). 무제한은 배속처럼 돌아요."),
        c("100" to "100% (60fps)", "50" to "50% (30fps)", "150" to "150%", "200" to "200%", "0" to L.t("무제한")), "100")
    val CPU_CLOCK = Opt("cpu_clock", L.t("CPU 클럭"), L.t("낮추면 가벼워지지만 게임이 느려질 수 있어요. 높이면 끊김이 줄 수 있어요."),
        c("100" to "100%", "50" to "50%", "75" to "75%", "125" to "125%", "150" to "150%", "200" to "200%"), "100")
    val SKIP_DUPLICATE = Opt("skip_duplicate", L.t("같은 프레임 건너뛰기"), L.t("바뀌지 않은 프레임은 다시 내보내지 않아요."), ON_OFF, "0")

    fun globalKey(key: String) = "opt.${key}"
    private fun gameKey(game: String, key: String) = "game.${game}.opt.${key}"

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

    /** 없어진 해상도 1배를 고른 곳(전역·게임별)은 가장 가까운 1.25배로 한 번 옮긴다. */
    private fun migrateResolution(context: Context) {
        val p = Library.prefs(context)
        val old = p.all.filter { (k, v) -> k.endsWith("opt.${RESOLUTION.key}") && v == "1" }.keys
        if (old.isEmpty()) return
        val e = p.edit()
        for (k in old) e.putString(k, "1.25")
        e.apply()
    }

    /** 빠진 내장 Turnip 26.3.3을 고른 곳(전역·게임별)은 지금 내장 드라이버로 옮긴다. */
    private fun migrateDriver(context: Context) {
        val p = Library.prefs(context)
        val old = p.all.filter { (k, v) -> k.endsWith("driver") && v == Drivers.BUNDLED_BEFORE }.keys
        if (old.isEmpty()) return
        val e = p.edit()
        for (k in old) e.putString(k, Drivers.BUNDLED)
        e.apply()
    }

    /** 앞 버전 설정(불리언·문자열 키)을 한 번 옮긴다. */
    fun migrate(context: Context) {
        val p = Library.prefs(context)
        if (p.getBoolean("opt.migrated", false)) {
            migrateResolution(context)
            migrateDriver(context)
            return
        }
        val e = p.edit()
        for ((old, opt) in listOf("renderer" to RENDERER, "resolution" to RESOLUTION, "cpu_clock" to CPU_CLOCK)) {
            p.all["global.${old}"]?.let { if (it is String) e.putString(globalKey(opt.key), it) }
        }
        p.all["global.driver"]?.let { if (it is String) e.putString(globalKey("driver"), it) }
        for ((old, opt) in listOf("async_shaders" to ASYNC_SHADERS, "shader_cache" to SHADER_CACHE, "show_fps" to SHOW_FPS)) {
            p.all["global.${old}"]?.let { if (it is Boolean) e.putString(globalKey(opt.key), if (it) "1" else "0") }
        }
        e.putBoolean("opt.migrated", true).apply()
        migrateResolution(context)
        migrateDriver(context)
    }

    // ── 드라이버(값이 목록에서 오는 특별한 항목) ──
    fun driver(context: Context, game: String?): String =
        (game?.let { Library.prefs(context).getString(gameKey(it, "driver"), null) }
            ?: Library.prefs(context).getString(globalKey("driver"), null) ?: "system")
            .let { if (it == Drivers.BUNDLED_BEFORE) Drivers.BUNDLED else it } // 런처에서 바로 켜면 옮기기 전일 수 있다
    fun driverChosen(context: Context): Boolean = Library.prefs(context).contains(globalKey("driver"))
    fun ownDriver(context: Context, game: String): String? = Library.prefs(context).getString(gameKey(game, "driver"), null)
    fun setDriver(context: Context, game: String?, value: String?) {
        val e = Library.prefs(context).edit()
        val k = if (game == null) globalKey("driver") else gameKey(game, "driver")
        if (value == null) e.remove(k) else e.putString(k, value)
        e.apply()
    }
}
