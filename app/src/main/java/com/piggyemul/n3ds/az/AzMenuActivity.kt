package com.piggyemul.n3ds.az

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
        private const val REQ_SLOT = 1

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
            else -> root()
        }
    }

    private fun root() {
        page("게임 메뉴", gameName)
        // 리컴파일 메뉴처럼: 한 번 누르면 안내, 한 번 더 누르면 끝내기, 다른 줄로 옮기면 취소
        quitArmed = false
        row("게임 끝내기", null, { if (quitArmed) "한 번 더 누르면 끝나요" else "" }) {
            if (quitArmed) done(QUIT) else quitArmed = true
        }.setOnFocusChangeListener { _, has -> if (!has && quitArmed) { quitArmed = false; refreshAll() } }
        row("계속하기") { finish() }
        row("재시작", "게임을 처음부터 다시 켜요. 저장 안 한 진행은 사라져요") { done(RESET) }
        category("상태 저장", "지금 장면을 슬롯 ${AzActivity.SLOTS}개 중 하나에 저장") { openSlots(SAVE) }
        category("상태 불러오기", "저장한 장면으로 돌아가기") { openSlots(LOAD) }
        section("설정 · 이 게임만")
        for ((info, perGame) in SettingsActivity.CATEGORIES) {
            if (!perGame || game.isEmpty()) continue
            category(info.second, info.third) { SettingsActivity.open(this, info.first, game, gameName) }
        }
        if (game.isNotEmpty()) category("치트", "켜고 끄기, 코드 추가 · 메뉴를 닫으면 적용") { com.piggyemul.n3ds.cheats.CheatsActivity.open(this, game, gameName) }
        note("화면·소리·속도는 메뉴를 닫으면 바로 적용돼요. 그래픽 백엔드·드라이버·New 3DS·지역·언어는 다음 실행부터예요.")
        section("게임")
        row("리컴파일하기", "게임을 끝내고 리컴파일 모드로 바꿔요") { done(RECOMPILE) }
    }

    private fun openSlots(page: String) {
        if (page == LOAD && !intent.getBooleanExtra("canLoad", true)) {
            Toast.makeText(this, "게임이 다 켜진 뒤에 불러올 수 있어요", Toast.LENGTH_SHORT).show()
            return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(intent).putExtra("page", page), REQ_SLOT)
    }

    private fun slots(page: String) {
        val save = page == SAVE
        page(if (save) "상태 저장" else "상태 불러오기", gameName)
        val times = AzNative.saveStateTimes(AzActivity.SLOTS)
        val fmt = java.text.SimpleDateFormat("M/d HH:mm", java.util.Locale.KOREA)
        for (i in 0 until AzActivity.SLOTS) {
            val empty = times.getOrElse(i) { 0L } == 0L
            val label = if (empty) "비어 있음" else fmt.format(java.util.Date(times[i] * 1000))
            row("슬롯 ${i + 1}", null, { label }) {
                if (!save && empty) {
                    Toast.makeText(this, "슬롯 ${i + 1}은 비어 있어요", Toast.LENGTH_SHORT).show()
                } else {
                    done(page, i + 1)
                }
            }
        }
    }

    private fun done(action: String, slot: Int = 0) {
        setResult(Activity.RESULT_OK, Intent().putExtra("action", action).putExtra("slot", slot))
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SLOT && resultCode == Activity.RESULT_OK && data != null) {
            setResult(Activity.RESULT_OK, data)
            finish()
        }
    }
}
