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
    /** 화면이 둘인 기기: 고른 게임의 3D 배너를 아래 화면에 */
    private var lastPicked: String? = null
    private val banner by lazy { com.piggyemul.n3ds.banner.BannerScreen(this) }

    private var drawnLight = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Options.migrate(this)
        Ui.load(this)
        drawnLight = Ui.light
        barColors(this)
        // 앱에 든 드라이버를 앱을 켤 때 미리 풀어 둔다(리컴파일 드라이버 목록에 바로 보이게)
        thread { try { Drivers.ensureBundled(this) } catch (_: Exception) {} }
        thread { SaveShare.backup(this) }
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
        header.addView(android.widget.ImageView(this).apply { setImageResource(R.drawable.piggy_mascot) },
            LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)).apply { rightMargin = Ui.dp(this@MainActivity, 8) })
        header.addView(Ui.text(this, getString(R.string.app_name), 26f, Ui.TEXT, bold = true))
        // 앱 이름 옆 작은 글씨로 현재 버전
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { null }
        header.addView(Ui.text(this, version?.let { "v${it}" } ?: "", 14f, Ui.MUTED).apply { gravity = Gravity.BOTTOM },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(this@MainActivity, 8); gravity = Gravity.BOTTOM; bottomMargin = Ui.dp(this@MainActivity, 4) })
        count = Ui.text(this, "", 16f, Ui.MUTED)
        header.addView(count)
        val gap = Ui.dp(this, 8)
        header.addView(Ui.button(this, L.t("롬 폴더")) { folders() }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = gap * 2 })
        header.addView(Ui.button(this, L.t("CIA 설치")) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 4)
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = gap })
        header.addView(Ui.button(this, L.t("설정")) { SettingsActivity.open(this) }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = gap })
        root.addView(header)

        empty = Ui.text(this, L.t("롬 폴더를 추가하면 3DS 게임이 여기에 나옵니다.\n(.3ds .cci .cxi .cia)"), 18f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(empty, LinearLayout.LayoutParams(-1, 0, 1f))

        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = Ui.dp(this@MainActivity, 320)
            horizontalSpacing = gap * 2
            verticalSpacing = Ui.dp(this@MainActivity, 8)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            // 패드로 고른 카드: 분홍 테두리
            selector = Ui.rounded(0x22FF8FB3, Ui.dp(this@MainActivity, 14).toFloat(), Ui.dp(this@MainActivity, 2), Ui.ACCENT)
            setDrawSelectorOnTop(true)
            clipToPadding = false
            setPadding(0, gap, 0, pad)
            adapter = Adapter()
            setOnItemClickListener { _, _, i, _ ->
                Library.prefs(this@MainActivity).edit().remove("fromLauncher").apply()
                Launch.playChecked(this@MainActivity, roms[i])
            }
            setOnItemLongClickListener { _, _, i, _ -> openSettings(roms[i]); true }
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, i: Int, id: Long) {
                    roms.getOrNull(i)?.let { lastPicked = it.uri.toString() }
                    banner.select(roms.getOrNull(i))
                }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        // 처음 켤 때: 주요 설정 마법사(런처에서 게임을 바로 켠 경우는 제외)
        if (SetupActivity.needed(this) && intent?.action != "com.piggyemul.n3ds.REPLAY" && Library.prefs(this).getString("resume", null) == null) SetupActivity.open(this)
        // 마법사를 예전에 끝낸 사용자: 새로 생긴 권한 단계만 한 번
        else if (SetupActivity.permissionsNeeded(this) && intent?.action != "com.piggyemul.n3ds.REPLAY" && Library.prefs(this).getString("resume", null) == null) SetupActivity.openPermissions(this)
        UpdateJob.schedule(this)
        handleReplay(intent)
        // 런처에서 켜다가 업데이트로 재시작된 게임: 권한이 남아 있으면 이어서 켠다
        Library.prefs(this).getString("resume", null)?.let { pending ->
            Library.prefs(this).edit().remove("resume").apply()
            try { Launch.play(this, Rom.read(this, Uri.parse(pending))) } catch (_: Exception) {}
        } ?: if (intent?.action == UpdateJob.ACTION_UPDATE) Updater.check(this, force = true, then = null) else Updater.checkQuietly(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // "업데이트가 있습니다" 알림을 눌렀을 때
        if (intent.action == UpdateJob.ACTION_UPDATE) Updater.check(this, force = true, then = null)
        handleReplay(intent)
    }

    /** 게임 메뉴의 "다시 시작": 게임 프로세스가 끝난 뒤 같은 롬을 다시 켠다. */
    private fun handleReplay(intent: Intent?) {
        if (intent?.action != "com.piggyemul.n3ds.REPLAY") return
        val uri = intent.getStringExtra("rom")?.let(Uri::parse) ?: return
        if (intent.getBooleanExtra("fromLauncher", false)) Library.prefs(this).edit().putBoolean("fromLauncher", true).apply()
        Launch.start(this, Rom.read(this, uri))
    }

    override fun onResume() {
        super.onResume()
        Updater.afterAllow(this)
        // 설정에서 화면 배색을 바꿨으면 새 배색으로 다시 그리기
        Ui.load(this)
        if (Ui.light != drawnLight) { recreate(); return }
        banner.start()
        refresh()
    }

    override fun onPause() {
        // 게임을 켜거나 다른 화면으로 가면 아래 화면을 바로 놓아준다
        banner.stop()
        super.onPause()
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
                count.text = if (found.isEmpty()) "" else L.f("{0}개", found.size)
                if (found.isNotEmpty() && !grid.hasFocus()) grid.requestFocus()
                // 고른 게임이 없을 때(처음 켰을 때·설정에서 돌아왔을 때): 마지막에 고른 게임, 없으면 첫 게임
                banner.select(found.getOrNull(grid.selectedItemPosition)
                    ?: found.firstOrNull { it.uri.toString() == lastPicked } ?: found.firstOrNull())
            }
        }
    }

    /** 등록된 롬 폴더 보기: 누르면 삭제(목록에서만 빠짐), 아래에 폴더 추가. */
    private fun folders() {
        val list = Library.romFolders(this)
        val names = list.map { folderName(it) }.toTypedArray()
        val b = android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(L.t("롬 폴더"))
            .setPositiveButton(L.t("폴더 추가")) { _, _ -> pickFolder() }
            .setNegativeButton(L.t("닫기"), null)
        if (list.isEmpty()) b.setMessage(L.t("등록된 폴더가 없습니다."))
        else b.setItems(names.map { L.f("{0}      ·  삭제", it) }.toTypedArray()) { _, i ->
            android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                .setMessage(L.f("{0} 폴더를 삭제할까요?\n목록에서만 빠지고, 폴더와 게임 파일은 지워지지 않아요.", names[i]))
                .setPositiveButton(L.t("삭제")) { _, _ -> Library.removeRomFolder(this, list[i]); refresh(); folders() }
                .setNegativeButton(L.t("취소")) { _, _ -> folders() }
                .show()
        }
        b.show()
    }

    private fun folderName(tree: Uri): String = try {
        val id = android.provider.DocumentsContract.getTreeDocumentId(tree)
        val path = id.substringAfter(':', "")
        val vol = id.substringBefore(':')
        (if (vol == "primary") L.t("내장 저장소") else L.t("SD카드")) + if (path.isEmpty()) "" else " / ${path}"
    } catch (_: Exception) { tree.toString() }

    private fun pickFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1)
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 4 && result == RESULT_OK && data != null) {
            val uris = ArrayList<Uri>()
            data.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri) }
            if (uris.isEmpty()) data.data?.let(uris::add)
            if (uris.isNotEmpty()) startActivity(Intent(this, com.piggyemul.n3ds.az.CiaActivity::class.java)
                .putParcelableArrayListExtra("uris", uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .also { i -> i.clipData = android.content.ClipData.newRawUri("cia", uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } } })
            return
        }
        val tree = data?.data
        if (request == 1 && result == RESULT_OK && tree != null) {
            Library.addRomFolder(this, tree)
            refresh()
            folders()
        }
    }

    private fun openSettings(rom: Rom) {
        startActivity(Intent(this, GameSettingsActivity::class.java).setData(rom.uri).putExtra("name", rom.fileName))
    }

    private var backAt = 0L

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // 패드 B는 앱을 끄지 않는다(안드로이드가 B를 '뒤로'로 바꾸지 않게 여기서 먹는다)
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B) return true
        if (keyCode == KeyEvent.KEYCODE_BACK && event.repeatCount == 0) {
            // B를 '뒤로'로 바꿔 보낸 것(대체 키)만 막는다. 기기의 진짜 뒤로가기 버튼은 패드 장치에서 와도 종료 처리.
            // 레트로이드처럼 B 버튼 자체가 BACK으로 매핑된 기기: 리눅스 게임패드 버튼 스캔코드(BTN_SOUTH..BTN_THUMBR, 0x130~0x13F)면 B로 본다.
            if (event.flags and KeyEvent.FLAG_FALLBACK != 0 || event.scanCode in 0x130..0x13F) return true
            val now = android.os.SystemClock.uptimeMillis()
            if (now - backAt < 2000) { finish(); return true }
            backAt = now
            android.widget.Toast.makeText(this, L.t("한 번 더 누르면 종료됩니다"), android.widget.Toast.LENGTH_SHORT).show()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BUTTON_Y || keyCode == KeyEvent.KEYCODE_MENU) {
            val i = grid.selectedItemPosition
            if (i >= 0 && i < roms.size) { openSettings(roms[i]); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BACK) return true
        return super.onKeyUp(keyCode, event)
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = roms.size
        override fun getItem(i: Int) = roms[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
            val rom = roms[i]
            val ctx = this@MainActivity
            val card = (convert as? LinearLayout) ?: LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                background = Ui.cardBackground(ctx)
                val p = Ui.dp(ctx, 12)
                setPadding(p, Ui.dp(ctx, 6), p, Ui.dp(ctx, 6))
                // 모든 카드를 같은 높이로: 줄마다 높이가 달라 겹치던 문제
                layoutParams = android.widget.AbsListView.LayoutParams(-1, (Ui.dp(ctx, 110) * maxOf(1f, ctx.resources.configuration.fontScale / 1.15f)).toInt())
                addView(android.widget.ImageView(ctx).apply {
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    background = Ui.rounded(0x33000000, Ui.dp(ctx, 10).toFloat())
                    clipToOutline = true
                }, LinearLayout.LayoutParams(Ui.dp(ctx, 72), Ui.dp(ctx, 72)).apply { marginEnd = Ui.dp(ctx, 12); gravity = Gravity.CENTER_VERTICAL })
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Ui.text(ctx, "", 18f, Ui.TEXT, bold = true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                    addView(LinearLayout(ctx), LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dp(ctx, 6) })
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
            }
            val icon = card.getChildAt(0) as android.widget.ImageView
            val bmp = Icons.load(ctx, rom.titleId)
            if (bmp != null) {
                icon.setImageBitmap(bmp)
            } else {
                icon.setImageDrawable(null)
            }
            val info = card.getChildAt(1) as LinearLayout
            (info.getChildAt(0) as TextView).text = rom.displayName
            val chips = info.getChildAt(1) as LinearLayout
            chips.removeAllViews()
            val recompile = Library.recompile(this@MainActivity, rom)
            chips.addView(
                if (!recompile) Ui.chip(this@MainActivity, L.t("일반 실행"), Ui.MUTED)
                else if (Library.isBuilt(this@MainActivity, rom)) Ui.chip(this@MainActivity, L.t("리컴파일 완료"), Ui.GOOD)
                else Ui.chip(this@MainActivity, L.t("리컴파일: 첫 실행 때"), Ui.ACCENT)
            )
            if (rom.encrypted) chips.addView(Ui.chip(this@MainActivity, L.t("암호화됨"), Ui.MUTED), LinearLayout.LayoutParams(-2, -2).apply { marginStart = Ui.dp(this@MainActivity, 6) })
            return card
        }
    }
}
