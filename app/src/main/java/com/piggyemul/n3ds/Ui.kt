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

/** 화면 공통: 어두운 보라 바탕, 분홍 강조, 둥근 카드. 패드 포커스가 잘 보이게. */
object Ui {
    const val BG = 0xFF15121C.toInt()
    const val CARD = 0xFF231E2E.toInt()
    const val CARD_FOCUS = 0xFF3A2F4F.toInt()
    const val ACCENT = 0xFFFF8FB3.toInt()
    const val TEXT = 0xFFF4EEF8.toInt()
    const val MUTED = 0xFFA79DB5.toInt()
    const val OK = 0xFF7EE0B5.toInt()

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
        val r = dp(context, 14).toFloat()
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rounded(CARD_FOCUS, r, dp(context, 2), ACCENT))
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
