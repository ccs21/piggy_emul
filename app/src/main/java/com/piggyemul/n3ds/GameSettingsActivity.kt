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

        section(L.t("세이브·업데이트·DLC"))
        val low = rom.titleId?.takeLast(8)?.lowercase()
        val titles = java.io.File(com.piggyemul.n3ds.az.AzConfig.userDir(this), "sdmc/Nintendo 3DS/00000000000000000000000000000000/00000000000000000000000000000000/title")
        val updateDir = low?.let { java.io.File(titles, "0004000e/${it}") }
        val dlcDir = low?.let { java.io.File(titles, "0004008c/${it}") }
        val keptUpdate = Extras.updateVersion(this, rom.titleId)
        val keptDlc = rom.titleId?.let { Extras.dlcFiles(this, it).size } ?: 0
        val update = updateDir?.isDirectory == true
        val dlc = dlcDir?.isDirectory == true
        fun mb(bytes: Long) = "%.1f MB".format(bytes / 1048576.0)
        fun size(f: java.io.File?) = f?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        fun ask(title: String, message: String, go: () -> Unit) {
            android.app.AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(L.t("지우기")) { _, _ -> go(); recreate() }
                .setNegativeButton(L.t("취소"), null)
                .show()
        }

        row(L.t("세이브 지우기"), L.t("이 게임의 세이브를 지워요. 일반 실행과 리컴파일 실행이 같은 세이브를 써서 둘 다 지워져요. 상태 저장은 남아요."),
            { SaveShare.saveSize(this, rom).let { if (it > 0) mb(it) else L.t("없음") } }) {
            if (rom.titleId == null || SaveShare.saveSize(this, rom) == 0L) {
                Toast.makeText(this, L.t("지울 세이브가 없어요"), Toast.LENGTH_SHORT).show()
                return@row
            }
            SaveShare.logTargets(this, rom)
            ask(L.t("세이브 지우기"), L.t("이 게임의 세이브를 지울까요?\n일반 실행과 리컴파일 실행 모두에서 지워지고, 되돌릴 수 없어요.")) {
                SaveShare.delete(this, rom)
                Toast.makeText(this, L.t("세이브를 지웠어요"), Toast.LENGTH_SHORT).show()
            }
        }

        row(L.t("업데이트 지우기"), L.t("설치한 업데이트를 지워요. 일반 실행과 리컴파일 실행 모두에서 빠져요."),
            { when {
                keptUpdate != 0 -> Extras.versionText(keptUpdate)
                update -> mb(size(updateDir))
                else -> L.t("없음")
            } }) {
            if (!update && keptUpdate == 0) {
                Toast.makeText(this, L.t("지울 업데이트가 없어요"), Toast.LENGTH_SHORT).show()
                return@row
            }
            val folder = Library.gameDir(this, rom)
            val merged = Library.isBuilt(this, rom) &&
                (java.io.File(folder, "update.txt").takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull() ?: 0) != 0
            val message = if (merged)
                L.t("이 게임은 업데이트를 합쳐서 리컴파일돼 있어요.\n업데이트를 지우면 다시 리컴파일해야 해요. 다음 실행 때 처음부터 다시 리컴파일합니다.\n지울까요?")
            else L.t("설치한 업데이트를 지울까요?\n다시 쓰려면 업데이트 CIA를 한 번 더 설치하면 돼요.")
            ask(L.t("업데이트 지우기"), message) {
                updateDir?.deleteRecursively()
                rom.titleId?.let { Extras.updateFile(this, it).delete() }
                if (merged) {
                    Library.deleteBuild(this, rom)
                    java.io.File(folder, "game.update.3ds").delete()
                    java.io.File(folder, "update.txt").delete()
                }
                Toast.makeText(this, L.t("업데이트를 지웠어요"), Toast.LENGTH_SHORT).show()
            }
        }

        row(L.t("DLC 지우기"), L.t("설치한 DLC를 모두 지워요. 일반 실행과 리컴파일 실행 모두에서 빠져요."),
            { when {
                keptDlc > 0 -> L.f("{0}개", keptDlc)
                dlc -> mb(size(dlcDir))
                else -> L.t("없음")
            } }) {
            if (!dlc && keptDlc == 0) {
                Toast.makeText(this, L.t("지울 DLC가 없어요"), Toast.LENGTH_SHORT).show()
                return@row
            }
            val message = if (Library.isBuilt(this, rom))
                L.t("설치한 DLC를 모두 지울까요?\nDLC는 리컴파일한 코드와 따로 읽어서, 지워도 다시 리컴파일하지 않아도 돼요.")
            else L.t("설치한 DLC를 모두 지울까요?\n다시 쓰려면 DLC CIA를 한 번 더 설치하면 돼요.")
            ask(L.t("DLC 지우기"), message) {
                dlcDir?.deleteRecursively()
                rom.titleId?.let { java.io.File(Extras.dir(this, it), "dlc").deleteRecursively() }
                java.io.File(Library.gameDir(this, rom), "dlc").deleteRecursively()
                Toast.makeText(this, L.t("DLC를 지웠어요"), Toast.LENGTH_SHORT).show()
            }
        }

        if (keptUpdate != 0 || keptDlc > 0) {
            val parts = listOfNotNull(
                if (keptUpdate != 0) L.f("업데이트 {0}", Extras.versionText(keptUpdate)) else null,
                if (keptDlc > 0) L.f("DLC {0}개", keptDlc) else null)
            note(L.f("리컴파일 실행에도 반영돼요: {0}", parts.joinToString(", ")))
        }
        if ((update && keptUpdate == 0) || (dlc && keptDlc == 0)) {
            note(L.t("리컴파일 실행에도 쓰려면 그 CIA를 한 번 더 설치해 주세요. 이 버전 전에 설치한 것은 리컴파일 실행용으로 보관돼 있지 않아요."))
        }
        if (!update && !dlc && keptUpdate == 0 && keptDlc == 0) {
            note(L.t("설치된 업데이트·DLC가 없어요. 설정 › 파일 › CIA 설치에서 넣을 수 있어요."))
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
