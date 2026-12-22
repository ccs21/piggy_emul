package com.piggyemul.n3ds.pad

import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.max

/**
 * 일반 실행 게임 화면 위의 가상 패드. 손가락마다 처음 닿은 것을 쥔다(엔진 touch.rs hold와 같음):
 * 스틱·십자는 손가락이 벗어나도 계속 쥐고, 버튼은 미끄러지며 지나가는 버튼을 누르고,
 * 아무것도 아닌 곳의 손가락은 3DS 터치 화면으로 넘긴다.
 */
class PadView(context: Context, private val game: String?, private val dual: Boolean, private val output: Output) : View(context) {
    interface Output {
        fun button(code: Int, pressed: Boolean)
        /** axis 0 = 슬라이드 패드, 1 = C 스틱. 아래가 +. */
        fun stick(axis: Int, x: Float, y: Float)
        /** 패드가 아닌 곳의 손가락(action 0 누름, 1 뗌, 2 움직임). */
        fun screenTouch(x: Float, y: Float, action: Int)
        fun menu()
    }

    private val drawer = PadDrawer()
    private var list: List<Placed> = emptyList()

    private sealed class Grip {
        class Control(val index: Int) : Grip()
        object Buttons : Grip()
        object Free : Grip()
    }

    private val grips = HashMap<Int, Grip>()
    private var keys = HashSet<Int>()
    private val sticks = HashMap<Int, Pair<Float, Float>>()
    private val lit = HashSet<Int>()
    private var freeId = -1

    fun setStrength(factor: Float) { drawer.alpha = factor; invalidate() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        reload()
    }

    /** 배치 파일을 다시 읽는다(편집 후 돌아왔을 때). */
    fun reload() {
        if (width == 0 || height == 0) return
        val fw = width.toFloat(); val fh = height.toFloat()
        list = Pad.layout(context, game, fw, fh, Pad.screens(fw, fh, dual))
        drawer.place(list, fw, fh)
        releaseAll()
        invalidate()
    }

    fun releaseAll() {
        grips.clear()
        apply(HashSet(), HashMap(), HashSet())
        if (freeId >= 0) { output.screenTouch(0f, 0f, 1); freeId = -1 }
    }

    override fun onDraw(canvas: Canvas) {
        drawer.draw(canvas, { drawer.drawn.indexOf(it) in lit }, keys) { sticks[drawer.drawn.indexOf(it)] }
    }

    private fun isButton(d: Drawn) = d.part.kind == Pad.Kind.ROUND || d.part.kind == Pad.Kind.FLAT

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val leaving = when (e.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> e.actionIndex
            MotionEvent.ACTION_CANCEL -> -2
            else -> -1
        }
        val newKeys = HashSet<Int>()
        val newSticks = HashMap<Int, Pair<Float, Float>>()
        val newLit = HashSet<Int>()
        val alive = HashSet<Int>()
        var menu = false
        for (i in 0 until e.pointerCount) {
            if (leaving == -2 || i == leaving) continue
            val id = e.getPointerId(i)
            val x = e.getX(i); val y = e.getY(i)
            alive.add(id)
            val grip = grips.getOrPut(id) {
                val n = drawer.nearest(x, y)
                when {
                    n == null -> Grip.Free
                    isButton(drawer.drawn[n]) -> Grip.Buttons
                    else -> Grip.Control(n)
                }
            }
            val index = when (grip) {
                is Grip.Free -> {
                    if (freeId == -1 || freeId == id) {
                        output.screenTouch(x, y, if (freeId == -1) 0 else 2)
                        freeId = id
                    }
                    continue
                }
                is Grip.Buttons -> drawer.nearest(x, y) { isButton(it) } ?: continue
                is Grip.Control -> grip.index
            }
            val d = drawer.drawn[index]
            val dx = x - d.x; val dy = y - d.y
            when (d.part.kind) {
                Pad.Kind.ROUND, Pad.Kind.FLAT -> {
                    newLit.add(index)
                    if (d.part.key == Pad.MENU) {
                        if (!lit.contains(index)) menu = true
                    } else newKeys.add(d.part.key)
                }
                Pad.Kind.DPAD -> {
                    val dist = hypot(dx, dy)
                    if (dist > d.radius * 0.15f) {
                        if (Math.abs(dx) > dist * 0.38f) newKeys.add(if (dx < 0) Pad.LEFT else Pad.RIGHT)
                        if (Math.abs(dy) > dist * 0.38f) newKeys.add(if (dy < 0) Pad.UP else Pad.DOWN)
                    }
                }
                Pad.Kind.STICK, Pad.Kind.CSTICK -> {
                    val ax = dx / d.radius; val ay = dy / d.radius
                    val len = max(1f, hypot(ax, ay))
                    newSticks[index] = ax / len to ay / len
                    newLit.add(index)
                }
            }
        }
        grips.keys.retainAll(alive)
        if (freeId >= 0 && freeId !in alive) {
            val i = e.findPointerIndex(freeId)
            output.screenTouch(if (i >= 0) e.getX(i) else 0f, if (i >= 0) e.getY(i) else 0f, 1)
            freeId = -1
        }
        apply(newKeys, newSticks, newLit)
        if (menu) output.menu()
        return true
    }

    private fun apply(newKeys: HashSet<Int>, newSticks: HashMap<Int, Pair<Float, Float>>, newLit: HashSet<Int>) {
        for (k in keys) if (k !in newKeys) output.button(k, false)
        for (k in newKeys) if (k !in keys) output.button(k, true)
        for (kind in listOf(Pad.Kind.STICK, Pad.Kind.CSTICK)) {
            val axis = if (kind == Pad.Kind.STICK) 0 else 1
            val before = sticks.entries.firstOrNull { drawer.drawn.getOrNull(it.key)?.part?.kind == kind }?.value
            val now = newSticks.entries.firstOrNull { drawer.drawn.getOrNull(it.key)?.part?.kind == kind }?.value
            if (now != null) output.stick(axis, now.first, now.second)
            else if (before != null) output.stick(axis, 0f, 0f)
        }
        val changed = keys != newKeys || sticks != newSticks || lit != newLit
        keys = newKeys
        sticks.clear(); sticks.putAll(newSticks)
        lit.clear(); lit.addAll(newLit)
        if (changed) invalidate()
    }
}
