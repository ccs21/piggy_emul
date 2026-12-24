package com.piggyemul.n3ds

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.View

/**
 * 화면 배치 미리보기 그림. 기기 테두리 안에 3DS 위 화면(분홍)과 아래 화면(회색)을 그린다.
 * 그림만 그리고 누를 수 없다. 단색 사각형과 글자만 쓴다(Ui 원칙).
 */
class LayoutPreview(context: Context) : View(context) {
    enum class Kind { DUAL, LANDSCAPE, PORTRAIT }

    var kind = Kind.LANDSCAPE
        set(v) { field = v; requestLayout(); invalidate() }
    /** 가로: Options.LAYOUT 값("0" 위아래, "2" 큰+작은, "3" 좌우, "1" 한 화면씩). 세로: Options.PORTRAIT_LAYOUT 값("0" 꽉 차게, "2" 원래 크기). */
    var layout = "0"
        set(v) { field = v; invalidate() }

    private val density = context.resources.displayMetrics.density
    private val scaled = context.resources.displayMetrics.scaledDensity
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }

    companion object {
        private const val TOP = 0xFFFF8FB3.toInt()      // 3DS 위 화면
        private const val BOTTOM = 0xFF8A93A3.toInt()   // 3DS 아래 화면
        private const val BODY = 0xFF2A2F3A.toInt()     // 기기 몸체
        private const val GLASS = 0xFF0B0C0F.toInt()    // 기기 화면 바탕

        /** 게임 중 아래 화면을 따로 띄울 두 번째 화면이 있는지. 게임(AzActivity.secondDisplay)과 같은 기준. */
        fun dualScreen(context: Context): Boolean {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            return dm.displays.any { it.displayId != Display.DEFAULT_DISPLAY }
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = when (kind) {
            Kind.DUAL -> (172 * density).toInt()
            Kind.LANDSCAPE -> (150 * density).toInt()
            Kind.PORTRAIT -> (230 * density).toInt()
        }
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 8 * density
        when (kind) {
            Kind.DUAL -> {
                // 위아래 두 화면이 달린 기기: 위 = 메인(3DS 위 화면), 아래 = 서브(3DS 아래 화면, 터치)
                val dw = minOf(w - 2 * pad, (h - 2 * pad) * 0.9f)
                val left = (w - dw) / 2
                val half = (h - 2 * pad - 10 * density) / 2
                val top = RectF(left, pad, left + dw, pad + half)
                val bottom = RectF(left + dw * 0.08f, pad + half + 10 * density, left + dw * 0.92f, h - pad)
                body(top); body(bottom)
                screen(inset(top, 0.08f), TOP, L.t("상단 화면: 메인"), L.t("3DS 위 화면"))
                screen(inset(bottom, 0.08f), BOTTOM, L.t("하단 화면: 서브"), L.t("3DS 아래 화면 · 터치"))
            }
            Kind.LANDSCAPE -> {
                val dw = minOf(w - 2 * pad, (h - 2 * pad) * 16f / 9f)
                val dh = dw * 9f / 16f
                val device = RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2)
                body(device)
                val g = inset(device, 0.04f)
                glass(g)
                val t = 400f / 240f
                val b = 320f / 240f
                when (layout) {
                    "1" -> screen(fit(g, t, 0.5f, 0.5f, 1f), TOP, L.t("위 화면만 크게"), null)
                    "3" -> {
                        val half = RectF(g.left, g.top, g.centerX(), g.bottom)
                        val rest = RectF(g.centerX(), g.top, g.right, g.bottom)
                        screen(fit(half, t, 1f, 0.5f, 0.96f), TOP, L.t("위"), null)
                        screen(fit(rest, b, 0f, 0.5f, 0.96f), BOTTOM, L.t("아래"), null)
                    }
                    "2" -> {
                        val big = RectF(g.left, g.top, g.left + g.width() * 0.78f, g.bottom)
                        val small = RectF(big.right, g.top, g.right, g.bottom)
                        screen(fit(big, t, 0.5f, 0.5f, 0.98f), TOP, L.t("위"), null)
                        screen(fit(small, b, 0.5f, 1f, 0.94f), BOTTOM, L.t("아래"), null)
                    }
                    else -> {
                        val upper = RectF(g.left, g.top, g.right, g.centerY())
                        val lower = RectF(g.left, g.centerY(), g.right, g.bottom)
                        screen(fit(upper, t, 0.5f, 1f, 0.96f), TOP, L.t("위"), null)
                        screen(fit(lower, b, 0.5f, 0f, 0.96f), BOTTOM, L.t("아래"), null)
                    }
                }
            }
            Kind.PORTRAIT -> {
                val dh = h - 2 * pad
                val dw = dh * 9f / 16f
                val device = RectF((w - dw) / 2, pad, (w + dw) / 2, pad + dh)
                body(device)
                val g = inset(device, 0.05f)
                glass(g)
                if (layout == "2") {
                    // 원래 크기: 3DS처럼 위 화면이 아래 화면보다 넓다
                    val tw = g.width() * 0.96f
                    val top = RectF(g.centerX() - tw / 2, g.top + g.height() * 0.08f, g.centerX() + tw / 2, g.top + g.height() * 0.08f + tw * 240f / 400f)
                    val bw = tw * 320f / 400f
                    val bottom = RectF(g.centerX() - bw / 2, top.bottom + 4 * density, g.centerX() + bw / 2, top.bottom + 4 * density + bw * 240f / 320f)
                    screen(top, TOP, L.t("위"), null); screen(bottom, BOTTOM, L.t("아래"), null)
                } else {
                    // 꽉 차게: 두 화면 모두 폭에 맞춘다
                    val tw = g.width()
                    val top = RectF(g.left, g.top, g.right, g.top + tw * 240f / 400f)
                    val bottom = RectF(g.left, top.bottom, g.right, minOf(g.bottom, top.bottom + tw * 240f / 320f))
                    screen(top, TOP, L.t("위"), null); screen(bottom, BOTTOM, L.t("아래"), null)
                }
            }
        }
    }

    private fun inset(r: RectF, f: Float): RectF {
        val d = minOf(r.width(), r.height()) * f
        return RectF(r.left + d, r.top + d, r.right - d, r.bottom - d)
    }

    /** r 안에 비율 aspect(가로/세로) 사각형을 scale 크기로, (ax, ay) 쪽으로 붙여 넣는다. */
    private fun fit(r: RectF, aspect: Float, ax: Float, ay: Float, scale: Float): RectF {
        var ww = r.width() * scale
        var hh = ww / aspect
        if (hh > r.height() * scale) { hh = r.height() * scale; ww = hh * aspect }
        val x = r.left + (r.width() - ww) * ax
        val y = r.top + (r.height() - hh) * ay
        return RectF(x, y, x + ww, y + hh)
    }

    private fun body(r: RectF) {
        fill.color = BODY
        canvas?.drawRoundRect(r, 10 * density, 10 * density, fill)
    }

    private fun glass(r: RectF) {
        fill.color = GLASS
        canvas?.drawRoundRect(r, 4 * density, 4 * density, fill)
    }

    private fun screen(r: RectF, color: Int, title: String, sub: String?) {
        val c = canvas ?: return
        fill.color = color
        c.drawRoundRect(r, 3 * density, 3 * density, fill)
        label.color = 0xFF111317.toInt()
        label.textSize = minOf(15 * scaled, r.height() * 0.28f)
        // 상자 너비에 맞게 줄이기(제목·부제 둘 다)
        val maxW = r.width() * 0.92f
        label.measureText(title).let { if (it > maxW) label.textSize *= maxW / it }
        if (sub != null) {
            label.isFakeBoldText = false
            val sw = label.measureText(sub) * 0.8f
            label.isFakeBoldText = true
            if (sw > maxW) label.textSize *= maxW / sw
        }
        val cy = if (sub == null) r.centerY() + label.textSize * 0.35f else r.centerY() - label.textSize * 0.15f
        c.drawText(title, r.centerX(), cy, label)
        if (sub != null) {
            val size = label.textSize
            label.textSize = size * 0.8f
            label.isFakeBoldText = false
            c.drawText(sub, r.centerX(), cy + size * 1.1f, label)
            label.isFakeBoldText = true
        }
    }

    private var canvas: Canvas? = null

    override fun draw(c: Canvas) {
        canvas = c
        super.draw(c)
        canvas = null
    }
}
