package com.piggyemul.n3ds.cheats

import com.piggyemul.n3ds.L

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.piggyemul.n3ds.RowsActivity
import com.piggyemul.n3ds.Ui

/**
 * 게임 하나의 치트 목록: 켜고 끄기, 추가(코드 붙여 넣기), 파일에서 가져오기, 지우기.
 * 파일은 리컴파일 엔진과 같은 files/cheats/<TID>.txt. 일반 실행은 게임 중 메뉴를 닫으면 바로 다시 읽는다.
 */
open class CheatsActivity : RowsActivity() {
    companion object {
        private const val REQ_IMPORT = 1
        fun open(context: Context, titleId: String?, gameName: String?) {
            val cls = if (context.javaClass.name.contains(".az.")) com.piggyemul.n3ds.az.AzCheatsActivity::class.java else CheatsActivity::class.java
            context.startActivity(Intent(context, cls).putExtra("titleId", titleId).putExtra("gameName", gameName))
        }
    }

    private var file: java.io.File? = null
    private var cheats: MutableList<Cheats.Cheat> = ArrayList()
    private var gameName = ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        gameName = intent.getStringExtra("gameName") ?: ""
        file = Cheats.file(this, intent.getStringExtra("titleId"))
        draw()
    }

    private fun draw() {
        cheats = Cheats.load(file)
        page(L.t("치트"), L.f("{0} · 일반·리컴파일 같이 적용", gameName))
        val f = file
        if (f == null) {
            note(L.t("이 롬은 타이틀 ID를 읽지 못해서 치트를 쓸 수 없어요."))
            return
        }
        if (cheats.isEmpty()) note(L.t("치트가 없어요. 아래 '치트 추가'에서 코드를 붙여 넣거나, Citra/Azahar 치트 파일(.txt)을 가져오세요."))
        for (c in cheats) {
            row(c.name.ifEmpty { L.t("(이름 없음)") }.replace(Regex("^Cheat (\\d+)$"), L.t("치트 $1")), if (c.notes.isNotEmpty()) c.notes.joinToString(" ") else L.f("{0}줄", c.codes.size), { if (c.enabled) L.t("켬") else L.t("끔") }) {
                c.enabled = !c.enabled
                Cheats.save(f, cheats)
            }
        }
        section(L.t("관리"))
        row(L.t("치트 추가"), L.t("이름과 코드(8자리 16진수 두 개씩 한 줄)를 붙여 넣어요. 치트 파일 내용을 통째로 붙여 넣어도 돼요.")) { add() }
        row(L.t("파일에서 가져오기"), L.t("Citra/Azahar 치트 파일(.txt)에서 이 게임에 없는 치트를 더해요.")) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT)
        }
        if (cheats.isNotEmpty()) row(L.t("치트 지우기"), null) { remove() }
        note(L.t("일반 실행은 게임 중 메뉴를 닫으면 바로 적용돼요. 리컴파일 실행은 게임 중 메뉴의 치트에서도 똑같이 켜고 끌 수 있어요. 치트는 세이브를 망가뜨릴 수 있으니 저장 전에 조심하세요."))
    }

    private fun field(hint: String, lines: Int): EditText = EditText(this).apply {
        this.hint = hint
        setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED)
        if (lines > 1) {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = lines; gravity = android.view.Gravity.TOP
        } else inputType = InputType.TYPE_CLASS_TEXT
    }

    private fun add() {
        val f = file ?: return
        val name = field(L.t("이름"), 1)
        val codes = field(L.t("코드 (예: 12345678 9ABCDEF0)"), 6)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(this@CheatsActivity, 16); setPadding(p, p / 2, p, 0)
            addView(name); addView(codes)
        }
        AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(L.t("치트 추가"))
            .setView(box)
            .setNegativeButton(L.t("취소"), null)
            .setPositiveButton(L.t("추가")) { _, _ ->
                val text = codes.text.toString()
                // 치트 파일 내용([이름] 포함)이면 그대로 읽고, 코드만이면 이름을 붙여 하나로
                val added = if (text.lines().any { it.trim().startsWith('[') }) Cheats.parse(text).onEach { it.enabled = false }
                else {
                    val good = text.lines().mapNotNull { Cheats.code(it) }
                    val bad = text.lines().count { it.isNotBlank() && Cheats.code(it) == null }
                    if (bad > 0) toast(L.f("코드가 아닌 {0}줄은 뺐어요", bad))
                    if (good.isEmpty()) emptyList()
                    else listOf(Cheats.Cheat(name.text.toString().trim().ifEmpty { freeName() }, false, ArrayList(), good.toMutableList()))
                }
                if (added.isEmpty()) { toast(L.t("추가할 코드가 없어요")); return@setPositiveButton }
                merge(f, added)
            }
            .show()
    }

    private fun freeName(): String {
        var n = cheats.size + 1
        while (cheats.any { it.name == L.f("치트 {0}", n) }) n++
        return L.f("치트 {0}", n)
    }

    /** 이름이 같은 게 없을 때만 더한다(엔진 import와 같음). */
    private fun merge(f: java.io.File, added: List<Cheats.Cheat>) {
        val fresh = added.filter { a -> cheats.none { it.name == a.name } }
        cheats.addAll(fresh)
        Cheats.save(f, cheats)
        toast(if (fresh.isEmpty()) L.t("이미 다 있어요") else L.f("{0}개 더했어요", fresh.size))
        draw()
    }

    private fun remove() {
        val f = file ?: return
        val names = cheats.map { it.name.ifEmpty { L.t("(이름 없음)") } }.toTypedArray()
        val pick = BooleanArray(names.size)
        AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(L.t("지울 치트 고르기"))
            .setMultiChoiceItems(names, pick) { _, i, on -> pick[i] = on }
            .setNegativeButton(L.t("취소"), null)
            .setPositiveButton(L.t("지우기")) { _, _ ->
                val keep = cheats.filterIndexed { i, _ -> !pick[i] }
                if (keep.size == cheats.size) return@setPositiveButton
                Cheats.save(f, keep)
                draw()
            }
            .show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val f = file ?: return
        if (requestCode != REQ_IMPORT || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        val text = try {
            contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { bytes ->
                try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() } catch (_: Exception) { String(bytes, Charsets.ISO_8859_1) }
            }
        } catch (_: Exception) { null }
        val added = text?.let { Cheats.parse(it) } ?: emptyList()
        if (added.isEmpty()) { toast(L.t("치트를 찾지 못했어요")); return }
        merge(f, added)
    }
}
