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

        section("실행 모드")
        row("실행 모드", "리컴파일 실행: 처음 한 번 이 기기에서 리컴파일하고, 이후 빠르게 실행.\n일반 실행: 리컴파일 없이 JIT 엔진으로 바로 실행.", { modeLabel() }) {
            // 전역 따름 → 리컴파일 → 일반 → 전역 따름
            val next: Boolean? = when {
                !Library.hasOwn(this, rom, "recompile") -> true
                Library.recompile(this, rom) -> false
                else -> null
            }
            Library.setForGame(this, rom, "recompile", next)
            Library.applyMode(this, rom)
        }
        row("리컴파일 상태", null, { if (Library.isBuilt(this, rom)) "완료" else "아직" }) {}
        row("리컴파일 다시 하기", "다음 실행 때 처음부터 다시 리컴파일합니다. 세이브는 유지됩니다.") {
            Library.deleteBuild(this, rom)
            Toast.makeText(this, "다음 실행 때 다시 리컴파일합니다", Toast.LENGTH_SHORT).show()
        }

        section("게임")
        row("실행", null) { Launch.play(this, rom) }
        list.addView(Ui.text(this, "그래픽·오디오·입력(저지연 오디오, 연타, 싱크, 최신 화면 우선 등) 세부 설정은 게임 중 메뉴에서 바꾸며, 게임마다 따로 저장됩니다.", 12f, Ui.MUTED))
    }

    private fun modeLabel(): String {
        val own = Library.hasOwn(this, rom, "recompile")
        val mode = if (Library.recompile(this, rom)) "리컴파일 실행" else "일반 실행"
        return if (own) mode else "전역 따름 ($mode)"
    }
}
