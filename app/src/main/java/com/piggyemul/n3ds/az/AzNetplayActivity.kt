package com.piggyemul.n3ds.az

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.piggyemul.n3ds.Options
import com.piggyemul.n3ds.RowsActivity
import com.piggyemul.n3ds.Ui
import com.piggyemul.n3ds.netplay.Netplay

/**
 * 게임 중 메뉴 › 와이파이 통신. 방 만들기 / 같은 와이파이에서 찾기 / 주소로 참가 / 방 상태.
 * 방에 들어간 뒤 게임 안에서 "로컬 통신(무선 통신)"을 고르면 같이 할 수 있다.
 */
class AzNetplayActivity : RowsActivity() {
    private var game = ""
    private var gameName = ""
    private var found: List<Netplay.Found> = emptyList()
    private var scanning = false
    private var busy = false
    @Volatile private var alive = true

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = intent.getStringExtra("game") ?: ""
        gameName = intent.getStringExtra("gameName") ?: ""
        Netplay.attach(this)
        draw()
        if (Netplay.state() == 0) scan()
    }

    override fun onDestroy() { alive = false; super.onDestroy() }

    private fun nickname() = Options.name(this)

    private fun draw() {
        val state = Netplay.state()
        page("와이파이 통신", gameName)
        if (state == 0) {
            note("방에 들어간 뒤 게임에서 로컬 통신(무선 통신)을 고르면 같이 할 수 있어요. 리컴파일 실행·Azahar로 하는 친구와도 같은 방에 들어갈 수 있어요.")
            section("같은 와이파이의 방")
            if (found.isEmpty()) note(if (scanning) "찾는 중…" else "찾은 방이 없어요.")
            for (f in found) {
                row(f.name, "${f.game} · ${f.players}명${if (f.locked) " · 비밀번호" else ""}", { "${f.address}:${f.port}" }) {
                    if (f.locked) ask("비밀번호", "", password = true) { join(f.address, f.port, it) } else join(f.address, f.port, "")
                }
            }
            row("다시 찾기", null) { scan() }
            section("방")
            row("방 만들기", "이 기기에 방을 열어요. 방장은 와이파이에 연결돼 있어야 해요.") { create() }
            row("주소로 참가", "인터넷 친구 방: 공인 IP:포트를 넣어요") { joinByAddress() }
            note("인터넷으로 방을 열면 공유기 포트를 자동으로 열어 봐요(UPnP). 안 되면 공유기 설정에서 포트포워드나 DMZ로 열어야 해요. 중계 서버는 없어요.")
            return
        }
        section(if (state == 3) "내가 연 방" else "참가 중인 방")
        if (state == 3) {
            row("방 이름", null, { Netplay.roomName }) {}
            row("같은 와이파이 주소", "같은 와이파이 친구는 방 찾기에 자동으로 보여요", { "${Netplay.localIp ?: "?"}:${Netplay.roomPort}" }) {}
            row("인터넷 주소", "인터넷 친구에게 알려 줄 주소", { Netplay.publicIp?.let { "$it:${Netplay.roomPort}" } ?: "알 수 없음" }) {}
            if (Netplay.hasPassword) row("비밀번호", null, { "있음" }) {}
            note(Netplay.upnpNote)
        } else if (Netplay.joinedAddress.isNotEmpty()) {
            row("방 주소", null, { Netplay.joinedAddress }) {}
        }
        section("사람들")
        for ((nick, playing) in Netplay.members()) row(nick, playing.ifEmpty { null }) {}
        row("새로 고침", null) { draw() }
        section("나가기")
        row(if (state == 3) "방 닫기" else "방 나가기", if (state == 3) "들어온 사람들도 모두 나가게 돼요" else null) {
            work("나가는 중…") { Netplay.leave(); 0 }
        }
    }

    private fun scan() {
        if (scanning) return
        scanning = true
        draw()
        Thread {
            val list = Netplay.scan(this, 3000)
            runOnUiThread {
                scanning = false
                if (!alive) return@runOnUiThread
                found = list
                if (Netplay.state() == 0) draw()
            }
        }.start()
    }

    /** 오래 걸리는 일은 백그라운드에서, 끝나면 결과 안내 + 다시 그리기 */
    private fun work(wait: String, job: () -> Int) {
        if (busy) return
        busy = true
        Toast.makeText(this, wait, Toast.LENGTH_SHORT).show()
        Thread {
            val code = try { job() } catch (_: Throwable) { 1 }
            runOnUiThread {
                busy = false
                if (!alive) return@runOnUiThread
                if (code != 0) {
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setMessage(Netplay.message(code)).setPositiveButton("확인", null).show()
                }
                draw()
            }
        }.start()
    }

    private fun join(address: String, port: Int, password: String) =
        work("방에 들어가는 중…") { Netplay.join(this, address, port, nickname(), password) }

    private fun joinByAddress() {
        val addr = field("주소 (예: 123.45.67.89:24872)", false)
        val pass = field("비밀번호 (없으면 비워 두기)", true)
        dialog("주소로 참가", addr, pass) {
            val text = addr.text.toString().trim()
            val host = text.substringBeforeLast(':').ifEmpty { text }.trim()
            val port = if (text.contains(':')) text.substringAfterLast(':').toIntOrNull() ?: Netplay.PORT else Netplay.PORT
            if (host.isEmpty()) return@dialog
            join(host, port, pass.text.toString())
        }
    }

    private fun create() {
        if (!Netplay.onWifi(this)) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("방 만들기는 와이파이에 연결해야 해요. 모바일 데이터로는 다른 사람이 들어올 수 없어요.")
                .setPositiveButton("확인", null).show()
            return
        }
        val name = field("방 이름", false).apply { setText("${nickname()}의 방") }
        val pass = field("비밀번호 (없으면 비워 두기)", true)
        val max = field("최대 인원 (2~8)", false).apply { setText("4"); inputType = InputType.TYPE_CLASS_NUMBER }
        val port = field("포트", false).apply { setText(Netplay.PORT.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        dialog("방 만들기", name, pass, max, port) {
            val n = name.text.toString().trim().ifEmpty { "${nickname()}의 방" }.take(20).padEnd(3, ' ')
            val m = (max.text.toString().toIntOrNull() ?: 4).coerceIn(2, 8)
            val p = (port.text.toString().toIntOrNull() ?: Netplay.PORT).coerceIn(1024, 65535)
            val gameId = game.toLongOrNull(16) ?: 0L
            work("방을 여는 중… (공유기 포트 열기 포함, 몇 초 걸려요)") {
                Netplay.create(this, n, pass.text.toString(), m, p, nickname(), gameName, gameId)
            }
        }
    }

    private fun field(hint: String, password: Boolean) = EditText(this).apply {
        this.hint = hint
        setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED)
        isSingleLine = true
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_CLASS_TEXT
    }

    private fun dialog(title: String, vararg fields: EditText, ok: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(this@AzNetplayActivity, 16); setPadding(p, p / 2, p, 0)
            for (f in fields) addView(f)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setView(box)
            .setNegativeButton("취소", null)
            .setPositiveButton("확인") { _, _ -> ok() }
            .show()
    }

    private fun ask(title: String, initial: String, password: Boolean, ok: (String) -> Unit) {
        val f = field(title, password).apply { setText(initial) }
        dialog(title, f) { ok(f.text.toString()) }
    }
}
