package com.piggyemul.n3ds

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.widget.EditText

/**
 * 처음 켤 때 나오는 설정 마법사(도움말 겸). 한 단계에 한 주제만, 언제든 건너뛸 수 있다.
 * 단계: 환영 → 국가·언어·이름 → 화면 → 그래픽 → 롬 폴더.
 * 고른 값은 앱 설정(모든 게임 공통)에 그대로 저장되고, 나중에 설정 › 업데이트·정보에서 다시 열 수 있다.
 */
class SetupActivity : RowsActivity() {
    private var step = 0
    private val steps = 5

    companion object {
        private const val DONE_KEY = "setupDone"

        fun needed(context: Context) = !Library.global(context, DONE_KEY, false)

        fun open(context: Context) = context.startActivity(Intent(context, SetupActivity::class.java))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        step = state?.getInt("step") ?: 0
        show()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("step", step)
    }

    private fun dualScreen(): Boolean =
        (getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).isNotEmpty()

    private fun show() {
        val name = getString(R.string.app_name)
        when (step) {
            0 -> {
                page("$name 에 오신 걸 환영해요", "처음 설정 ${step + 1}/$steps")
                note("몇 가지만 정하면 바로 게임을 할 수 있어요. 모르면 그냥 \"다음\"을 누르세요. 기본값으로도 잘 돌아가요.")
                note("게임은 기본으로 \"일반 실행\"으로 켜져요. 느린 게임만 게임 목록에서 Y(또는 길게 누르기) › 게임별 설정에서 \"리컴파일 실행\"으로 바꾸면 더 빨라질 수 있어요. 리컴파일은 처음 한 번 시간이 걸려요.")
                note("정한 값은 나중에 언제든 설정에서 바꿀 수 있어요.")
                nav(back = false)
            }
            1 -> {
                page("국가·언어·이름", "처음 설정 ${step + 1}/$steps")
                note("게임 안에서 쓰는 본체 설정이에요. 게임이 지원하지 않는 값이면 게임이 알아서 맞춰요.")
                choice(Options.REGION)
                choice(Options.LANGUAGE)
                row("사용자 이름", "게임에 보이는 본체 이름이에요(최대 10자).", { Options.name(this) }) { editName() }
                nav()
            }
            2 -> {
                page("화면", "처음 설정 ${step + 1}/$steps")
                if (dualScreen()) note("이 기기는 화면이 둘이라 3DS 위·아래 화면이 기기의 두 화면에 따로 나와요. 아래 \"화면 배치\"는 화면이 하나일 때만 써요.")
                else note("이 기기는 화면이 하나라 3DS의 두 화면을 한 화면에 나눠 보여 줘요. 보기 편한 배치를 고르세요.")
                choice(Options.LAYOUT)
                choice(Options.RESOLUTION)
                note("해상도 배수: 1배는 3DS 원래 해상도예요. 저사양 기기는 1~2배, 성능이 좋은 기기는 3배 이상을 권해요. 게임이 느리면 낮추세요.")
                nav()
            }
            3 -> {
                page("그래픽", "처음 설정 ${step + 1}/$steps")
                choice(Options.RENDERER)
                note("Vulkan이 대부분 더 빨라요. 화면이 깨지거나 게임이 안 켜지면 OpenGL ES로 바꿔 보세요.")
                row("GPU 드라이버", "모르면 \"기기 기본\"을 두세요.", { driverName(Options.driver(this, null)) }) { pickDriver() }
                note("기기 기본: 기기에 들어 있는 드라이버예요. 어느 기기에서나 무난해요.\nMesa Turnip(내장): Adreno GPU용 오픈소스 드라이버예요. 기기 기본에서 화면이 깨지거나 느릴 때 시도해 보세요. Adreno가 아닌 기기에서는 쓸 수 없어요.")
                nav()
            }
            else -> {
                page("롬 폴더", "처음 설정 ${step + 1}/$steps")
                note("3DS 게임 파일(.3ds .cci .cxi .cia)이 든 폴더를 고르세요. 폴더는 나중에 더 추가할 수 있어요.")
                row("롬 폴더 고르기", null, { Library.romFolders(this).size.let { if (it == 0) "없음" else "${it}개" } }) {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1)
                }
                nav(last = true)
            }
        }
    }

    /** 이전 / 다음(또는 시작하기) / 건너뛰기 줄. */
    private fun nav(back: Boolean = true, last: Boolean = false) {
        section("")
        row(if (last) "시작하기" else "다음") { if (last) finishSetup() else go(step + 1) }
        if (back) row("이전") { go(step - 1) }
        if (!last) row("건너뛰기", "나머지는 기본값으로 두고 바로 시작해요.") { finishSetup() }
    }

    private fun go(to: Int) {
        step = to.coerceIn(0, steps - 1)
        show()
    }

    private fun finishSetup() {
        Library.setGlobal(this, DONE_KEY, true)
        finish()
    }

    /** 값 줄: 누르면 목록에서 고른다(앱 설정 공통 값). */
    private fun choice(opt: Options.Opt) {
        row(opt.label, opt.help, { Options.label(opt, Options.global(this, opt)) }) {
            val current = opt.choices.indexOfFirst { it.value == Options.global(this, opt) }
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(opt.label)
                .setSingleChoiceItems(opt.choices.map { it.label }.toTypedArray(), current) { d, i ->
                    Options.setGlobal(this, opt, opt.choices[i].value)
                    d.dismiss()
                    refreshAll()
                }
                .setNegativeButton("취소", null)
                .show()
        }
    }

    private fun driverName(id: String): String {
        if (id == "system" || id.isEmpty()) return "기기 기본"
        return Drivers.list(this).firstOrNull { it.id == id }?.name ?: "기기 기본"
    }

    private fun pickDriver() {
        try { Drivers.ensureBundled(this) } catch (_: Exception) {}
        val ids = listOf("system") + Drivers.list(this).map { it.id }
        val labels = ids.map { driverName(it) }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("GPU 드라이버")
            .setSingleChoiceItems(labels, ids.indexOf(Options.driver(this, null)).coerceAtLeast(0)) { d, i ->
                Options.setDriver(this, null, ids[i])
                d.dismiss()
                refreshAll()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun editName() {
        val input = EditText(this).apply { setText(Options.name(this@SetupActivity)); setSingleLine() }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("사용자 이름")
            .setView(input)
            .setPositiveButton("저장") { _, _ -> Options.setName(this, input.text.toString().trim().ifEmpty { Options.NAME_DEFAULT }); refreshAll() }
            .setNegativeButton("취소", null)
            .show()
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val tree = data?.data
        if (request == 1 && result == RESULT_OK && tree != null) {
            Library.addRomFolder(this, tree)
            refreshAll()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (step > 0) go(step - 1) else super.onBackPressed()
    }
}
