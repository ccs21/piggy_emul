package com.piggyemul.n3ds

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.EditText

/**
 * 처음 켤 때 나오는 설정 마법사(도움말 겸). 한 단계에 한 주제만, 언제든 건너뛸 수 있다.
 * 단계: 환영 → 국가·언어·이름 → 화면 배치 → 해상도·그래픽 백엔드 → GPU 드라이버 → 롬 폴더 → 리컴파일 안내 4쪽(그림은 앱 화면을 예시 데이터로 그린 것).
 * 고른 값은 앱 설정(모든 게임 공통)에 그대로 저장되고, 나중에 설정 › 업데이트·정보에서 다시 열 수 있다.
 */
class SetupActivity : RowsActivity() {
    private var step = 0
    private val steps = 11

    /** 마법사를 예전에 끝낸 사용자에게 권한 단계만 보여 줄 때. */
    private var permsOnly = false

    companion object {
        private const val DONE_KEY = "setupDone"

        fun needed(context: Context) = !Library.global(context, DONE_KEY, false)

        fun open(context: Context) = context.startActivity(Intent(context, SetupActivity::class.java))

        fun permissionsNeeded(context: Context) = !Permissions.shown(context)

        fun openPermissions(context: Context) =
            context.startActivity(Intent(context, SetupActivity::class.java).putExtra("permsOnly", true))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        permsOnly = intent.getBooleanExtra("permsOnly", false)
        // 처음 설정에서만, 고른 적이 없을 때 내장 드라이버를 골라 둔다
        if (!permsOnly && needed(this) && Drivers.suitsBundled() && !Options.driverChosen(this)) Options.setDriver(this, null, Drivers.BUNDLED)
        step = if (permsOnly) 1 else state?.getInt("step") ?: 0
        show()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("step", step)
    }

    private fun dualScreen(): Boolean = LayoutPreview.dualScreen(this)

    private fun show() {
        val name = getString(R.string.app_name)
        when (step) {
            0 -> {
                page(L.f("{0} 에 오신 걸 환영해요", name), L.f("처음 설정 {0}/{1}", step + 1, steps))
                note(L.t("몇 가지만 정하면 바로 게임을 할 수 있어요. 모르면 그냥 \"다음\"을 누르세요. 기본값으로도 잘 돌아가요."))
                note(L.t("정한 값은 나중에 언제든 설정에서 바꿀 수 있어요."))
                row("앱 언어 · Language · 言語", null, { L.label(this) }) { L.pick(this) }
                nav(back = false)
            }
            1 -> {
                page(L.t("권한"), if (permsOnly) L.t("새 기능에 필요한 권한") else L.f("처음 설정 {0}/{1}", step + 1, steps))
                note(L.t("게임하다가 중간에 권한 창이 뜨지 않게 지금 한 번에 받아 둘게요. \"모두 허용하기\"를 누르고 나오는 창에서 허용하세요."))
                row(L.t("모두 허용하기"), L.t("허용 안 된 것만 차례로 물어봐요.")) { Permissions.askAll(this) }
                Permissions.rows(this) { label, help, granted, ask -> row(label, help, { if (granted()) L.t("허용됨") else L.t("허용 안 됨") }) { ask() } }
                note(L.t("권한은 쓰는 순간에만 써요. 예를 들어 마이크는 게임이 마이크를 쓸 때만 켜지고, 그 외엔 꺼져 있어요."))
                if (permsOnly) {
                    barButton(L.t("다음"), primary = true) { Permissions.markShown(this); finish() }
                } else nav()
            }
            2 -> {
                page(L.t("국가·언어·이름"), L.f("처음 설정 {0}/{1}", step + 1, steps))
                note(L.t("게임 안에서 쓰는 본체 설정이에요. 게임이 지원하지 않는 값이면 게임이 알아서 맞춰요."))
                choice(Options.REGION)
                choice(Options.LANGUAGE)
                row(L.t("사용자 이름"), L.t("게임에 보이는 본체 이름이에요(최대 10자)."), { Options.name(this) }) { editName() }
                nav()
            }
            3 -> {
                page(L.t("화면 배치"), L.f("처음 설정 {0}/{1}", step + 1, steps))
                screenLayout()
                nav()
            }
            4 -> {
                page(L.t("해상도·그래픽 백엔드"), L.f("처음 설정 {0}/{1}", step + 1, steps))
                choice(Options.RESOLUTION)
                note(L.t("해상도 배수: 3DS 원래 해상도의 몇 배로 그릴지예요. 저사양 기기는 1.5~2배, 성능이 좋은 기기는 3배 이상을 권해요. 게임이 느리면 낮추세요."))
                choice(Options.RENDERER)
                note(L.t("그래픽 백엔드: 어느 쪽이 빠른지는 기기와 게임마다 달라요. 게임이 느리거나 끊기거나 화면이 깨지면 다른 쪽으로 바꿔 보세요. 게임별 설정에서 게임마다 따로 정할 수도 있어요."))
                nav()
            }
            5 -> {
                page(L.t("GPU 드라이버"), L.f("처음 설정 {0}/{1}", step + 1, steps))
                try { Drivers.ensureBundled(this) } catch (_: Exception) {}
                val bundled = Drivers.list(this).firstOrNull { it.id == Drivers.BUNDLED }?.name
                if (bundled != null) {
                    note(L.f("{0}: 레트로이드 포켓 듀오 라이트는 이 드라이버를 선택하세요.", bundled))
                    note(L.t("이외의 기기는 기기에 맞는 커스텀 드라이버를 설치하거나 기기 기본 드라이버를 이용하세요."))
                } else note(L.t("기기에 맞는 커스텀 드라이버를 설치하거나 기기 기본 드라이버를 이용하세요."))
                row(L.t("GPU 드라이버"), null, { driverName(Options.driver(this, null)) }) { pickDriver() }
                row(L.t("드라이버 설치"), L.t("미리 받아 둔 드라이버 zip 파일을 고르면 설치하고 바로 선택해요.")) {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2)
                }
                note(L.t("GPU 드라이버는 그래픽 백엔드가 Vulkan일 때 쓰여요."))
                nav()
            }
            6 -> {
                page(L.t("롬 폴더"), L.f("처음 설정 {0}/{1}", step + 1, steps))
                note(L.t("3DS 게임 파일(.3ds .cci .cxi .cia)이 든 폴더를 고르세요. 폴더는 나중에 더 추가할 수 있어요."))
                note(L.t("고르고 나면 이어서 리컴파일 실행 안내가 나와요."))
                row(L.t("롬 폴더 고르기"), null, { Library.romFolders(this).size.let { if (it == 0) L.t("없음") else L.f("{0}개", it) } }) {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1)
                }
                nav()
            }
            7 -> {
                page(L.t("리컴파일 실행이 뭐예요?"), L.f("리컴파일 안내 1/4 · 처음 설정 {0}/{1}", step + 1, steps))
                note(L.t("게임은 기본으로 \"일반 실행\"으로 켜져요. 고르면 바로 시작되고, 대부분의 게임은 이걸로 충분해요."))
                note(L.t("\"리컴파일 실행\"은 게임 코드를 이 기기에 맞게 미리 번역해 두는 방식이에요. 일반 실행에서 느리거나 소리가 늘어지는 게임이 훨씬 빨라질 수 있어요."))
                note(L.t("잘 돌아가는 게임은 바꿀 필요가 없어요. 느린 게임만 골라서 쓰세요."))
                illustration { card(L.t("일반 실행"), Ui.MUTED) }
                caption(L.t("게임 카드 아래 표시로 지금 어느 방식인지 알 수 있어요."))
                nav()
            }
            8 -> {
                page(L.t("리컴파일 켜는 방법"), L.f("리컴파일 안내 2/4 · 처음 설정 {0}/{1}", step + 1, steps))
                note(L.t("① 게임 목록에서 게임을 고르고 Y를 누르세요. 터치라면 게임을 길게 누르세요. 그 게임의 설정이 열려요."))
                illustration { card(L.t("일반 실행"), Ui.MUTED, highlight = true) }
                note(L.t("② 맨 위 \"실행 모드\"를 한 번 누르면 \"리컴파일 실행\"으로 바뀌어요."))
                illustration { settingRow(L.t("실행 모드"), L.t("공통 설정 따름 (일반 실행)")) }
                caption(L.t("↓ 한 번 누르면"))
                illustration { settingRow(L.t("실행 모드"), L.t("리컴파일 실행"), highlight = true) }
                note(L.t("③ 목록으로 돌아오면 카드 표시가 바뀌어요. 이제 게임을 켜면 리컴파일이 시작돼요."))
                illustration { card(L.t("리컴파일: 첫 실행 때"), Ui.ACCENT) }
                nav()
            }
            9 -> {
                page(L.t("처음 한 번은 오래 걸려요"), L.f("리컴파일 안내 3/4 · 처음 설정 {0}/{1}", step + 1, steps))
                note(L.t("리컴파일은 게임마다 처음 한 번만 해요. 기기와 게임에 따라 수십 분 이상 걸릴 수 있어요. 충전기를 꽂고 하는 걸 권해요."))
                note(L.t("리컴파일 실행으로 바꾼 게임을 처음 켜면 고르는 화면이 나와요."))
                illustration { button(L.t("리컴파일하기 (끝나면 바로 게임 시작)"), highlight = true) }
                illustration { button(L.t("이번엔 일반 실행으로 하기")) }
                note(L.t("\"리컴파일하기\"를 고르면 진행 막대로 얼마나 됐는지 보여 주고, 끝나면 바로 게임이 켜져요."))
                note(L.t("다 끝나면 카드 표시가 \"리컴파일 완료\"로 바뀌고, 그다음부터는 바로 빠르게 켜져요."))
                illustration { card(L.t("리컴파일 완료"), Ui.GOOD) }
                nav()
            }
            else -> {
                page(L.t("알아 두세요"), L.f("리컴파일 안내 4/4 · 처음 설정 {0}/{1}", step + 1, steps))
                note(L.t("• 게임 안 저장(세이브)은 두 방식이 같이 써요. 일반 실행으로 하던 게임을 리컴파일로 이어서 할 수 있어요."))
                note(L.t("• 상태 저장(세이브스테이트)은 방식마다 따로예요. 일반 실행에서 만든 상태 저장은 리컴파일 실행에서 불러올 수 없어요."))
                note(L.t("• 리컴파일 실행에서 문제가 있으면 같은 곳(게임 설정 › 실행 모드)에서 \"일반 실행\"으로 되돌리면 돼요."))
                note(L.t("• 다 끝낸 게임은 게임 설정 › \"리컴파일 결과 지우기\"로 용량을 비울 수 있어요. 세이브는 남아요."))
                note(L.t("• 게임 중 메뉴는 기기의 뒤로가기(버튼이나 제스처)로 열어요. 컨트롤러가 있으면 FN 또는 L3+R2로도 열려요(설정 › 게임패드 › 단축키에서 바꿀 수 있어요). 리컴파일 실행에서는 화면의 \"메뉴\" 터치 버튼으로도 열 수 있어요. 리컴파일 실행의 설정은 이 메뉴에서 바꿔요."))
                note(L.t("이 안내는 설정 › 업데이트·정보 › \"처음 설정 다시 하기\"에서 다시 볼 수 있어요."))
                nav(last = true)
            }
        }
    }


    /** 화면 배치: 화면이 둘인 기기는 그림 안내만, 하나인 기기는 방향과 배치를 그림을 보며 고른다. */
    private fun screenLayout() {
        if (dualScreen()) {
            note(L.t("이 기기는 화면이 둘이에요. 3DS 위 화면은 상단 화면(메인)에, 아래 화면은 하단 화면(서브)에 나오고, 하단 화면은 터치로 써요. 따로 정할 건 없어요."))
            illustration { LayoutPreview(this).apply { kind = LayoutPreview.Kind.DUAL } }
            return
        }
        note(L.t("3DS는 화면이 두 개예요. 이 기기 한 화면에 두 화면을 어떻게 놓을지 정해요."))
        val orientations = listOf("auto" to L.t("자동(기기 방향 따라)"), "landscape" to L.t("가로"), "portrait" to L.t("세로"))
        row(L.t("기기 방향"), L.t("게임할 때 기기를 어떻게 들지 골라요."), { orientations.first { it.first == Library.orientation(this) }.second }) {
            val cur = orientations.indexOfFirst { it.first == Library.orientation(this) }
            AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                .setTitle(L.t("기기 방향"))
                .setSingleChoiceItems(orientations.map { it.second }.toTypedArray(), cur) { d, i ->
                    Library.prefs(this).edit().putString("orientation", orientations[i].first).apply()
                    d.dismiss()
                    show()
                }
                .setNegativeButton(L.t("취소"), null)
                .show()
        }
        val o = Library.orientation(this)
        if (o != "portrait") {
            choice(Options.LAYOUT, L.t("위아래: 3DS처럼 위·아래로 · 큰 화면 + 작은 화면: 위 화면을 크게, 아래 화면은 옆에 작게 · 좌우: 나란히 · 한 화면씩: 위 화면만 크게"))
            illustration { LayoutPreview(this).also { v -> v.kind = LayoutPreview.Kind.LANDSCAPE; onRefresh { v.layout = Options.global(this, Options.LAYOUT) } } }
        }
        if (o != "landscape") {
            choice(Options.PORTRAIT_LAYOUT)
            illustration { LayoutPreview(this).also { v -> v.kind = LayoutPreview.Kind.PORTRAIT; onRefresh { v.layout = Options.global(this, Options.PORTRAIT_LAYOUT) } } }
        }
    }

    // ── 안내 그림: 앱의 실제 카드·줄 모양을 예시 데이터로 그린 것(눌러도 아무것도 바뀌지 않음) ──

    private fun illustration(build: () -> android.view.View) {
        val v = build()
        v.isFocusable = false
        v.isClickable = false
        list.addView(v, android.widget.LinearLayout.LayoutParams(-1, -2).apply {
            val m = Ui.dp(this@SetupActivity, 6)
            setMargins(Ui.dp(this@SetupActivity, 16), m, Ui.dp(this@SetupActivity, 16), m)
        })
    }

    private fun caption(text: String) {
        list.addView(Ui.text(this, text, Ui.SIZE_HELP, Ui.MUTED).apply { gravity = android.view.Gravity.CENTER })
    }

    private fun frame(v: android.widget.LinearLayout, highlight: Boolean) {
        v.background = if (highlight) Ui.rounded(Ui.CARD, Ui.dp(this, 14).toFloat(), Ui.dp(this, 2), Ui.ACCENT)
        else Ui.rounded(Ui.CARD, Ui.dp(this, 14).toFloat())
        val p = Ui.dp(this, 12)
        v.setPadding(p, p, p, p)
    }

    /** 게임 목록 카드 모양: 돼지 아이콘 + "예시 게임" + 실행 방식 표시. */
    private fun card(chip: String, color: Int, highlight: Boolean = false): android.view.View {
        val ctx = this
        return android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            frame(this, highlight)
            addView(android.widget.ImageView(ctx).apply {
                setImageResource(R.drawable.piggy_mascot)
                background = Ui.rounded(0x33000000, Ui.dp(ctx, 10).toFloat())
            }, android.widget.LinearLayout.LayoutParams(Ui.dp(ctx, 56), Ui.dp(ctx, 56)).apply { marginEnd = Ui.dp(ctx, 12) })
            addView(android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                addView(Ui.text(ctx, L.t("예시 게임"), 18f, Ui.TEXT, bold = true))
                addView(android.widget.LinearLayout(ctx).apply { addView(Ui.chip(ctx, chip, color)) },
                    android.widget.LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dp(ctx, 6) })
            }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            if (highlight) addView(Ui.text(ctx, L.t("Y / 길게 누르기"), Ui.SIZE_HELP, Ui.ACCENT, bold = true))
        }
    }

    /** 버튼 모양(리컴파일 첫 실행 화면). */
    private fun button(label: String, highlight: Boolean = false): android.view.View {
        val ctx = this
        return android.widget.LinearLayout(ctx).apply {
            gravity = android.view.Gravity.CENTER
            frame(this, highlight)
            addView(Ui.text(ctx, label, Ui.SIZE_VALUE, Ui.TEXT, bold = true))
        }
    }

    /** 게임 설정의 값 줄 모양. */
    private fun settingRow(label: String, value: String, highlight: Boolean = false): android.view.View {
        val ctx = this
        return android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            frame(this, highlight)
            addView(Ui.text(ctx, label, Ui.SIZE_LABEL, Ui.TEXT), android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            addView(Ui.text(ctx, value, Ui.SIZE_VALUE, Ui.ACCENT, bold = true))
        }
    }

    /** 이전 / 다음(또는 시작하기) / 건너뛰기 줄. */
    private fun nav(back: Boolean = true, last: Boolean = false) {
        // 글씨가 커져도 늘 보이게 화면 맨 아래에 고정
        if (back) barButton(L.t("이전")) { go(step - 1) }
        if (!last) barButton(L.t("건너뛰기")) { finishSetup() }
        barButton(if (last) L.t("시작하기") else L.t("다음"), primary = true) { if (last) finishSetup() else go(step + 1) }
    }

    private fun go(to: Int) {
        step = to.coerceIn(0, steps - 1)
        show()
    }

    private fun finishSetup() {
        Library.setGlobal(this, DONE_KEY, true)
        Permissions.markShown(this)
        finish()
    }

    /** 값 줄: 누르면 목록에서 고른다(앱 설정 공통 값). */
    private fun choice(opt: Options.Opt, help: String? = opt.help) {
        row(opt.label, help, { Options.label(opt, Options.global(this, opt)) }) {
            val current = opt.choices.indexOfFirst { it.value == Options.global(this, opt) }
            AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                .setTitle(opt.label)
                .setSingleChoiceItems(opt.choices.map { it.label }.toTypedArray(), current) { d, i ->
                    Options.setGlobal(this, opt, opt.choices[i].value)
                    d.dismiss()
                    refreshAll()
                }
                .setNegativeButton(L.t("취소"), null)
                .show()
        }
    }

    private fun driverName(id: String): String {
        if (id == "system" || id.isEmpty()) return L.t("기기 기본")
        return Drivers.list(this).firstOrNull { it.id == id }?.name ?: L.t("기기 기본")
    }

    private fun pickDriver() {
        try { Drivers.ensureBundled(this) } catch (_: Exception) {}
        val ids = listOf("system") + Drivers.list(this).map { it.id }
        val labels = ids.map { driverName(it) }.toTypedArray()
        AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(L.t("GPU 드라이버"))
            .setSingleChoiceItems(labels, ids.indexOf(Options.driver(this, null)).coerceAtLeast(0)) { d, i ->
                Options.setDriver(this, null, ids[i])
                d.dismiss()
                refreshAll()
            }
            .setNegativeButton(L.t("취소"), null)
            .show()
    }

    private fun editName() {
        val input = EditText(this).apply { setText(Options.name(this@SetupActivity)); setSingleLine(); setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED) }
        AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(L.t("사용자 이름"))
            .setView(input)
            .setPositiveButton(L.t("저장")) { _, _ -> Options.setName(this, input.text.toString().trim().ifEmpty { Options.NAME_DEFAULT }); refreshAll() }
            .setNegativeButton(L.t("취소"), null)
            .show()
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val tree = data?.data
        if (request == 1 && result == RESULT_OK && tree != null) {
            Library.addRomFolder(this, tree)
            refreshAll()
        }
        // 드라이버 설치: 성공하면 바로 그 드라이버를 고른다. 실패하면 이유를 알리고 고른 값은 그대로.
        if (request == 2 && result == RESULT_OK && tree != null) {
            val id = try { Drivers.import(this, tree) } catch (_: Exception) { null }
            if (id != null) {
                Options.setDriver(this, null, id)
                android.widget.Toast.makeText(this, L.t("설치하고 선택했어요"), android.widget.Toast.LENGTH_SHORT).show()
            } else {
                AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                    .setTitle(L.t("드라이버를 설치하지 못했어요"))
                    .setMessage(L.t("드라이버 zip 파일이 아닌 것 같아요. zip 안에 meta.json과 드라이버 .so 파일이 있어야 해요. 고른 드라이버는 그대로예요."))
                    .setPositiveButton(L.t("확인"), null)
                    .show()
            }
            refreshAll()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onResume() {
        super.onResume()
        Permissions.next(this)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshAll()
        if (requestCode == Permissions.REQUEST) Permissions.next(this)
    }

    override fun onBackPressed() {
        // 권한만 보는 화면(기존 사용자)에서 뒤로 가기 = "다음"과 같음. 처음 설정 첫 화면으로 가지 않게.
        if (permsOnly) { Permissions.markShown(this); finish(); return }
        if (step > 0) go(step - 1) else super.onBackPressed()
    }
}
