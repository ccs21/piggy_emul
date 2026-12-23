package com.piggyemul.n3ds.input

/**
 * 단축키 판정. 리컴파일 엔진 input.rs Hotkeys를 그대로 옮긴 것(같은 설정이 같은 동작을 하게):
 * 조합 = 앞의 키들을 누른 채 마지막 키를 누름(150ms 안에 같이 누르면 순서 무관),
 * 키 하나짜리는 더 긴 조합의 앞 키이거나 FN이면 "짧게 눌렀다 뗐을 때"(300ms)만,
 * 게임 버튼으로 쓰는 키 하나짜리는 메뉴 말고는 안 걸림. FN이나(게임에 안 쓰는) L3를 누르는 동안은 게임에 키를 안 보냄.
 */
class Hotkeys {
    private var last = HashSet<String>()
    /** 누르고 있는 키, 누른 때, 아직 혼자인지. */
    private class Down(val key: String, val since: Long, var alone: Boolean)
    private val down = ArrayList<Down>()
    private val kept = HashSet<String>()
    var holding = false; private set

    /** combos: (단축키 이름, 조합). taken: 게임 버튼으로 쓰는 키인지. */
    fun update(keys: Set<String>, now: Long, combos: List<Pair<String, List<String>>>, taken: (String) -> Boolean, tilting: Boolean = false): List<String> {
        fun modifier(k: String) = (k == "FN" || k == "L3") && !taken(k)
        fun onTap(k: String) = k == "FN" || combos.any { (_, c) -> c.dropLast(1).contains(k) }
        val pressed = keys.filter { it !in last }
        val tapped = ArrayList<Pair<String, Long>>()
        down.removeAll { d ->
            val held = d.key in keys
            if (!held && d.alone) tapped.add(d.key to (now - d.since))
            !held
        }
        val modified = down.any { modifier(it.key) }
        if (pressed.isNotEmpty() || tilting) down.forEach { it.alone = false }
        for (k in pressed) down.add(Down(k, now, pressed.size == 1 && !modified && !tilting))
        kept.retainAll(keys)
        val fired = ArrayList<String>()
        fun fire(s: String) { if (s !in fired) fired.add(s) }
        for ((k, heldFor) in tapped) {
            if (k == "FN") fire("Menu")
            for ((s, c) in combos) if (c == listOf(k) && k != "FN" && onTap(k) && heldFor <= TAP && (s == "Menu" || !taken(k))) fire(s)
        }
        for ((s, c) in combos) {
            val goes = when {
                c.size == 1 -> { val k = c[0]; k != "FN" && k in pressed && !onTap(k) && !modified && (s == "Menu" || !taken(k)) }
                c.size > 1 -> {
                    val since = c.map { k -> down.firstOrNull { it.key == k }?.since }
                    val together = since.all { it != null } && (since.maxOf { it!! } - since.minOf { it!! }) <= TOGETHER
                    c.all { it in keys } && !c.all { it in last } && (c.last() in pressed || together)
                }
                else -> false
            }
            if (goes) { fire(s); kept.addAll(c) }
        }
        holding = keys.any { modifier(it) }
        if (pressed.isNotEmpty() || last.size != keys.size) last = HashSet(keys)
        return fired
    }

    /** 게임에 보낼 키: FN·L3를 누르는 동안은 없음, 걸린 조합의 키는 뗄 때까지 뺌. */
    fun forGame(keys: Set<String>): Set<String> = when {
        holding -> emptySet()
        kept.isEmpty() -> keys
        else -> keys - kept
    }

    fun reset() { down.clear(); kept.clear(); last.clear(); holding = false }

    companion object {
        const val TAP = 300L
        const val TOGETHER = 150L
    }
}
