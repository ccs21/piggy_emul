package com.piggyemul.n3ds.pad

import com.piggyemul.n3ds.L as Tr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 가상 패드: 일반 실행과 리컴파일 실행이 같은 배치를 쓴다.
 * 배치 파일은 리컴파일 엔진의 files/config/touch.toml(엔진 frontend/src/touch.rs 형식) 그대로:
 * 세로(upright)·가로(sideways) 목록, 각 컨트롤의 이름, 화면 전체 기준 0..1 가운데 위치, 크기 배수.
 * 크기 단위 = 화면 짧은 변 × 0.075 (엔진과 같음).
 */
/** 배치 파일 하나: 세로·가로 배치, 켜기, 진하기(%). null = 이 파일엔 없음(게임별이면 공통을, 공통이면 기본을 따름). */
class PadFile(
    var upright: MutableList<Placed>? = null,
    var sideways: MutableList<Placed>? = null,
    var on: Boolean? = null,
    var alpha: Float? = null,
)

class Placed(var control: String, var x: Float, var y: Float, var size: Float) {
    fun copy() = Placed(control, x, y, size)
}

object Pad {
    /** 엔진 touch.rs의 SIZES. */
    const val MIN_SIZE = 0.5f
    const val MAX_SIZE = 2.5f

    // 일반 실행(AzActivity) 버튼 번호
    const val A = 700; const val B = 701; const val X = 702; const val Y = 703
    const val START = 704; const val SELECT = 705
    const val ZL = 707; const val ZR = 708
    const val UP = 709; const val DOWN = 710; const val LEFT = 711; const val RIGHT = 712
    const val L = 773; const val R = 774
    const val MENU = -1

    enum class Kind { ROUND, FLAT, DPAD, STICK, CSTICK }

    /** 컨트롤의 한 부분: 종류, 버튼, 글자, 가운데에서 떨어진 정도·반지름(단위). */
    class Part(val kind: Kind, val key: Int, val name: String, val dx: Float, val dy: Float, val radius: Float)

    private fun round(key: Int, name: String, dx: Float = 0f, dy: Float = 0f, r: Float = 0.78f) = Part(Kind.ROUND, key, name, dx, dy, r)
    private fun flat(key: Int, name: String) = Part(Kind.FLAT, key, name, 0f, 0f, 0f)

    /** 엔진의 CONTROLS와 같은 이름·모양. 기울이기(Tilt)·불기(Blow)는 리컴파일 실행에만 있어 여기선 빠진다. */
    val CONTROLS: List<Pair<String, List<Part>>> = listOf(
        "Circle pad" to listOf(Part(Kind.STICK, 0, "", 0f, 0f, 1.7f)),
        "D-pad" to listOf(Part(Kind.DPAD, 0, "", 0f, 0f, 1.45f)),
        "C-stick" to listOf(Part(Kind.CSTICK, 0, "C", 0f, 0f, 1.1f)),
        "ABXY" to listOf(round(A, "A", 1.2f, 0f), round(B, "B", 0f, 1.2f), round(X, "X", 0f, -1.2f), round(Y, "Y", -1.2f, 0f)),
        "A" to listOf(round(A, "A")),
        "B" to listOf(round(B, "B")),
        "X" to listOf(round(X, "X")),
        "Y" to listOf(round(Y, "Y")),
        "L" to listOf(round(L, "L", r = 0.75f)),
        "R" to listOf(round(R, "R", r = 0.75f)),
        "ZL" to listOf(round(ZL, "ZL", r = 0.75f)),
        "ZR" to listOf(round(ZR, "ZR", r = 0.75f)),
        "Start" to listOf(flat(START, "Start")),
        "Select" to listOf(flat(SELECT, "Select")),
        "Menu" to listOf(flat(MENU, "Menu")),
    )

    /** 편집기에 보이는 한글 이름. */
    val LABELS = mapOf(
        "Circle pad" to Tr.t("슬라이드 패드"), "D-pad" to Tr.t("십자 버튼"), "C-stick" to Tr.t("C 스틱"), "ABXY" to Tr.t("ABXY 버튼"),
        "Start" to "START", "Select" to "SELECT", "Menu" to Tr.t("메뉴"),
    )

    fun parts(name: String): List<Part> = CONTROLS.firstOrNull { it.first == name }?.second ?: emptyList()

    fun unit(w: Float, h: Float) = min(w, h) * 0.075f

    // ── 배치 파일 ──

    /** 모든 게임 공통 배치. */
    fun file(context: Context) = File(context.filesDir, "config/touch.toml")

    /**
     * 게임별 배치(없으면 공통을 따름). 리컴파일 엔진도 PIGGY_TOUCH_GAME으로 같은 파일을 읽고,
     * 게임 중 편집하면 여기에 저장한다 → 어느 모드에서 옮겨도 다른 모드에 그대로 나온다.
     */
    fun gameFile(context: Context, game: String) = File(context.filesDir, "config/touch/" + game.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".toml")

    fun fileFor(context: Context, game: String?) = if (game == null) file(context) else gameFile(context, game)

    /** 파일의 세로·가로 목록. 없으면 null(기본 배치). 모르는 줄은 무시. */
    fun load(f: File): PadFile {
        val file = PadFile()
        val text = try { f.readText() } catch (_: Exception) { return file }
        var upright: MutableList<Placed>? = null
        var sideways: MutableList<Placed>? = null
        var current: MutableList<Placed>? = null
        var table = ""
        for (raw in text.lines()) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            if (line.startsWith("[[") && line.endsWith("]]")) {
                table = line.removeSurrounding("[[", "]]").trim()
                val item = Placed("", 0.5f, 0.5f, 1f)
                current = when (table) {
                    "upright" -> (upright ?: mutableListOf<Placed>().also { upright = it })
                    "sideways" -> (sideways ?: mutableListOf<Placed>().also { sideways = it })
                    else -> null
                }
                current?.add(item)
                continue
            }
            if (line.startsWith("[")) { table = line; current = null; continue }
            val key = line.substringBefore('=').trim()
            val value = line.substringAfter('=', "").trim()
            if (current == null) {
                if (table.isEmpty()) when {
                    // 맨 위의 "upright = []": 모두 지운 배치
                    key == "upright" && value == "[]" -> upright = mutableListOf()
                    key == "sideways" && value == "[]" -> sideways = mutableListOf()
                    key == "piggy_on" -> file.on = value == "true"
                    key == "piggy_alpha" -> file.alpha = value.toFloatOrNull()
                }
                continue
            }
            val item = current.last()
            when (key) {
                "control" -> item.control = value.removeSurrounding("\"")
                "x" -> item.x = value.toFloatOrNull() ?: item.x
                "y" -> item.y = value.toFloatOrNull() ?: item.y
                "size" -> item.size = value.toFloatOrNull() ?: item.size
            }
        }
        file.upright = upright; file.sideways = sideways
        return file
    }

    /** 엔진이 읽는 형식으로 저장(쓰다 끊겨도 옛 파일이 남게 새 파일 → 바꾸기). */
    fun save(f: File, file: PadFile) {
        val upright = file.upright; val sideways = file.sideways
        val out = StringBuilder()
        file.on?.let { out.append("piggy_on = ").append(it).append('\n') }
        file.alpha?.let { out.append("piggy_alpha = ").append(num(it)).append('\n') }
        if (upright != null && upright.isEmpty()) out.append("upright = []\n")
        if (sideways != null && sideways.isEmpty()) out.append("sideways = []\n")
        for ((name, list) in listOf("upright" to upright, "sideways" to sideways)) {
            for (p in list ?: continue) {
                out.append("\n[[").append(name).append("]]\n")
                out.append("control = \"").append(p.control.replace("\"", "")).append("\"\n")
                out.append("x = ").append(num(p.x)).append('\n')
                out.append("y = ").append(num(p.y)).append('\n')
                out.append("size = ").append(num(p.size)).append('\n')
            }
        }
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".new")
        tmp.writeText(out.toString())
        if (!tmp.renameTo(f)) { f.writeText(out.toString()); tmp.delete() }
    }

    /** 공통 배치(없으면 기본). */
    fun common(context: Context, w: Float, h: Float, screens: List<RectF>): MutableList<Placed> {
        val f = load(file(context))
        return (if (h > w) f.upright else f.sideways) ?: usual(w, h, screens)
    }

    /** 켜기: 게임별 → 공통 → 기본(켬). */
    fun on(context: Context, game: String?): Boolean =
        game?.let { load(gameFile(context, it)).on } ?: load(file(context)).on ?: true

    /** 진하기(%): 게임별 → 공통 → 100. */
    fun alpha(context: Context, game: String?): Float =
        game?.let { load(gameFile(context, it)).alpha } ?: load(file(context)).alpha ?: 100f

    /** 이 파일(게임별이면 그 게임)의 값만 바꿔 저장. */
    fun change(context: Context, game: String?, how: (PadFile) -> Unit) {
        val f = fileFor(context, game)
        val file = load(f)
        how(file)
        save(f, file)
    }

    /** TOML 소수(지수 표기 없이). */
    private fun num(v: Float) = String.format(java.util.Locale.US, "%.5f", v)

    /** 이 크기 화면에 쓸 배치: 게임별 → 공통 → 기본 순(엔진과 같음). */
    fun layout(context: Context, game: String?, w: Float, h: Float, screens: List<RectF>): MutableList<Placed> {
        if (game != null) {
            val f = load(gameFile(context, game))
            (if (h > w) f.upright else f.sideways)?.let { return it }
        }
        return common(context, w, h, screens)
    }

    /** 일반 실행에서 3DS 화면이 놓이는 곳(대략): 편집기 바탕 그림과 기본 배치용. */
    fun screens(w: Float, h: Float, dual: Boolean): List<RectF> {
        fun fit(aw: Float, ah: Float, left: Float, top: Float, bw: Float, bh: Float): RectF {
            val s = min(bw / aw, bh / ah)
            val x = left + (bw - aw * s) / 2f; val y = top + (bh - ah * s) / 2f
            return RectF(x, y, x + aw * s, y + ah * s)
        }
        if (dual) return listOf(fit(400f, 240f, 0f, 0f, w, h))
        if (h > w) {
            val s = w / 400f
            val top = RectF(0f, 0f, w, 240f * s)
            val bw = 320f * s
            return listOf(top, RectF((w - bw) / 2f, top.bottom, (w + bw) / 2f, top.bottom + 240f * s))
        }
        val both = fit(400f, 480f, 0f, 0f, w, h)
        val s = both.width() / 400f
        val mid = both.top + 240f * s
        return listOf(RectF(both.left, both.top, both.right, mid), RectF(both.centerX() - 160f * s, mid, both.centerX() + 160f * s, both.bottom))
    }

    /** 엔진 touch.rs의 usual()과 같은 기본 배치. */
    fun usual(w: Float, h: Float, screens: List<RectF>): MutableList<Placed> {
        val u = unit(w, h)
        val places: List<Placed> = if (h > w) {
            val band = screens.maxOfOrNull { it.bottom } ?: 0f
            fun row(f: Float) = band + (h - band) * f
            val top = band + 1.1f * u
            listOf(
                Placed("ZL", 1.3f * u, top, 1f), Placed("L", 3.2f * u, top, 1f),
                Placed("R", w - 3.2f * u, top, 1f), Placed("ZR", w - 1.3f * u, top, 1f),
                Placed("Menu", w / 2f, top, 1f),
                Placed("Circle pad", 2.6f * u, row(0.42f), 1f), Placed("D-pad", 2.6f * u, row(0.78f), 1f),
                Placed("C-stick", w - 2.7f * u, row(0.88f), 1f),
                Placed("Select", w / 2f - 1.3f * u, h - 0.9f * u, 1f), Placed("Start", w / 2f + 1.3f * u, h - 0.9f * u, 1f),
                Placed("ABXY", w - 2.7f * u, row(0.58f), 1f),
            )
        } else {
            val l0 = screens.minOfOrNull { it.left } ?: w
            val r0 = screens.maxOfOrNull { it.right } ?: 0f
            val left = if (l0 >= 5f * u) l0 / 2f else 2.5f * u
            val right = if (w - r0 >= 5f * u) (r0 + w) / 2f else w - 2.5f * u
            listOf(
                Placed("ZL", 1.3f * u, 1f * u, 1f), Placed("L", 3.3f * u, 1f * u, 1f),
                Placed("R", w - 3.3f * u, 1f * u, 1f), Placed("ZR", w - 1.3f * u, 1f * u, 1f),
                Placed("Menu", left, h - 0.75f * u, 1f),
                Placed("Circle pad", left, 0.40f * h, 0.94f), Placed("D-pad", left, 0.74f * h, 0.965f),
                Placed("C-stick", right, 0.78f * h, 0.865f),
                Placed("Select", right - 1.2f * u, h - 0.75f * u, 1f), Placed("Start", right + 1.2f * u, h - 0.75f * u, 1f),
                Placed("ABXY", right, 0.48f * h, 1f),
            )
        }
        return places.map { Placed(it.control, it.x / w, it.y / h, it.size) }.toMutableList()
    }
}

/** 화면에 놓인 부분 하나. */
class Drawn(val part: Pad.Part, val of: Int, val x: Float, val y: Float, val radius: Float, val tall: Float)

/** 배치를 화면 좌표로 펼치고 그린다. 게임 화면(PadView)과 편집기가 같이 쓴다. */
class PadDrawer {
    var drawn: List<Drawn> = emptyList(); private set
    var w = 1f; private set
    var h = 1f; private set
    var unit = 1f; private set
    /** 진하기 배수(설정 "가상 패드 진하기"). */
    var alpha = 1f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
    }

    fun place(list: List<Placed>, w: Float, h: Float) {
        this.w = w; this.h = h; unit = Pad.unit(w, h)
        val out = ArrayList<Drawn>()
        list.forEachIndexed { of, p ->
            val scale = p.size.coerceIn(Pad.MIN_SIZE, Pad.MAX_SIZE) * unit
            for (part in Pad.parts(p.control)) {
                val (r, t) = if (part.kind == Pad.Kind.FLAT) 0.8f * scale to 0.42f * scale else part.radius * scale to part.radius * scale
                out.add(Drawn(part, of, p.x * w + part.dx * scale, p.y * h + part.dy * scale, r, t))
            }
        }
        drawn = out
    }

    /** 점에서 가장 가까운 부분(엔진 nearest와 같은 닿는 거리). */
    fun nearest(x: Float, y: Float, which: (Drawn) -> Boolean = { true }): Int? {
        var best: Int? = null; var bestD = 1f
        drawn.forEachIndexed { i, d ->
            if (!which(d)) return@forEachIndexed
            val reach = d.radius * if (d.part.kind == Pad.Kind.STICK || d.part.kind == Pad.Kind.CSTICK) 1.6f else 1.3f
            val dist = hypot(x - d.x, y - d.y) / reach
            if (dist < bestD) { bestD = dist; best = i }
        }
        return best
    }

    fun bounds(of: Int): RectF {
        val r = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (d in drawn) if (d.of == of) r.union(d.x - d.radius, d.y - d.tall, d.x + d.radius, d.y + d.tall)
        return r
    }

    private fun shade(on: Boolean) = argb(if (on) 130 else 50)
    private fun argb(a: Int) = (min(255, (a * alpha).toInt()) shl 24) or 0xFFFFFF

    /**
     * 그리기. lit = 눌린 부분, keys = 눌린 버튼(십자 방향), sticks = 부분별 스틱 기울기(-1..1).
     */
    fun draw(canvas: Canvas, lit: (Drawn) -> Boolean, keys: Set<Int>, stick: (Drawn) -> Pair<Float, Float>?) {
        for (d in drawn) {
            val on = lit(d)
            val r = d.radius
            when (d.part.kind) {
                Pad.Kind.ROUND -> {
                    fill.color = shade(on); canvas.drawCircle(d.x, d.y, r, fill)
                    label(canvas, d.part.name, d.x, d.y, r * 0.75f)
                }
                Pad.Kind.FLAT -> {
                    fill.color = shade(on)
                    canvas.drawRoundRect(d.x - r, d.y - d.tall, d.x + r, d.y + d.tall, d.tall * 0.5f, d.tall * 0.5f, fill)
                    label(canvas, d.part.name, d.x, d.y, d.tall * 0.9f)
                }
                Pad.Kind.DPAD -> {
                    val arm = r * 0.36f
                    for ((key, area) in listOf(
                        Pad.LEFT to RectF(d.x - r, d.y - arm, d.x - arm, d.y + arm),
                        Pad.RIGHT to RectF(d.x + arm, d.y - arm, d.x + r, d.y + arm),
                        Pad.UP to RectF(d.x - arm, d.y - r, d.x + arm, d.y - arm),
                        Pad.DOWN to RectF(d.x - arm, d.y + arm, d.x + arm, d.y + r),
                    )) { fill.color = shade(on || key in keys); canvas.drawRect(area, fill) }
                    fill.color = shade(on); canvas.drawRect(d.x - arm, d.y - arm, d.x + arm, d.y + arm, fill)
                }
                Pad.Kind.STICK, Pad.Kind.CSTICK -> {
                    fill.color = argb(35); canvas.drawCircle(d.x, d.y, r, fill)
                    val (sx, sy) = stick(d) ?: (0f to 0f)
                    val kx = d.x + sx * r * 0.55f; val ky = d.y + sy * r * 0.55f
                    fill.color = shade(on); canvas.drawCircle(kx, ky, r * 0.5f, fill)
                    if (d.part.name.isNotEmpty()) label(canvas, d.part.name, kx, ky, r * 0.4f)
                }
            }
        }
    }

    private fun label(canvas: Canvas, name: String, x: Float, y: Float, size: Float) {
        text.textSize = max(10f, min(size, unit * 0.6f))
        if (name.length > 2) text.textSize = max(10f, min(text.textSize, unit * 0.42f))
        text.color = argb(220)
        canvas.drawText(name, x, y - (text.ascent() + text.descent()) / 2f, text)
    }
}
