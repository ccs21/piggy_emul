package com.piggyemul.n3ds.az

import com.piggyemul.n3ds.L

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.piggyemul.n3ds.RowsActivity
import com.piggyemul.n3ds.SettingsActivity

/**
 * 일반 실행 게임 중 메뉴: 앱 설정과 같은 모양(카테고리 → 하위 메뉴).
 * 맨 위 상태 저장·불러오기(슬롯은 하위 메뉴로 묶음), 이어서 이 게임 설정 카테고리, 리컴파일·끝내기.
 * 고른 동작은 결과(action, slot)로 AzActivity에 돌려준다. 게임과 같은 프로세스(:az).
 */
class AzMenuActivity : RowsActivity() {
    /** 끝내기를 한 번 눌러 안내가 나온 상태. 다른 줄로 옮기거나 다른 화면에 다녀오면 취소. */
    private var quitArmed = false

    override fun onPause() {
        super.onPause()
        if (quitArmed) { quitArmed = false; refreshAll() }
    }
    private lateinit var game: String
    private var gameName: String = ""

    companion object {
        const val SAVE = "save"
        const val LOAD = "load"
        const val QUIT = "quit"
        const val RECOMPILE = "recompile"
        const val RESET = "reset"
        const val AMIIBO = "amiibo"
        const val AMIIBO_OFF = "amiiboOff"
        private const val REQ_SLOT = 1
        private const val REQ_AMIIBO_FILE = 2

        fun intent(context: Context, game: String?, gameName: String?, canLoad: Boolean) =
            Intent(context, AzMenuActivity::class.java)
                .putExtra("game", game).putExtra("gameName", gameName).putExtra("canLoad", canLoad)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = intent.getStringExtra("game") ?: ""
        gameName = intent.getStringExtra("gameName") ?: ""
        when (intent.getStringExtra("page")) {
            SAVE -> slots(SAVE)
            LOAD -> slots(LOAD)
            AMIIBO -> amiibo()
            else -> root()
        }
    }

    private fun root() {
        page(L.t("게임 메뉴"), gameName)
        // 리컴파일 메뉴처럼: 한 번 누르면 안내, 한 번 더 누르면 끝내기, 다른 줄로 옮기면 취소
        quitArmed = false
        row(L.t("게임 끝내기"), null, { if (quitArmed) L.t("한 번 더 누르면 끝나요") else "" }) {
            if (quitArmed) done(QUIT) else quitArmed = true
        }.setOnFocusChangeListener { _, has -> if (!has && quitArmed) { quitArmed = false; refreshAll() } }
        row(L.t("계속하기")) { finish() }
        row(L.t("재시작"), L.t("게임을 처음부터 다시 켜요. 저장 안 한 진행은 사라져요")) { done(RESET) }
        category(L.t("상태 저장"), L.f("지금 장면을 슬롯 {0}개 중 하나에 저장", AzActivity.SLOTS)) { openSlots(SAVE) }
        category(L.t("상태 불러오기"), L.t("저장한 장면으로 돌아가기")) { openSlots(LOAD) }
        section(L.t("설정 · 이 게임만"))
        for ((info, perGame) in SettingsActivity.CATEGORIES) {
            if (!perGame || game.isEmpty()) continue
            category(info.second, info.third) { SettingsActivity.open(this, info.first, game, gameName) }
        }
        category(L.t("와이파이 통신"), if (com.piggyemul.n3ds.netplay.Netplay.state() != 0) L.t("방에 있어요 · 사람들, 나가기") else L.t("방 만들기, 같은 와이파이 방 찾기, 주소로 참가")) {
            startActivity(Intent(this, AzNetplayActivity::class.java).putExtra("game", game).putExtra("gameName", gameName))
        }
        category("amiibo", L.t("amiibo를 리더에 올리기 · 게임이 amiibo를 찾을 때")) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(intent).putExtra("page", AMIIBO), REQ_SLOT)
        }
        if (game.isNotEmpty()) category(L.t("치트"), L.t("켜고 끄기, 코드 추가 · 메뉴를 닫으면 적용")) { com.piggyemul.n3ds.cheats.CheatsActivity.open(this, game, gameName) }
        note(L.t("화면·소리·속도는 메뉴를 닫으면 바로 적용돼요. 그래픽 백엔드·드라이버·New 3DS·지역·언어는 다음 실행부터예요."))
        section(L.t("게임"))
        row(L.t("리컴파일하기"), L.t("게임을 끝내고 리컴파일 모드로 바꿔요")) { done(RECOMPILE) }
    }

    private fun openSlots(page: String) {
        if (page == LOAD && !intent.getBooleanExtra("canLoad", true)) {
            Toast.makeText(this, L.t("게임이 다 켜진 뒤에 불러올 수 있어요"), Toast.LENGTH_SHORT).show()
            return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(intent).putExtra("page", page), REQ_SLOT)
    }

    private fun slots(page: String) {
        val save = page == SAVE
        page(if (save) L.t("상태 저장") else L.t("상태 불러오기"), gameName)
        val times = AzNative.saveStateTimes(AzActivity.SLOTS)
        val fmt = java.text.SimpleDateFormat("M/d HH:mm", java.util.Locale.KOREA)
        for (i in 0 until AzActivity.SLOTS) {
            val empty = times.getOrElse(i) { 0L } == 0L
            val label = if (empty) L.t("비어 있음") else fmt.format(java.util.Date(times[i] * 1000))
            row(L.f("슬롯 {0}", i + 1), null, { label }) {
                if (!save && empty) {
                    Toast.makeText(this, L.f("슬롯 {0}은 비어 있어요", i + 1), Toast.LENGTH_SHORT).show()
                } else {
                    done(page, i + 1)
                }
            }
        }
    }

    /** amiibo 목록(두 모드 공통 폴더). 고르면 게임으로 돌아가 리더에 올린다. */
    private fun amiibo() {
        page("amiibo", L.t("게임이 amiibo를 읽으라고 할 때 골라요"))
        val list = com.piggyemul.n3ds.amiibo.Amiibo.list(this)
        if (list.isEmpty()) note(L.t("amiibo가 없어요. 아래 '파일에서 추가'로 amiibo 덤프(.bin)를 넣으세요. 리컴파일 실행과 같은 목록을 써요."))
        for (f in list) row(com.piggyemul.n3ds.amiibo.Amiibo.label(f)) {
            setResult(Activity.RESULT_OK, Intent().putExtra("action", AMIIBO).putExtra("path", f.absolutePath))
            finish()
        }
        section(L.t("관리"))
        row(L.t("파일에서 추가"), L.t("amiibo 덤프 파일(.bin)을 골라 목록에 넣어요")) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_AMIIBO_FILE)
        }
        row(L.t("amiibo 내리기"), L.t("리더에서 amiibo를 치워요")) { done(AMIIBO_OFF) }
    }

    private fun done(action: String, slot: Int = 0) {
        setResult(Activity.RESULT_OK, Intent().putExtra("action", action).putExtra("slot", slot))
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_AMIIBO_FILE) {
            val uri = data?.data
            if (resultCode == Activity.RESULT_OK && uri != null) {
                val f = com.piggyemul.n3ds.amiibo.Amiibo.import(this, uri)
                Toast.makeText(this, if (f == null) L.t("amiibo 덤프 파일이 아니에요") else L.t("추가했어요: ") + com.piggyemul.n3ds.amiibo.Amiibo.label(f), Toast.LENGTH_SHORT).show()
                amiibo()
            }
            return
        }
        if (requestCode == REQ_SLOT && resultCode == Activity.RESULT_OK && data != null) {
            setResult(Activity.RESULT_OK, data)
            finish()
        }
    }
}
