package com.piggyemul.n3ds

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** 설정 화면 공통: 제목 + 카드 줄 목록. 줄을 누르면 값이 바뀌고 오른쪽에 현재 값이 보인다. */
abstract class RowsActivity : Activity() {
    protected lateinit var list: LinearLayout
    private val refreshers = ArrayList<() -> Unit>()

    protected fun page(title: String, subtitle: String? = null) {
        val pad = Ui.dp(this, 20)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        list.addView(Ui.text(this, title, 22f, Ui.TEXT, bold = true))
        if (subtitle != null) list.addView(Ui.text(this, subtitle, 13f, Ui.MUTED))
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(list)
        })
    }

    protected fun section(name: String) {
        list.addView(Ui.text(this, name, 13f, Ui.ACCENT, bold = true).apply { setPadding(0, Ui.dp(this@RowsActivity, 18), 0, Ui.dp(this@RowsActivity, 6)) })
    }

    /** 누를 수 있는 줄. value가 있으면 오른쪽에 현재 값을 보여 준다. */
    protected fun row(label: String, help: String? = null, value: (() -> String)? = null, onClick: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBackground(this@RowsActivity)
            val p = Ui.dp(this@RowsActivity, 14)
            setPadding(p, p, p, p)
            isFocusable = true
            isClickable = true
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(Ui.text(this, label, 16f, Ui.TEXT))
        if (help != null) texts.addView(Ui.text(this, help, 12f, Ui.MUTED))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value != null) {
            val shown: TextView = Ui.text(this, value(), 14f, Ui.ACCENT, bold = true)
            row.addView(shown)
            refreshers.add { shown.text = value() }
        }
        row.setOnClickListener { onClick(); refreshers.forEach { it() } }
        list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dp(this@RowsActivity, 8) })
        if (list.childCount <= 4) row.requestFocus()
    }

    protected fun refreshAll() = refreshers.forEach { it() }
}
