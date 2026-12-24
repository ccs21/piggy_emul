package com.piggyemul.n3ds

import android.os.Bundle
import android.widget.Toast

/** 게임별 설정. 값은 이 게임에만 저장되고, "전역 따름"이면 설정 화면의 값을 쓴다. */
class GameSettingsActivity : RowsActivity() {
    private lateinit var rom: Rom

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val uri = intent.data ?: return finish()
        rom = Rom.read(this, uri, intent.getStringExtra("name"))
        page(rom.displayName, rom.titleId ?: rom.fileName)

        section(L.t("리컴파일"))
        row(L.t("실행 모드"), L.t("리컴파일 실행: 처음 한 번 이 기기에서 리컴파일하고, 이후 빠르게 실행.\n일반 실행: 리컴파일 없이 JIT 엔진으로 바로 실행."), { modeLabel() }) {
            // 전역 따름 → 리컴파일 → 일반 → 전역 따름
            val next: Boolean? = when {
                !Library.hasOwn(this, rom, "recompile") -> true
                Library.recompile(this, rom) -> false
                else -> null
            }
            Library.setForGame(this, rom, "recompile", next)
            Library.applyMode(this, rom)
        }
        row(L.t("리컴파일 상태"), null, { if (Library.isBuilt(this, rom)) L.t("완료") else L.t("아직") }) {}
        row(L.t("리컴파일 다시 하기"), L.t("다음 실행 때 처음부터 다시 리컴파일합니다. 세이브는 유지됩니다.")) {
            Library.deleteBuild(this, rom)
            Toast.makeText(this, L.t("다음 실행 때 다시 리컴파일합니다"), Toast.LENGTH_SHORT).show()
        }

        row(L.t("리컴파일 결과 지우기"), L.t("게임을 다 했으면 리컴파일한 코드를 지워 용량을 비워요. 게임 세이브와 설정은 남고, 이 게임은 일반 실행으로 바뀝니다."),
            { if (Library.isBuilt(this, rom)) "%.0f MB".format(Library.buildSize(this, rom) / 1048576.0) else L.t("없음") }) {
            if (!Library.isBuilt(this, rom) && Library.buildSize(this, rom) == 0L) {
                Toast.makeText(this, L.t("지울 리컴파일 결과가 없어요"), Toast.LENGTH_SHORT).show()
                return@row
            }
            android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                .setTitle(L.t("리컴파일 결과 지우기"))
                .setMessage(L.t("리컴파일한 코드를 지웁니다. 게임 세이브와 설정은 남아요.\n다시 리컴파일 모드로 하려면 처음부터 리컴파일해야 해요.\n지울까요?"))
                .setPositiveButton(L.t("지우기")) { _, _ ->
                    Library.removeBuild(this, rom)
                    Toast.makeText(this, L.t("지웠어요. 이제 일반 실행으로 켜집니다."), Toast.LENGTH_SHORT).show()
                    recreate()
                }
                .setNegativeButton(L.t("취소"), null)
                .show()
        }

        section(L.t("설정"))
        for ((info, perGame) in SettingsActivity.CATEGORIES) {
            if (!perGame) continue
            category(info.second, info.third) { SettingsActivity.open(this, info.first, rom.key, rom.displayName) }
        }
        category(L.t("치트"), L.t("치트 켜고 끄기, 코드 추가, 치트 파일 가져오기")) { com.piggyemul.n3ds.cheats.CheatsActivity.open(this, rom.titleId, rom.displayName) }
        note(L.t("바꾼 항목만 이 게임에 저장돼요. 나머지는 공통 설정을 따라요. 리컴파일 실행의 세부 설정은 게임 중 메뉴(FN 또는 L3+R2)에서 바꿔요."))

        section(L.t("설치된 업데이트·DLC"))
        val low = rom.titleId?.takeLast(8)?.lowercase()
        val titles = java.io.File(com.piggyemul.n3ds.az.AzConfig.userDir(this), "sdmc/Nintendo 3DS/00000000000000000000000000000000/00000000000000000000000000000000/title")
        val update = low != null && java.io.File(titles, "0004000e/${low}").isDirectory
        val dlc = low != null && java.io.File(titles, "0004008c/${low}").isDirectory
        note(when {
            update && dlc -> L.t("업데이트와 DLC가 설치돼 있어요.")
            update -> L.t("업데이트가 설치돼 있어요.")
            dlc -> L.t("DLC가 설치돼 있어요.")
            else -> L.t("설치된 게 없어요. 설정 › 파일 › CIA 설치에서 넣을 수 있어요.")
        })
        // 리컴파일 실행은 CIA 설치 때 보관한 것(Extras)을 쓴다. 1.2.0 전에 설치한 것은 보관돼 있지 않다.
        val keptUpdate = Extras.updateVersion(this, rom.titleId)
        val keptDlc = rom.titleId?.let { Extras.dlcFiles(this, it).size } ?: 0
        if (keptUpdate != 0 || keptDlc > 0) {
            val parts = listOfNotNull(
                if (keptUpdate != 0) L.f("업데이트 {0}", Extras.versionText(keptUpdate)) else null,
                if (keptDlc > 0) L.f("DLC {0}개", keptDlc) else null)
            note(L.f("리컴파일 실행에도 반영돼요: {0}", parts.joinToString(", ")))
            row(L.t("리컴파일용 업데이트·DLC 지우기"), L.t("리컴파일 실행용으로 보관한 사본만 지워요. 일반 실행에 설치된 것은 그대로예요. 다음 실행 때 다시 리컴파일할지 물어봐요."),
                { "%.0f MB".format(Extras.dir(this, rom.titleId!!).walkTopDown().filter { it.isFile }.sumOf { it.length() } / 1048576.0) }) {
                android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                    .setTitle(L.t("리컴파일용 업데이트·DLC 지우기"))
                    .setMessage(L.t("리컴파일 실행용으로 보관한 업데이트·DLC를 지울까요?\n다시 쓰려면 CIA를 한 번 더 설치하면 돼요."))
                    .setPositiveButton(L.t("지우기")) { _, _ ->
                        Extras.dir(this, rom.titleId!!).deleteRecursively()
                        java.io.File(Library.gameDir(this, rom), "dlc").deleteRecursively()
                        recreate()
                    }
                    .setNegativeButton(L.t("취소"), null)
                    .show()
            }
        }
        if ((update && keptUpdate == 0) || (dlc && keptDlc == 0)) {
            note(L.t("리컴파일 실행에도 쓰려면 그 CIA를 한 번 더 설치해 주세요. 이 버전 전에 설치한 것은 리컴파일 실행용으로 보관돼 있지 않아요."))
        }

        section(L.t("게임"))
        row(L.t("실행"), null) { Launch.playChecked(this, rom) }
    }

    private fun modeLabel(): String {
        val own = Library.hasOwn(this, rom, "recompile")
        val mode = if (Library.recompile(this, rom)) L.t("리컴파일 실행") else L.t("일반 실행")
        return if (own) mode else L.f("공통 설정 따름 ({0})", mode)
    }
}
