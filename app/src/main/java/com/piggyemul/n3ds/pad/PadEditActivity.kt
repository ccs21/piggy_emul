package com.piggyemul.n3ds.pad

import com.piggyemul.n3ds.L

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.piggyemul.n3ds.LayoutPreview
import com.piggyemul.n3ds.Options
import com.piggyemul.n3ds.Ui
import kotlin.math.hypot

/**
 * 가상 패드 배치 편집. 두 실행 모드가 같이 쓰는 files/config/touch.toml을 고친다.
 * 가로·세로 배치는 따로: 기기를 돌리면 그 방향 배치를 고친다.
 * 컨트롤을 끌어 옮기고, 고른 것 하나는 모서리 점을 끌어 크기를 바꾼다.
 * "여러 개 선택"으로 여러 개를 고르고 "크기 맞추기"를 누르면 처음 고른 것과 같은 크기가 된다.
 */
class PadEditActivity : Activity() {
    companion object {
        /** game = 게임 키(null이면 모든 게임 공통 배치). */
        fun open(context: Context, game: String? = null, gameName: String? = null) =
            context.startActivity(Intent(context, PadEditActivity::class.java).putExtra("game", game).putExtra("gameName", gameName))
    }

    private var game: String? = null
    private var loaded = PadFile()
    /** 고치는 배치(방향마다). 파일에 없던 방향은 따르던 배치(게임별이면 공통, 아니면 기본)를 복사해 시작. */
    private var upright: MutableList<Placed>? = null
    private var sideways: MutableList<Placed>? = null
    /** 파일에 그 방향 배치가 있었는지. */
    private var hadUpright = false
    private var hadSideways = false
    /** 그 방향을 손댔는지: 손대지 않은 방향은 파일에 쓰지 않는다(계속 공통·기본을 따르게). */
    private var dirtyUpright = false
    private var dirtySideways = false
    /** 기본값으로 되돌린 방향: 파일에서 그 방향 배치를 지운다(게임별이면 공통 배치, 공통이면 기본 배치로). */
    private var resetUpright = false
    private var resetSideways = false

    private lateinit var edit: EditView
    private lateinit var bar: LinearLayout
    private lateinit var hint: TextView
    private val tools = HashMap<String, TextView>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = intent.getStringExtra("game")
        loaded = Pad.load(Pad.fileFor(this, game))
        val u = loaded.upright; val s = loaded.sideways
        upright = u; sideways = s
        hadUpright = u != null; hadSideways = s != null
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        edit = EditView(this)
        root.addView(edit, FrameLayout.LayoutParams(-1, -1))
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        hint = TextView(this).apply {
            setTextColor(Ui.TEXT); textSize = 14f; gravity = Gravity.CENTER
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
        }
        panel.addView(hint)
        bar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        panel.addView(bar)
        root.addView(panel, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL or Gravity.TOP))
        setContentView(root)
        hideBars()
        buildBar()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun hideBars() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // 게임패드 B·뒤로 = 취소
        if ((event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_BUTTON_B) && event.action == KeyEvent.ACTION_UP) {
            askLeave(); return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_BUTTON_B) return true
        return super.dispatchKeyEvent(event)
    }

    private var changed = false

    private fun askLeave() {
        if (!changed) { finish(); return }
        AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setMessage(L.t("바꾼 배치를 저장할까요?"))
            .setPositiveButton(L.t("저장")) { _, _ -> save() }
            .setNegativeButton(L.t("저장 안 함")) { _, _ -> finish() }
            .setNeutralButton(L.t("계속 편집"), null)
            .show()
    }

    private fun save() {
        fun keep(list: MutableList<Placed>?, had: Boolean, dirty: Boolean, reset: Boolean) =
            if (dirty || (had && !reset)) list else null
        // 켜기·진하기는 저장할 때 파일에 있는 그대로(편집 중 다른 곳에서 바뀌었을 수 있어 다시 읽음)
        val now = Pad.load(Pad.fileFor(this, game))
        now.upright = keep(upright, hadUpright, dirtyUpright, resetUpright)
        now.sideways = keep(sideways, hadSideways, dirtySideways, resetSideways)
        Pad.save(Pad.fileFor(this, game), now)
        android.widget.Toast.makeText(this, L.t("가상 패드 배치를 저장했어요"), android.widget.Toast.LENGTH_SHORT).show()
        finish()
    }

    // ── 도구 줄 ──

    private fun tool(name: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = name; setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER
        val p = Ui.dp(this@PadEditActivity, 10)
        setPadding(p + 4, p - 2, p + 4, p - 2)
        background = GradientDrawable().apply { setColor(0xE62F6FE0.toInt()); cornerRadius = Ui.dp(this@PadEditActivity, 8).toFloat() }
        setOnClickListener { onClick() }
        tools[name] = this
    }

    private fun buildBar() {
        bar.removeAllViews(); tools.clear()
        val rows = listOf(
            listOf(tool(L.t("추가")) { add() }, tool(L.t("여러 개 선택")) { edit.multi = !edit.multi; edit.refresh() },
                tool(L.t("크기 맞추기")) { edit.sameSize() }, tool(L.t("작게")) { edit.scale(1f / 1.1f) }, tool(L.t("크게")) { edit.scale(1.1f) }),
            listOf(tool(L.t("분리")) { edit.split() }, tool(L.t("삭제")) { edit.remove() }, tool(if (game != null) L.t("공통 배치로") else L.t("기본값")) { edit.reset() },
                tool(L.t("취소")) { finish() }, tool(L.t("저장")) { save() }),
        )
        for (row in rows) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            for (t in row) line.addView(t, LinearLayout.LayoutParams(-2, -2).apply {
                val m = Ui.dp(this@PadEditActivity, 3); setMargins(m, m, m, m)
            })
            bar.addView(line)
        }
        updateBar()
    }

    fun updateBar() {
        val sel = edit.selected
        fun on(name: String, enabled: Boolean) { tools[name]?.apply { isEnabled = enabled; alpha = if (enabled) 1f else 0.35f } }
        on(L.t("크기 맞추기"), sel.size >= 2)
        on(L.t("분리"), sel.size == 1 && edit.list().getOrNull(sel[0])?.control == "ABXY")
        on(L.t("삭제"), sel.isNotEmpty())
        tools[L.t("여러 개 선택")]?.background = GradientDrawable().apply {
            setColor(if (edit.multi) Ui.ACCENT else 0xE62F6FE0.toInt()); cornerRadius = Ui.dp(this@PadEditActivity, 8).toFloat()
        }
        val list = edit.list()
        hint.text = when {
            edit.multi && sel.size >= 2 -> L.f("{0}개 고름 · 크기 맞추기 = 처음 고른 {1} 크기({2})로", sel.size, name(list[sel[0]].control), pct(list[sel[0]].size))
            edit.multi -> L.t("크기를 맞출 것들을 차례로 눌러 고르세요. 처음 고른 것이 기준이에요.")
            sel.size == 1 -> L.f("{0} · 크기 {1} · 끌어서 옮기고, 분홍 점을 끌어 크기 조절", name(list[sel[0]].control), pct(list[sel[0]].size))
            else -> L.t("컨트롤을 눌러 고르세요. 아무것도 안 고르고 작게/크게를 누르면 전부 바뀌어요.\n") +
                (intent.getStringExtra("gameName")?.let { "${it} · " } ?: L.t("모든 게임 · ")) + (if (edit.height > edit.width) L.t("세로") else L.t("가로")) + L.t(" 배치")
        }
        // 도구 줄은 컨트롤을 덜 가리는 높이로
        (hint.parent as? View)?.let { panel ->
            val y = edit.toolbarTop(panel.height)
            if (panel.translationY != y) panel.translationY = y
        }
    }

    private fun name(control: String) = Pad.LABELS[control] ?: control
    private fun pct(size: Float) = "${(size * 100).toInt()}%"

    private fun add() {
        val have = edit.list().map { it.control }.toSet()
        val names = Pad.CONTROLS.map { it.first }.filter { it !in have }
        if (names.isEmpty()) {
            android.widget.Toast.makeText(this, L.t("모든 컨트롤이 이미 있어요"), android.widget.Toast.LENGTH_SHORT).show(); return
        }
        AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(L.t("추가할 컨트롤"))
            .setItems(names.map { name(it) }.toTypedArray()) { _, i -> edit.add(names[i]) }
            .setOnDismissListener { hideBars() }
            .show()
    }

    // ── 편집 화면 ──

    inner class EditView(context: Context) : View(context) {
        private val drawer = PadDrawer()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A8F99.toInt(); textAlign = Paint.Align.CENTER }
        private var screens: List<RectF> = emptyList()
        /** 고른 컨트롤 번호(고른 순서). */
        val selected = ArrayList<Int>()
        var multi = false
            set(v) { field = v; if (!v && selected.size > 1) selected.subList(1, selected.size).clear() }

        private var dragId = -1
        private var dragStart = floatArrayOf(0f, 0f)
        private var dragFrom: List<Pair<Float, Float>> = emptyList()
        private var sizing = false
        private var sizeEach = 0f
        private var moved = false
        private var tappedSelected = -1

        init { drawer.alpha = Pad.alpha(context, game) / 100f }

        fun list(): MutableList<Placed> {
            if (width == 0) return mutableListOf()
            val w = width.toFloat(); val h = height.toFloat()
            return if (h > w) upright ?: fallback(w, h).also { upright = it }
            else sideways ?: fallback(w, h).also { sideways = it }
        }

        /** 파일에 없는 방향이 따르는 배치: 게임별이면 공통, 공통이면 기본. */
        fun fallback(w: Float, h: Float): MutableList<Placed> =
            if (game != null) Pad.common(context, w, h, screens).map { it.copy() }.toMutableList() else Pad.usual(w, h, screens)

        private fun touched() {
            changed = true
            if (height > width) dirtyUpright = true else dirtySideways = true
        }

        fun refresh() {
            drawer.place(list(), width.toFloat(), height.toFloat())
            invalidate()
            updateBar()
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            screens = Pad.screens(w.toFloat(), h.toFloat(), LayoutPreview.dualScreen(this@PadEditActivity))
            selected.clear()
            post { refresh() }
        }

        /** 도구 줄 위쪽 위치: 화면 그림 가운데, 컨트롤이 겹치면 위나 아래로. */
        fun toolbarTop(panelHeight: Int): Float {
            val h = height.toFloat()
            val middle = if (height > width) (screens.maxOfOrNull { it.bottom } ?: h) / 2f else h / 2f
            val half = panelHeight / 2f
            val wide = width * 0.35f
            for (c in listOf(middle, h * 0.3f, h * 0.7f, h * 0.2f, h * 0.8f)) {
                val clear = drawer.drawn.none { Math.abs(it.x - width / 2f) < wide + it.radius && Math.abs(it.y - c) < half + it.tall }
                if (clear) return (c - half).coerceIn(0f, h - panelHeight)
            }
            return (middle - half).coerceIn(0f, h - panelHeight)
        }

        /** 고른 것 하나의 크기 점: 화면 가운데 쪽 모서리. */
        private fun corner(of: Int): FloatArray {
            val b = drawer.bounds(of)
            return floatArrayOf(if (b.left + b.right < width) b.right else b.left, if (b.top + b.bottom < height) b.bottom else b.top)
        }

        override fun onDraw(canvas: Canvas) {
            paint.style = Paint.Style.FILL
            for ((i, r) in screens.withIndex()) {
                paint.color = 0xFF1E2128.toInt(); canvas.drawRect(r, paint)
                text.textSize = r.height() * 0.08f
                canvas.drawText(if (i == 0) L.t("위 화면") else L.t("아래 화면"), r.centerX(), r.centerY(), text)
            }
            drawer.draw(canvas, { it.of in selected }, emptySet()) { null }
            paint.style = Paint.Style.STROKE; paint.strokeWidth = Ui.dp(context, 2).toFloat()
            for ((n, of) in selected.withIndex()) {
                paint.color = if (n == 0 && multi) Ui.ACCENT else Color.WHITE
                canvas.drawRect(drawer.bounds(of), paint)
            }
            if (selected.size == 1 && !multi) {
                val c = corner(selected[0])
                paint.style = Paint.Style.FILL; paint.color = Ui.ACCENT
                canvas.drawCircle(c[0], c[1], drawer.unit * 0.32f, paint)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val list = list()
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val x = e.x; val y = e.y
                    dragId = e.getPointerId(0); moved = false; sizing = false; tappedSelected = -1
                    dragStart = floatArrayOf(x, y)
                    if (selected.size == 1 && !multi) {
                        val c = corner(selected[0])
                        if (hypot(x - c[0], y - c[1]) < drawer.unit * 0.8f) {
                            val p = list[selected[0]]
                            sizing = true
                            sizeEach = p.size / hypot(x - p.x * width, y - p.y * height).coerceAtLeast(1f)
                            return true
                        }
                    }
                    val hit = drawer.nearest(x, y)?.let { drawer.drawn[it].of }
                        ?: (0 until list.size).firstOrNull { drawer.bounds(it).contains(x, y) }
                    if (hit == null) {
                        if (!multi) selected.clear()
                    } else if (multi) {
                        if (hit in selected) tappedSelected = hit else selected.add(hit)
                    } else {
                        selected.clear(); selected.add(hit)
                    }
                    // 끌면 고른 것 모두가 같이 움직인다
                    dragFrom = selected.map { list[it].x to list[it].y }
                    if (hit == null) dragId = -1
                    refresh()
                }
                MotionEvent.ACTION_MOVE -> {
                    val i = e.findPointerIndex(dragId)
                    if (i < 0) return true
                    val x = e.getX(i); val y = e.getY(i)
                    if (sizing) {
                        val p = list[selected[0]]
                        p.size = (hypot(x - p.x * width, y - p.y * height) * sizeEach).coerceIn(Pad.MIN_SIZE, Pad.MAX_SIZE)
                        touched(); refresh(); return true
                    }
                    if (!moved && hypot(x - dragStart[0], y - dragStart[1]) < drawer.unit * 0.2f) return true
                    moved = true
                    val dx = (x - dragStart[0]) / width; val dy = (y - dragStart[1]) / height
                    selected.forEachIndexed { n, of ->
                        val (fx, fy) = dragFrom.getOrNull(n) ?: return@forEachIndexed
                        list[of].x = (fx + dx).coerceIn(0f, 1f); list[of].y = (fy + dy).coerceIn(0f, 1f)
                    }
                    touched(); refresh()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // 여러 개 선택에서 이미 고른 것을 끌지 않고 누르면 고르기 취소
                    if (multi && !moved && tappedSelected >= 0) { selected.remove(tappedSelected); refresh() }
                    dragId = -1; sizing = false
                }
            }
            return true
        }

        fun sameSize() {
            if (selected.size < 2) return
            val list = list()
            val size = list[selected[0]].size
            for (of in selected) list[of].size = size
            touched(); refresh()
        }

        fun scale(by: Float) {
            val list = list()
            val which = if (selected.isEmpty()) list.indices.toList() else selected
            for (of in which) list[of].size = (list[of].size * by).coerceIn(Pad.MIN_SIZE, Pad.MAX_SIZE)
            touched(); refresh()
        }

        fun remove() {
            val list = list()
            for (of in selected.sortedDescending()) list.removeAt(of)
            selected.clear(); touched(); refresh()
        }

        fun split() {
            if (selected.size != 1) return
            val list = list()
            val of = selected[0]
            val whole = list[of]
            if (whole.control != "ABXY") return
            val parts = drawer.drawn.filter { it.of == of }
            list.removeAt(of)
            for (d in parts) list.add(Placed(d.part.name, d.x / width, d.y / height, whole.size))
            selected.clear(); touched(); refresh()
        }

        fun add(name: String) {
            val list = list()
            val y = if (height > width) ((screens.maxOfOrNull { it.bottom } ?: 0f) + height) / 2f / height else 0.75f
            list.add(Placed(name, 0.5f, y, 1f))
            selected.clear(); selected.add(list.size - 1)
            touched(); refresh()
        }

        fun reset() {
            val w = width.toFloat(); val h = height.toFloat()
            if (h > w) { upright = fallback(w, h); resetUpright = true; dirtyUpright = false }
            else { sideways = fallback(w, h); resetSideways = true; dirtySideways = false }
            changed = true
            selected.clear(); refresh()
        }
    }
}
