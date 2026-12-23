package com.piggyemul.n3ds.input

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.TextView
import com.piggyemul.n3ds.RowsActivity
import com.piggyemul.n3ds.Ui

/**
 * 버튼 맵핑·단축키 화면. extra "page" = "map"(버튼 맵핑) / "shortcuts", "game"이 있으면 그 게임만의 맵핑.
 * 값은 리컴파일 엔진과 같은 파일(Buttons.kt)에 저장: 두 실행 모드가 똑같이 쓴다.
 */
class ButtonMapActivity : RowsActivity() {
    companion object {
        fun open(context: Context, page: String, game: String? = null, gameName: String? = null) =
            context.startActivity(Intent(context, ButtonMapActivity::class.java).putExtra("page", page).putExtra("game", game).putExtra("gameName", gameName))
    }

    private var game: String? = null
    private val B = Buttons

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = intent.getStringExtra("game")
        val gameName = intent.getStringExtra("gameName")
        if (intent.getStringExtra("page") == "shortcuts") shortcuts() else map(gameName)
    }

    private fun shared() = B.load(B.sharedFile(this))
    private fun own() = game?.let { B.load(B.gameFile(this, it)) }

    private fun map(gameName: String?) {
        page("버튼 맵핑", if (game != null) "$gameName · 이 게임만 (일반·리컴파일 같이 적용)" else "모든 게임 (일반·리컴파일 같이 적용)")
        note("3DS 버튼을 누르고, 쓸 기기 버튼이나 스틱 방향을 누르세요. 게임별로 정하지 않은 건 공통 맵핑을 따라요.")
        if (game == null) {
            row("A/B 배치", "Xbox 배치는 A↔B, X↔Y를 바꿔요(맵핑하지 않은 버튼에만).", { if (shared().layout == "Xbox") "Xbox" else "닌텐도" }) {
                val s = shared(); s.layout = if (s.layout == "Xbox") "Nintendo" else "Xbox"; B.save(B.sharedFile(this), s, true)
            }
        }
        for ((input, label) in B.INPUTS) {
            row(label, null, { valueOf(input) }) { capture("$label 에 쓸 버튼", single = true) { words -> setMap(input, words?.firstOrNull()) } }
        }
        section("되돌리기")
        row(if (game != null) "이 게임 맵핑 지우기 (공통 따름)" else "모두 기본값으로", null) {
            confirm(if (game != null) "이 게임의 맵핑을 지우고 공통 맵핑을 따를까요?" else "버튼 맵핑을 모두 기본값으로 되돌릴까요?") {
                if (game != null) B.save(B.gameFile(this, game!!), Buttons.Shared(), false)
                else { val s = shared(); s.mapping.clear(); B.save(B.sharedFile(this), s, true) }
                refreshAll()
            }
        }
    }

    /** 지금 값: 정해진 기기 키(게임별이면 "공통 (..)"). */
    private fun valueOf(input: String): String {
        val own = own()
        val shared = shared()
        val mine = if (own != null) own.mapping[input] else shared.mapping[input]
        fun label(word: String?) = word?.let { B.padByWord(it)?.label } ?: "없음"
        if (mine != null) return if (mine == "Off") "끔" else B.padByKey(mine)?.label ?: mine
        val under = B.bound(input, shared, emptyMap())
        return if (own != null) "공통 (${label(under)})" else "기본 (${label(under)})"
    }

    private fun setMap(input: String, word: String?) {
        // word: 기기 키 글자, "Off" = 끔, null = 지움(공통/기본 따름)
        val key = when (word) { null -> null; "Off" -> "Off"; else -> B.padByWord(word)?.key?.takeIf { it.isNotEmpty() } ?: return }
        if (game != null) {
            val f = B.gameFile(this, game!!); val s = B.load(f)
            if (key == null) s.mapping.remove(input) else s.mapping[input] = key
            B.save(f, s, false)
        } else {
            val s = shared()
            if (key == null) s.mapping.remove(input) else s.mapping[input] = key
            B.save(B.sharedFile(this), s, true)
        }
        refreshAll()
    }

    private fun shortcuts() {
        page("단축키", "모든 게임 (일반·리컴파일 같이 적용)")
        row("배속 속도", "배속 단축키를 쓸 때 게임 속도", { B.fastLabel(B.fastSpeed(shared())) }) {
            val s = shared()
            val i = B.FAST_SPEEDS.indexOf(B.fastSpeed(s))
            s.fastForward = B.FAST_SPEEDS[(i + 1) % B.FAST_SPEEDS.size]
            B.save(B.sharedFile(this), s, true)
        }
        note("단축키를 누르고 조합을 누르세요. 앞의 버튼을 누른 채 마지막 버튼을 누르면 돼요. FN은 기기의 뒤로/홈 버튼이에요.")
        for (sc in B.SHORTCUTS) {
            row(sc.label + if (sc.normalOnly) " · 일반 실행만" else "", null, { comboText(sc) }) {
                capture(sc.label, single = false) { words -> setShortcut(sc, words) }
            }
        }
        section("되돌리기")
        row("단축키 모두 기본값으로", null) {
            confirm("단축키를 모두 기본값으로 되돌릴까요?") { val s = shared(); s.shortcuts.clear(); B.save(B.sharedFile(this), s, true); refreshAll() }
        }
    }

    private fun comboText(sc: Buttons.Shortcut): String {
        val list = B.combos(shared(), sc)
        if (list.isEmpty()) return "없음"
        return list.joinToString(" / ") { c -> c.joinToString("+") { B.padByWord(it)?.label?.substringBefore('(') ?: it } }
    }

    private fun setShortcut(sc: Buttons.Shortcut, words: List<String>?) {
        val s = shared()
        when {
            words == null -> s.shortcuts.remove(sc.name)                       // 기본값
            words.isEmpty() -> if (sc.name == "Menu") s.shortcuts.remove(sc.name) else s.shortcuts[sc.name] = emptyList() // 끔
            else -> {
                val combo = words.joinToString("+")
                // 같은 조합을 쓰던 다른 단축키에서는 빼기(엔진 set_shortcut과 같음)
                for (other in B.SHORTCUTS) if (other != sc) {
                    val theirs = B.combos(s, other).map { it.joinToString("+") }
                    if (combo in theirs) s.shortcuts[other.name] = theirs - combo
                }
                s.shortcuts[sc.name] = listOf(combo)
            }
        }
        B.save(B.sharedFile(this), s, true)
        refreshAll()
    }

    private fun confirm(message: String, yes: () -> Unit) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setMessage(message).setPositiveButton("확인") { _, _ -> yes() }.setNegativeButton("취소", null).show()
    }

    /**
     * 기기 버튼을 눌러 정하기. single이면 처음 누른 키(스틱 방향 포함), 아니면 누른 순서대로 모았다가 모두 떼면 조합.
     * done(null) = 기본값으로, done(["Off"] 또는 빈 목록) = 끔.
     */
    private fun capture(title: String, single: Boolean, done: (List<String>?) -> Unit) {
        val order = ArrayList<String>()
        val holding = HashSet<String>()
        val text = TextView(this).apply {
            setTextColor(Ui.TEXT); textSize = 18f
            val p = Ui.dp(this@ButtonMapActivity, 20); setPadding(p, p, p, p)
            text = "기기 버튼이나 스틱을 누르세요…"
            isFocusable = true; isFocusableInTouchMode = true
        }
        var dialog: AlertDialog? = null
        fun finish(words: List<String>?) { dialog?.dismiss(); done(words) }
        fun press(word: String) {
            if (single) { finish(listOf(word)); return }
            if (word !in order) order.add(word)
            holding.add(word)
            text.text = order.joinToString(" + ") { B.padByWord(it)?.label ?: it }
        }
        fun release(word: String) {
            holding.remove(word)
            if (!single && holding.isEmpty() && order.isNotEmpty()) finish(ArrayList(order))
        }
        val stickHeld = HashSet<String>()
        text.setOnGenericMotionListener { _, e ->
            if (e.source and InputDevice.SOURCE_JOYSTICK == 0) return@setOnGenericMotionListener false
            val dirs = mapOf(
                "LeftStickLeft" to (e.getAxisValue(MotionEvent.AXIS_X) < -0.6f), "LeftStickRight" to (e.getAxisValue(MotionEvent.AXIS_X) > 0.6f),
                "LeftStickUp" to (e.getAxisValue(MotionEvent.AXIS_Y) < -0.6f), "LeftStickDown" to (e.getAxisValue(MotionEvent.AXIS_Y) > 0.6f),
                "RightStickLeft" to (e.getAxisValue(MotionEvent.AXIS_Z) < -0.6f), "RightStickRight" to (e.getAxisValue(MotionEvent.AXIS_Z) > 0.6f),
                "RightStickUp" to (e.getAxisValue(MotionEvent.AXIS_RZ) < -0.6f), "RightStickDown" to (e.getAxisValue(MotionEvent.AXIS_RZ) > 0.6f),
                "Left" to (e.getAxisValue(MotionEvent.AXIS_HAT_X) < -0.5f), "Right" to (e.getAxisValue(MotionEvent.AXIS_HAT_X) > 0.5f),
                "Up" to (e.getAxisValue(MotionEvent.AXIS_HAT_Y) < -0.5f), "Down" to (e.getAxisValue(MotionEvent.AXIS_HAT_Y) > 0.5f),
            )
            for ((w, on) in dirs) {
                if (on && w !in stickHeld) { stickHeld.add(w); press(w) }
                if (!on && w in stickHeld) { stickHeld.remove(w); release(w) }
            }
            true
        }
        dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setView(text)
            .setNegativeButton("취소", null)
            .setNeutralButton("기본값") { _, _ -> done(null) }
            .setPositiveButton("끄기") { _, _ -> done(if (single) listOf("Off") else emptyList()) }
            .setOnKeyListener { _, code, e ->
                val word = B.word(code) ?: return@setOnKeyListener false
                if (e.repeatCount > 0) return@setOnKeyListener true
                if (e.action == KeyEvent.ACTION_DOWN) press(word) else if (e.action == KeyEvent.ACTION_UP) release(word)
                true
            }
            .create()
        dialog.show()
        text.requestFocus()
    }
}
