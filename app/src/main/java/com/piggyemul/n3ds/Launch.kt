package com.piggyemul.n3ds

import android.app.Activity
import android.app.ActivityOptions
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.piggyemul.n3ds.az.AzActivity
import io.github.pocketnative.Game

/** 게임 하나를 켜는 흐름: 리컴파일이 필요하면 최적화 화면을 거치고, 아니면 바로 실행. */
object Launch {
    fun play(activity: Activity, rom: Rom) {
        Titles.ensure(activity)
        Library.applyMode(activity, rom)
        if (Library.recompile(activity, rom) && !Library.isBuilt(activity, rom)) {
            activity.startActivity(
                Intent(activity, PrepareActivity::class.java)
                    .setData(rom.uri)
                    .putExtra("name", rom.fileName)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } else {
            start(activity, rom)
        }
    }

    /** 리컴파일 모드면 리컴파일 엔진(Zakuro), 아니면 일반 실행 엔진(Azahar 코어, JIT). */
    fun start(context: Context, rom: Rom, forceNormal: Boolean = false) {
        Library.markPlayed(context, rom)
        val intent = if (!forceNormal && Library.recompile(context, rom)) {
            val folder = Library.gameDir(context, rom)
            folder.mkdirs()
            Intent(context, Game::class.java).putExtra("game", folder.absolutePath)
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
}
