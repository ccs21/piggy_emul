package com.piggyemul.n3ds

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

/** 게임 목록. A: 실행, Y(또는 길게 누르기): 게임별 설정. */
class MainActivity : Activity() {
    private var roms: List<Rom> = emptyList()
    private lateinit var grid: GridView
    private lateinit var empty: TextView
    private lateinit var count: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = Ui.dp(this, 20)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            setPadding(pad, pad, pad, 0)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(Ui.text(this, "🐷 Piggy 3DS", 24f, Ui.TEXT, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        count = Ui.text(this, "", 13f, Ui.MUTED)
        header.addView(count)
        val gap = Ui.dp(this, 8)
        header.addView(Ui.button(this, "롬 폴더") { pickFolder() }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = gap * 2 })
        header.addView(Ui.button(this, "설정") { startActivity(Intent(this, SettingsActivity::class.java)) }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = gap })
        root.addView(header)

        empty = Ui.text(this, "롬 폴더를 추가하면 3DS 게임이 여기에 나옵니다.\n(.3ds .cci .cxi .cia)", 15f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(empty, LinearLayout.LayoutParams(-1, 0, 1f))

        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = Ui.dp(this@MainActivity, 220)
            horizontalSpacing = gap * 2
            verticalSpacing = gap * 2
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            // 패드로 고른 카드: 분홍 테두리
            selector = Ui.rounded(0x22FF8FB3, Ui.dp(this@MainActivity, 14).toFloat(), Ui.dp(this@MainActivity, 2), Ui.ACCENT)
            setDrawSelectorOnTop(true)
            clipToPadding = false
            setPadding(0, gap * 2, 0, pad)
            adapter = Adapter()
            setOnItemClickListener { _, _, i, _ -> Launch.play(this@MainActivity, roms[i]) }
            setOnItemLongClickListener { _, _, i, _ -> openSettings(roms[i]); true }
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        handleReplay(intent)
        // 런처에서 켜다가 업데이트로 재시작된 게임: 권한이 남아 있으면 이어서 켠다
        Library.prefs(this).getString("resume", null)?.let { pending ->
            Library.prefs(this).edit().remove("resume").apply()
            try { Launch.play(this, Rom.read(this, Uri.parse(pending))) } catch (_: Exception) {}
        } ?: Updater.checkQuietly(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleReplay(intent)
    }

    /** 게임 메뉴의 "다시 시작": 게임 프로세스가 끝난 뒤 같은 롬을 다시 켠다. */
    private fun handleReplay(intent: Intent?) {
        if (intent?.action != "com.piggyemul.n3ds.REPLAY") return
        val uri = intent.getStringExtra("rom")?.let(Uri::parse) ?: return
        Launch.start(this, Rom.read(this, uri))
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        thread {
            roms.firstOrNull()?.let { Library.settle(this, it) }
            val found = Library.scan(this)
            runOnUiThread {
                roms = found
                (grid.adapter as BaseAdapter).notifyDataSetChanged()
                empty.visibility = if (found.isEmpty()) View.VISIBLE else View.GONE
                grid.visibility = if (found.isEmpty()) View.GONE else View.VISIBLE
                count.text = if (found.isEmpty()) "" else "${found.size}개"
                if (found.isNotEmpty() && !grid.hasFocus()) grid.requestFocus()
            }
        }
    }

    private fun pickFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1)
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val tree = data?.data
        if (request == 1 && result == RESULT_OK && tree != null) {
            Library.addRomFolder(this, tree)
            refresh()
        }
    }

    private fun openSettings(rom: Rom) {
        startActivity(Intent(this, GameSettingsActivity::class.java).setData(rom.uri).putExtra("name", rom.fileName))
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_Y || keyCode == KeyEvent.KEYCODE_MENU) {
            val i = grid.selectedItemPosition
            if (i >= 0 && i < roms.size) { openSettings(roms[i]); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = roms.size
        override fun getItem(i: Int) = roms[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
            val rom = roms[i]
            val card = (convert as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBackground(this@MainActivity)
                val p = Ui.dp(this@MainActivity, 14)
                setPadding(p, p, p, p)
                minimumHeight = Ui.dp(this@MainActivity, 110)
                addView(Ui.text(this@MainActivity, "", 16f, Ui.TEXT, bold = true).apply { maxLines = 2 })
                addView(Ui.text(this@MainActivity, "", 12f, Ui.MUTED))
                addView(LinearLayout(this@MainActivity))
            }
            (card.getChildAt(0) as TextView).text = rom.displayName
            (card.getChildAt(1) as TextView).text = rom.titleId ?: rom.fileName
            val chips = card.getChildAt(2) as LinearLayout
            chips.removeAllViews()
            val recompile = Library.recompile(this@MainActivity, rom)
            chips.addView(
                if (!recompile) Ui.chip(this@MainActivity, "일반 실행", Ui.MUTED)
                else if (Library.isBuilt(this@MainActivity, rom)) Ui.chip(this@MainActivity, "리컴파일 완료", Ui.OK)
                else Ui.chip(this@MainActivity, "리컴파일: 첫 실행 때", Ui.ACCENT)
            )
            if (rom.encrypted) chips.addView(Ui.chip(this@MainActivity, "암호화됨", Ui.MUTED), LinearLayout.LayoutParams(-2, -2).apply { marginStart = Ui.dp(this@MainActivity, 6) })
            return card
        }
    }
}
