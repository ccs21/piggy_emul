package com.piggyemul.n3ds

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 설정 화면 공통: 제목 + 줄 목록.
 * - 카테고리 줄: 큰 제목, 설명 한 줄, 오른쪽 ›
 * - 값 줄: 이름(왼쪽), 현재 값(오른쪽, 강조색), 설명(아래 한 줄)
 * 패드 포커스는 강조색 테두리 하나. 애니메이션 없음.
 */
/** 상태 표시줄·내비게이션 줄 색을 배색에 맞춘다. */
fun barColors(activity: Activity) {
    val w = activity.window
    @Suppress("DEPRECATION") run {
        w.statusBarColor = Ui.BG
        w.navigationBarColor = Ui.BG
        var flags = w.decorView.systemUiVisibility
        flags = if (Ui.light) flags or android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            else flags and (android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()
        w.decorView.systemUiVisibility = flags
    }
}

abstract class RowsActivity : Activity() {
    protected lateinit var list: LinearLayout
    /** 화면 맨 아래에 고정되는 버튼 줄(마법사의 다음/이전). 쓰지 않으면 숨김. */
    protected lateinit var bar: LinearLayout
    private val refreshers = ArrayList<() -> Unit>()
    private var focused = false
    /** 아래 고정 줄에서 내려왔을 때 먼저 설 버튼(마법사: 다음) */
    private var primaryBar: android.view.View? = null
    private var firstRow: android.view.View? = null
    private val rows = ArrayList<android.view.View>()

    private var drawnLight: Boolean? = null

    protected fun page(title: String, subtitle: String? = null) {
        Ui.load(this)
        drawnLight = Ui.light
        barColors(this)
        // 같은 화면에서 쪽을 바꿔 그릴 때(마법사) 이전 쪽의 줄·갱신을 버린다
        rows.clear()
        refreshers.clear()
        focused = false
        firstRow = null
        primaryBar = null
        val pad = Ui.dp(this, 20)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        list.addView(Ui.text(this, title, Ui.SIZE_TITLE, Ui.TEXT, bold = true))
        if (subtitle != null) list.addView(Ui.text(this, subtitle, Ui.SIZE_HELP, Ui.MUTED))
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            isFillViewport = true
            // 패드로 열었을 때 화면 전체가 포커스를 잡아 회색으로 덮이지 않게: 첫 줄이 포커스
            isFocusable = false
            defaultFocusHighlightEnabled = false
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            addView(list)
        }
        bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Ui.BG)
            setPadding(pad, Ui.dp(this@RowsActivity, 8), pad, Ui.dp(this@RowsActivity, 12))
            visibility = android.view.View.GONE
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(-1, -2))
        })
        list.isFocusable = false
        list.post { firstRow?.requestFocus() }
    }

    protected fun section(name: String) {
        list.addView(Ui.text(this, name, Ui.SIZE_SECTION, Ui.ACCENT, bold = true).apply {
            setPadding(Ui.dp(this@RowsActivity, 4), Ui.dp(this@RowsActivity, 18), 0, Ui.dp(this@RowsActivity, 6))
        })
    }

    protected fun note(text: String) {
        list.addView(Ui.text(this, text, Ui.SIZE_HELP, Ui.MUTED).apply {
            setPadding(Ui.dp(this@RowsActivity, 4), Ui.dp(this@RowsActivity, 6), 0, Ui.dp(this@RowsActivity, 6))
        })
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = Ui.cardBackground(this@RowsActivity)
        val p = Ui.dp(this@RowsActivity, Ui.PAD)
        setPadding(p, p, p, p)
        isFocusable = true
        isClickable = true
    }

    private fun add(row: LinearLayout) {
        list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dp(this@RowsActivity, 6) })
        rows.add(row)
        if (!focused) { firstRow = row; row.requestFocus(); focused = true }
    }

    /** 카테고리(하위 메뉴로 들어가는 줄). */
    protected fun category(label: String, help: String?, onClick: () -> Unit) {
        val row = card()
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(Ui.text(this, label, Ui.SIZE_LABEL + 1, Ui.TEXT, bold = true))
        if (help != null) texts.addView(Ui.text(this, help, Ui.SIZE_HELP, Ui.MUTED))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(Ui.text(this, "›", 26f, Ui.MUTED))
        row.setOnClickListener { onClick() }
        add(row)
    }

    /** 누를 수 있는 줄. value가 있으면 오른쪽에 현재 값을 보여 준다. */
    protected fun row(label: String, help: String? = null, value: (() -> String)? = null, onClick: () -> Unit): LinearLayout {
        val row = card()
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(Ui.text(this, label, Ui.SIZE_LABEL, Ui.TEXT))
        if (help != null) texts.addView(Ui.text(this, help, Ui.SIZE_HELP, Ui.MUTED))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value != null) {
            val shown: TextView = Ui.text(this, value(), Ui.SIZE_VALUE, Ui.ACCENT, bold = true).apply {
                setPadding(Ui.dp(this@RowsActivity, 12), 0, 0, 0)
                gravity = Gravity.END
            }
            row.addView(shown)
            refreshers.add { shown.text = value() }
        }
        row.setOnClickListener { onClick(); refreshAll() }
        add(row)
        return row
    }

    /** 아래 고정 줄의 버튼. weight 1씩 나눠 가진다. */
    protected fun barButton(label: String, primary: Boolean = false, onClick: () -> Unit) {
        val b = card().apply {
            gravity = Gravity.CENTER
            val p = Ui.dp(this@RowsActivity, 10)
            setPadding(p, p, p, p)
        }
        if (primary) primaryBar = b
        b.addView(Ui.text(this, label, Ui.SIZE_LABEL, Ui.TEXT, bold = true))
        b.setOnClickListener { onClick() }
        bar.visibility = android.view.View.VISIBLE
        bar.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
            if (bar.childCount > 0) marginStart = Ui.dp(this@RowsActivity, 8)
        })
        rows.add(b)
        if (!focused) { firstRow = b; b.requestFocus(); focused = true }
        // 고를 항목이 없는 쪽: "다음"에 바로 선다
        else if (primary && firstRow?.parent === bar) { firstRow = b; b.requestFocus() }
    }

    /** 방향키 순환: 첫 줄에서 위 → 마지막 줄, 마지막 줄에서 아래 → 첫 줄. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && rows.size > 1) {
            val at = rows.indexOf(currentFocus)
            val down = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
            val focus = currentFocus
            if (down && primaryBar != null && focus != null && focus.parent !== bar && at >= 0 && rows.getOrNull(at + 1)?.parent === bar) {
                primaryBar?.requestFocus(); return true
            }
            val target = when {
                event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP && at == 0 -> rows.last()
                event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN && at == rows.size - 1 -> rows.first()
                else -> null
            }
            if (target != null) {
                target.requestFocus()
                if (target === rows.first()) (list.parent as? ScrollView)?.scrollTo(0, 0)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    protected fun refreshAll() = refreshers.forEach { it() }

    /** 값이 바뀔 때마다 다시 그릴 것(미리보기 그림 등). */
    protected fun onRefresh(f: () -> Unit) { refreshers.add(f); f() }

    override fun onResume() {
        super.onResume()
        // 다른 화면에서 배색을 바꾸고 돌아왔으면 새 배색으로 다시 그리기
        Ui.load(this)
        if (drawnLight != null && drawnLight != Ui.light) { recreate(); return }
        refreshAll()
    }
}
