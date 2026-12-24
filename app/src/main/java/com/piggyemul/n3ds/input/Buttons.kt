package com.piggyemul.n3ds.input

import com.piggyemul.n3ds.L

import android.content.Context
import android.view.KeyEvent
import java.io.File

/**
 * 버튼 맵핑·단축키·A/B 배치. 리컴파일 엔진과 같은 파일·같은 이름을 쓴다(엔진 frontend/src/piggy_buttons.rs, input.rs):
 *  - 공통 files/config/buttons.toml: layout("Nintendo"/"Xbox"), [mapping] 3DS 입력 = 기기 키, [shortcuts] 이름 = ["FN+L1", ...]
 *  - 게임별 files/config/buttons/<게임>.toml: [mapping]만(공통 위에 덮음)
 * 기기 키 이름(engine settings::Key): A B X Y L R L2 R2 L3 R3 Select Start Up Down Left Right
 * LeftStickUp.. RightStickRight, Off(끔). 단축키 글자(engine input NAMES): L1 R1 대신, FN 추가.
 */
object Buttons {
    /** 3DS 입력: 이름, 화면 이름. 엔진 MAPPED와 같은 순서·이름. Touch·Blow는 일반 실행에선 다른 방법으로 해서 뺌. */
    val INPUTS = listOf(
        "A" to "A", "B" to "B", "X" to "X", "Y" to "Y", "L" to "L", "R" to "R",
        "Start" to "START", "Select" to "SELECT", "ZL" to "ZL", "ZR" to "ZR",
        "Up" to L.t("십자 ↑"), "Down" to L.t("십자 ↓"), "Left" to L.t("십자 ←"), "Right" to L.t("십자 →"),
        "CircleUp" to L.t("슬라이드 패드 ↑"), "CircleDown" to L.t("슬라이드 패드 ↓"), "CircleLeft" to L.t("슬라이드 패드 ←"), "CircleRight" to L.t("슬라이드 패드 →"),
        "CStickUp" to L.t("C 스틱 ↑"), "CStickDown" to L.t("C 스틱 ↓"), "CStickLeft" to L.t("C 스틱 ←"), "CStickRight" to L.t("C 스틱 →"),
    )

    /** 기기 키: 맵핑 이름(Key), 단축키 글자, 화면 이름. */
    class Pad(val key: String, val word: String, val label: String)
    val PADS = listOf(
        Pad("A", "A", "A"), Pad("B", "B", "B"), Pad("X", "X", "X"), Pad("Y", "Y", "Y"),
        Pad("L", "L1", "L1"), Pad("R", "R1", "R1"), Pad("L2", "L2", "L2"), Pad("R2", "R2", "R2"),
        Pad("L3", "L3", L.t("L3(왼쪽 스틱 누름)")), Pad("R3", "R3", L.t("R3(오른쪽 스틱 누름)")),
        Pad("Select", "Select", "SELECT"), Pad("Start", "Start", "START"),
        Pad("", "FN", L.t("뒤로/홈(FN)")),
        Pad("Up", "Up", L.t("십자 ↑")), Pad("Down", "Down", L.t("십자 ↓")), Pad("Left", "Left", L.t("십자 ←")), Pad("Right", "Right", L.t("십자 →")),
        Pad("LeftStickUp", "LeftStickUp", L.t("왼쪽 스틱 ↑")), Pad("LeftStickDown", "LeftStickDown", L.t("왼쪽 스틱 ↓")),
        Pad("LeftStickLeft", "LeftStickLeft", L.t("왼쪽 스틱 ←")), Pad("LeftStickRight", "LeftStickRight", L.t("왼쪽 스틱 →")),
        Pad("RightStickUp", "RightStickUp", L.t("오른쪽 스틱 ↑")), Pad("RightStickDown", "RightStickDown", L.t("오른쪽 스틱 ↓")),
        Pad("RightStickLeft", "RightStickLeft", L.t("오른쪽 스틱 ←")), Pad("RightStickRight", "RightStickRight", L.t("오른쪽 스틱 →")),
    )

    fun padByKey(key: String) = PADS.firstOrNull { it.key == key && key.isNotEmpty() }
    fun padByWord(word: String) = PADS.firstOrNull { it.word.equals(word, ignoreCase = true) }

    /** 안드로이드 키 → 단축키 글자(엔진 android/src/lib.rs와 같음). */
    fun word(keyCode: Int): String? = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> "A"; KeyEvent.KEYCODE_BUTTON_B -> "B"
        KeyEvent.KEYCODE_BUTTON_X -> "X"; KeyEvent.KEYCODE_BUTTON_Y -> "Y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "L1"; KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
        KeyEvent.KEYCODE_BUTTON_L2 -> "L2"; KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"; KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "Select"; KeyEvent.KEYCODE_BUTTON_START -> "Start"
        KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> "FN"
        KeyEvent.KEYCODE_DPAD_UP -> "Up"; KeyEvent.KEYCODE_DPAD_DOWN -> "Down"
        KeyEvent.KEYCODE_DPAD_LEFT -> "Left"; KeyEvent.KEYCODE_DPAD_RIGHT -> "Right"
        else -> null
    }

    /** 단축키: 이름, 화면 이름, 기본 조합(엔진 Shortcut::defaults와 같음), 일반 실행에만 있는지. */
    class Shortcut(val name: String, val label: String, val defaults: List<List<String>>, val normalOnly: Boolean = false)
    val SHORTCUTS = listOf(
        Shortcut("Menu", L.t("게임 중 메뉴"), listOf(listOf("FN"), listOf("L3", "R2"))),
        Shortcut("Quit", L.t("게임 끝내기"), listOf(listOf("FN", "Start"), listOf("L3", "Start"))),
        Shortcut("Swap", L.t("위아래 화면 바꾸기"), listOf(listOf("FN", "L1"), listOf("L3", "L1"), listOf("L2"))),
        Shortcut("OneScreen", L.t("한 화면만 보기"), listOf(listOf("FN", "R1"), listOf("L3", "R1"))),
        Shortcut("Layout", L.t("화면 배치 바꾸기"), emptyList()),
        Shortcut("Dpad", L.t("십자 버튼을 슬라이드 패드로"), listOf(listOf("FN", "Select"), listOf("L3", "Select"))),
        Shortcut("RightStick", L.t("오른쪽 스틱 역할 바꾸기"), listOf(listOf("R3"))),
        Shortcut("Fps", L.t("FPS 표시"), emptyList()),
        Shortcut("FastForward", L.t("배속 켜기/끄기"), emptyList()),
        Shortcut("FastForwardHold", L.t("배속 (누르고 있는 동안)"), emptyList()),
        Shortcut("SaveState", L.t("상태 저장 (슬롯 1)"), listOf(listOf("Select", "L1")), normalOnly = true),
        Shortcut("LoadState", L.t("상태 불러오기 (슬롯 1)"), listOf(listOf("Select", "R1")), normalOnly = true),
    )

    // ── 파일 ──

    /** 배속 속도(엔진 settings.fast_forward와 같은 값): 2·3·4배, 1000 = 제한 없음 */
    val FAST_SPEEDS = listOf(2, 3, 4, 1000)
    fun fastLabel(speed: Int) = if (speed >= 1000) L.t("무제한") else L.f("{0}배", speed)
    fun fastSpeed(s: Shared) = s.fastForward?.takeIf { it in FAST_SPEEDS } ?: 2

    class Shared(var fastForward: Int? = null, var layout: String? = null, val mapping: MutableMap<String, String> = sortedMapOf(), val shortcuts: MutableMap<String, List<String>> = sortedMapOf())

    fun sharedFile(context: Context) = File(context.filesDir, "config/buttons.toml")
    fun gameFile(context: Context, game: String) = File(context.filesDir, "config/buttons/" + game.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".toml")

    /** 간단한 TOML 읽기: 맨 위 layout, [mapping] 키 = "값", [shortcuts] 키 = ["..", ".."]. */
    fun load(f: File): Shared {
        val out = Shared()
        val text = try { f.readText() } catch (_: Exception) { return out }
        var table = ""
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("[")) { table = line.removeSurrounding("[", "]").trim(); continue }
            val key = line.substringBefore('=').trim().removeSurrounding("\"")
            val value = line.substringAfter('=', "").trim()
            when (table) {
                "" -> when (key) {
                    "layout" -> out.layout = value.removeSurrounding("\"")
                    "fast_forward" -> out.fastForward = value.toIntOrNull()
                }
                "mapping" -> out.mapping[key] = value.removeSurrounding("\"")
                "shortcuts" -> out.shortcuts[key] = value.removeSurrounding("[", "]").split(',').map { it.trim().removeSurrounding("\"") }.filter { it.isNotEmpty() }
            }
        }
        return out
    }

    fun save(f: File, s: Shared, withShared: Boolean) {
        val out = StringBuilder()
        if (withShared && s.layout != null) out.append("layout = \"").append(s.layout).append("\"\n")
        if (withShared && s.fastForward != null) out.append("fast_forward = ").append(s.fastForward).append("\n")
        out.append("\n[mapping]\n")
        for ((k, v) in s.mapping) out.append(k).append(" = \"").append(v).append("\"\n")
        if (withShared) {
            out.append("\n[shortcuts]\n")
            for ((k, v) in s.shortcuts) out.append(k).append(" = [").append(v.joinToString(", ") { "\"${it}\"" }).append("]\n")
        }
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".new")
        tmp.writeText(out.toString())
        if (!tmp.renameTo(f)) { f.writeText(out.toString()); tmp.delete() }
    }

    fun xbox(context: Context) = load(sharedFile(context)).layout == "Xbox"

    // ── 한 게임에서 쓰는 값 ──

    /** 3DS 입력 하나를 누르는 기기 키(단축키 글자), 없으면 null. 게임별 → 공통 → 기본(엔진 bound/default_key와 같음). */
    fun bound(input: String, shared: Shared, own: Map<String, String>): String? {
        val key = own[input] ?: shared.mapping[input]
        if (key != null) return if (key == "Off") null else padByKey(key)?.word
        val xbox = false // A/B 배치 설정은 없앰(맵핑으로 정함, 사용자 2026-12-23)
        return when (input) {
            "A" -> if (xbox) "B" else "A"
            "B" -> if (xbox) "A" else "B"
            "X" -> if (xbox) "Y" else "X"
            "Y" -> if (xbox) "X" else "Y"
            "L" -> "L1"; "R" -> "R1"; "Start" -> "Start"; "Select" -> "Select"
            "ZL" -> "L2"; "ZR" -> "R2"
            "Up", "Down", "Left", "Right" -> input
            else -> null
        }
    }

    /** 단축키 하나의 조합들(설정에 있으면 그것, 없으면 기본). 메뉴는 비울 수 없다. */
    fun combos(shared: Shared, s: Shortcut): List<List<String>> {
        val set = shared.shortcuts[s.name] ?: return s.defaults
        val list = set.map { it.split('+').map { w -> w.trim() } }.filter { it.isNotEmpty() && it.all { w -> padByWord(w) != null } }
            .map { it.map { w -> padByWord(w)!!.word } }
        return if (list.isEmpty() && s.name == "Menu") s.defaults else list
    }
}
