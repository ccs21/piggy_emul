package com.piggyemul.n3ds

import android.app.Activity
import android.app.ActivityOptions
import android.content.ClipData
import android.content.Context
import android.content.Intent
import java.io.File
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
                android.widget.Toast.makeText(activity, L.t("리컴파일이 아직 진행 중이라 일반 실행으로 켭니다."), android.widget.Toast.LENGTH_LONG).show()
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
        } else if (Library.recompile(activity, rom)) {
            checkExtras(activity, rom)
        } else {
            start(activity, rom)
        }
    }

    /**
     * 리컴파일해 둔 게임: 그 뒤에 업데이트가 바뀌었으면 다시 리컴파일할지 묻고,
     * 새 DLC가 있으면 게임 폴더에 풀어 둔 뒤 켠다.
     */
    private fun checkExtras(activity: Activity, rom: Rom) {
        val folder = Library.gameDir(activity, rom)
        val built = File(folder, "update.txt").takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull() ?: 0
        val kept = Extras.updateVersion(activity, rom.titleId)
        if (kept != built) {
            val message = if (kept != 0)
                L.f("업데이트({0})가 설치돼 있어요.\n리컴파일 실행에 반영하려면 다시 리컴파일해야 해요. 세이브는 그대로예요.\n지금 다시 리컴파일할까요?", Extras.versionText(kept))
            else
                L.t("리컴파일에 쓴 업데이트가 없어졌어요.\n다시 리컴파일할까요?")
            android.app.AlertDialog.Builder(activity, Ui.DIALOG)
                .setTitle(L.t("업데이트 반영"))
                .setMessage(message)
                .setPositiveButton(L.t("다시 리컴파일")) { _, _ ->
                    Library.deleteBuild(activity, rom)
                    play(activity, rom)
                }
                .setNegativeButton(L.t("이번엔 그냥 실행")) { _, _ -> dlcThenStart(activity, rom) }
                .setCancelable(false)
                .show()
            return
        }
        dlcThenStart(activity, rom)
    }

    /** 새로 넣은 DLC가 있으면 리컴파일 엔진이 읽는 모양으로 풀고(리컴파일은 다시 안 함) 켠다. */
    private fun dlcThenStart(activity: Activity, rom: Rom) {
        val folder = Library.gameDir(activity, rom)
        if (!Extras.dlcStale(activity, rom.titleId, folder)) {
            start(activity, rom)
            return
        }
        val dialog = android.app.AlertDialog.Builder(activity, Ui.DIALOG)
            .setTitle(L.t("DLC 준비 중"))
            .setMessage(L.t("새로 설치한 DLC를 리컴파일 실행에 넣고 있어요. 잠시만요."))
            .setCancelable(false)
            .show()
        val receiver = object : android.os.ResultReceiver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onReceiveResult(code: Int, data: android.os.Bundle) {
                if (!activity.isFinishing) dialog.dismiss()
                data.getString("error")?.let {
                    android.widget.Toast.makeText(activity, L.f("DLC 일부를 넣지 못했어요: {0}", it.lineSequence().first()), android.widget.Toast.LENGTH_LONG).show()
                }
                start(activity, rom)
            }
        }
        activity.startService(
            Intent(activity, Builder::class.java)
                .putExtra("dlcOnly", folder.path)
                .putExtra("titleId", rom.titleId)
                .putExtra("keys", Library.keysFile(activity).takeIf { it.isFile }?.path)
                .putExtra("receiver", receiver)
        )
    }

    /** 게임 목록·게임 설정에서 켤 때: 새 릴리스가 있으면 먼저 물어본다(최대 2초 기다림). */
    fun playChecked(activity: Activity, rom: Rom) {
        Updater.check(activity, force = false) { play(activity, rom) }
    }

    /** 런처에서 켠 게임이면 끝날 때 Piggy 앱도 같이 닫는다(런처로 바로 돌아감). */
    @JvmStatic
    fun exitToLauncher(activity: Activity) {
        try {
            val am = activity.getSystemService(android.app.ActivityManager::class.java)
            for (task in am.appTasks) {
                try { task.finishAndRemoveTask() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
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
            .putExtra("titleId", rom.titleId)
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
        val prefs = Library.prefs(context)
        val fromLauncher = prefs.getBoolean("fromLauncher", false)
        prefs.edit().remove("fromLauncher").apply()
        val intent = if (!forceNormal && Library.recompile(context, rom)) {
            val folder = Library.gameDir(context, rom)
            folder.mkdirs()
            // 지역·언어·이름: 앱 설정을 리컴파일 엔진의 처음 값으로(게임 중 메뉴에서 바꾸면 그쪽이 우선)
            Intent(context, Game::class.java).putExtra("game", folder.absolutePath)
                .putExtra("root", context.filesDir.absolutePath)
                .putExtra("piggy_language", Options.get(context, rom.key, Options.LANGUAGE))
                .putExtra("piggy_region", Options.get(context, rom.key, Options.REGION))
                .putExtra("piggy_name", Options.name(context))
                .putExtra("piggy_title", rom.displayName)
                .putExtra("piggy_version", context.packageManager.getPackageInfo(context.packageName, 0).versionName)
                // 가상 패드(켜기·진하기·배치): 일반 실행과 같은 파일(게임별 → 공통)을 엔진이 직접 읽고 쓴다
                .putExtra("piggy_touch_game", com.piggyemul.n3ds.pad.Pad.gameFile(context, rom.key).absolutePath)
                // 버튼 맵핑·단축키도 일반 실행과 같은 파일(공통 config/buttons.toml + 게임별)
                .putExtra("piggy_buttons_game", com.piggyemul.n3ds.input.Buttons.gameFile(context, rom.key).absolutePath)
        } else {
            val (regions, n3ds) = Rom.details(context, rom.uri)
            Intent(context, AzActivity::class.java)
                .putExtra("key", rom.key)
                .putExtra("name", rom.displayName)
                .putExtra("titleId", rom.titleId)
                .putExtra("regions", regions ?: -1)
                .putExtra("n3ds", n3ds)
        }
        intent.putExtra("fromLauncher", fromLauncher)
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
            android.util.Log.e("PiggyLog", "engine log copy failed: ${e}")
        }
    }
}
