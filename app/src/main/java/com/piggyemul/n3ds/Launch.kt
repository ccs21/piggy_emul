package com.piggyemul.n3ds

import android.app.Activity
import android.app.ActivityOptions
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.piggyemul.n3ds.az.AzActivity
import io.github.pocketnative.Builder
import io.github.pocketnative.Game

/** 게임 하나를 켜는 흐름: 리컴파일이 필요하면 최적화 화면을 거치고, 아니면 바로 실행. */
object Launch {
    /**
     * 리컴파일 모드인데 아직 리컴파일 전이면 기다리게 하지 않는다: 일반 실행(JIT)으로 바로 켜고,
     * 리컴파일은 뒤에서(가장 낮은 우선순위) 돌린다. 끝나면 다음 실행부터 리컴파일 엔진으로 켜진다.
     */
    fun play(activity: Activity, rom: Rom) {
        Titles.ensure(activity)
        Library.settle(activity, rom)
        Library.applyMode(activity, rom)
        if (Library.recompile(activity, rom) && !Library.isBuilt(activity, rom)) {
            if (Library.isBuilding(activity, rom)) {
                // 이미 뒤에서 리컴파일 중: 끝날 때까지는 일반 실행으로
                android.widget.Toast.makeText(activity, "리컴파일이 아직 진행 중이라 일반 실행으로 켭니다.", android.widget.Toast.LENGTH_LONG).show()
                start(activity, rom, forceNormal = true)
            } else {
                // 처음: 안내 화면에서 고르게 한다(리컴파일만 / 하면서 게임 / 일반 실행)
                activity.startActivity(
                    Intent(activity, PrepareActivity::class.java)
                        .setData(rom.uri)
                        .putExtra("name", rom.fileName)
                        .putExtra("ask", true)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        } else {
            start(activity, rom)
        }
    }

    fun buildInBackground(context: Context, rom: Rom) {
        Library.markBuilding(context, rom, true)
        val build = Intent(context, Builder::class.java)
            .putStringArrayListExtra("roms", arrayListOf(rom.uri.toString()))
            .putStringArrayListExtra("names", arrayListOf(rom.fileName))
            .putExtra("jobs", 2)
            .putExtra("background", true)
            .putExtra("precache", true)
            .putExtra("games", Library.gamesDir(context).path)
            .putExtra("keys", Library.keysFile(context).takeIf { it.isFile }?.path)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (rom.uri.scheme == "content") build.clipData = ClipData.newRawUri("rom", rom.uri)
        context.startForegroundService(build)
    }

    /** 리컴파일 모드면 리컴파일 엔진(Zakuro), 아니면 일반 실행 엔진(Azahar 코어, JIT). */
    fun start(context: Context, rom: Rom, forceNormal: Boolean = false) {
        Library.markPlayed(context, rom)
        // 게임 안 세이브는 일반 실행과 리컴파일 실행이 같이 쓴다
        Library.migrateData(context, rom)
        SaveShare.link(context, rom)
        copyEngineLog(context, rom)
        val intent = if (!forceNormal && Library.recompile(context, rom)) {
            val folder = Library.gameDir(context, rom)
            folder.mkdirs()
            Intent(context, Game::class.java).putExtra("game", folder.absolutePath)
                .putExtra("root", context.filesDir.absolutePath)
        } else {
            Intent(context, AzActivity::class.java)
                .putExtra("key", rom.key)
                .putExtra("titleId", rom.titleId)
        }
        intent.putExtra("rom", rom.uri.toString())
            .putExtra("orientation", Library.orientation(context))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (rom.uri.scheme == "content") {
            intent.clipData = ClipData.newRawUri("rom", rom.uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // 두 번째 화면이 있는 기기에서도 게임은 기본 화면에
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(android.view.Display.DEFAULT_DISPLAY)
        context.startActivity(intent, options.toBundle())
    }

    /** 런처가 준 권한을 오래 쓸 수 있으면 붙잡아 둔다(업데이트 후 재실행용). */
    fun keepAccess(context: Context, uri: Uri, flags: Int) {
        if (uri.scheme != "content") return
        if (flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
            }
        }
    }

    /** 리컴파일 엔진 로그(내장 저장소 saves/<id>/log.txt, 지난 실행분)를 adb로 볼 수 있게 Android/data/<앱>/files/logs/로 복사. */
    private fun copyEngineLog(context: Context, rom: Rom) {
        try {
            val log = java.io.File(Library.dataDir(context, rom), "log.txt")
            val out = context.getExternalFilesDir("logs") ?: return
            if (log.isFile) log.copyTo(java.io.File(out, "${rom.key}-log.txt"), overwrite = true)
        } catch (e: Exception) {
            android.util.Log.e("PiggyLog", "engine log copy failed: $e")
        }
    }
}
