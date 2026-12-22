package com.piggyemul.n3ds

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.TextView

/**
 * 화면 공통 디자인 값. 단색·둥근 사각형·글자만 써서 리컴파일 엔진 게임 중 메뉴(캔버스)로도 똑같이 그릴 수 있게 한다.
 * 그림자·흐림·이미지 장식 없음. 값을 바꿀 땐 엔진 메뉴 쪽도 같은 값으로.
 */
object Ui {
    const val BG = 0xFF111317.toInt()          // 바탕
    const val CARD = 0xFF1C1F26.toInt()        // 줄(카드)
    const val CARD_FOCUS = 0xFF2A2F3A.toInt()  // 고른 줄
    const val ACCENT = 0xFFFF8FB3.toInt()      // 강조(값, 포커스 테두리)
    const val TEXT = 0xFFF2F3F5.toInt()        // 글자
    const val MUTED = 0xFF9AA0AA.toInt()       // 설명 글자
    const val OK = 0xFF7EE0B5.toInt()
    // 글자 크기(sp)·간격(dp)
    const val SIZE_TITLE = 22f
    const val SIZE_LABEL = 17f
    const val SIZE_VALUE = 15f
    const val SIZE_HELP = 13f
    const val SIZE_SECTION = 13f
    const val PAD = 16
    const val RADIUS = 12
    const val FOCUS_STROKE = 2

    fun dp(context: Context, v: Int) = (v * context.resources.displayMetrics.density).toInt()

    fun text(context: Context, s: CharSequence, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(context, 4), 0, dp(context, 4))
    }

    fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (stroke > 0) setStroke(stroke, strokeColor)
    }

    /** 포커스·눌림 때 밝아지고 분홍 테두리가 생기는 카드 배경. */
    fun cardBackground(context: Context): StateListDrawable {
        val r = dp(context, RADIUS).toFloat()
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rounded(CARD_FOCUS, r, dp(context, FOCUS_STROKE), ACCENT))
            addState(intArrayOf(android.R.attr.state_pressed), rounded(CARD_FOCUS, r))
            addState(intArrayOf(), rounded(CARD, r))
        }
    }

    fun button(context: Context, label: String, onClick: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        setTextColor(TEXT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        background = cardBackground(context)
        setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8))
        minHeight = 0
        minimumHeight = 0
        gravity = Gravity.CENTER
        isFocusable = true
        setOnClickListener { onClick() }
    }

    fun chip(context: Context, label: String, color: Int) = TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(color)
        background = rounded(0x22FFFFFF, dp(context, 8).toFloat())
        setPadding(dp(context, 8), dp(context, 2), dp(context, 8), dp(context, 2))
    }

    fun View.focusable(): View = apply { isFocusable = true; isClickable = true }
}
