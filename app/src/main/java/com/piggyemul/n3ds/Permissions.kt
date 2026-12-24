package com.piggyemul.n3ds

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * 앱이 쓰는 권한을 첫 실행 마법사에서 한 번에 받는다(사용자 결정: 기능 쓸 때마다 묻지 않기).
 * 마이크·알림은 권한 창, 앱 설치·배터리 최적화 제외는 안드로이드 설정 화면으로 넘어간다.
 */
object Permissions {
    private const val SHOWN_KEY = "permissionsShown"
    const val REQUEST = 41

    /** 이 기기에서 물어볼 권한: 이름, 설명, 허용됐는지, 묻기. */
    private class Item(val label: String, val help: String, val granted: (Context) -> Boolean, val ask: (Activity) -> Unit, val runtime: String? = null)

    private fun has(context: Context, p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun items(): List<Item> = buildList {
        add(Item(L.t("마이크"), L.t("마이크로 불거나 말하는 게임에서 써요. 게임이 마이크를 쓸 때만 켜져요."),
            { has(it, Manifest.permission.RECORD_AUDIO) },
            { it.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST) }, Manifest.permission.RECORD_AUDIO))
        if (Build.VERSION.SDK_INT >= 33) add(Item(L.t("알림"), L.t("리컴파일 진행, 새 버전, 같이 하기(통신) 상대 접속을 알려 줘요."),
            { has(it, Manifest.permission.POST_NOTIFICATIONS) },
            { it.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST) }, Manifest.permission.POST_NOTIFICATIONS))
        add(Item(L.t("앱 설치"), L.t("앱 자체 업데이트에 필요해요. 설정 화면에서 \"이 출처 허용\"(기기에 따라 \"이 소스에서 가져온 앱 설치 허용\")을 켜고 돌아오세요."),
            { it.packageManager.canRequestPackageInstalls() },
            { it.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + it.packageName))) }))
        add(Item(L.t("배터리 최적화 제외"), L.t("화면이 꺼져도 리컴파일이 멈추지 않게 해요."),
            { (it.getSystemService(PowerManager::class.java))?.isIgnoringBatteryOptimizations(it.packageName) == true },
            {
                @Suppress("BatteryLife")
                it.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + it.packageName)))
            }))
    }

    fun rows(activity: Activity, row: (String, String, () -> Boolean, () -> Unit) -> Unit) {
        for (item in items()) row(item.label, item.help, { item.granted(activity) }) { item.ask(activity) }
    }

    /** "모두 허용하기" 진행 중: 권한 창이나 설정 화면에서 돌아오면 다음 것을 묻는다. */
    private var chain = false
    private val asked = HashSet<String>()

    fun askAll(activity: Activity) {
        chain = true
        asked.clear()
        // 권한 창으로 묻는 것은 한 번에
        val runtime = items().filter { it.runtime != null && !it.granted(activity) }.mapNotNull { it.runtime }
        if (runtime.isNotEmpty()) {
            asked.addAll(runtime)
            activity.requestPermissions(runtime.toTypedArray(), REQUEST)
        } else next(activity)
    }

    /** 권한 창 결과나 onResume에서 부른다. */
    fun next(activity: Activity) {
        if (!chain) return
        val item = items().firstOrNull { !it.granted(activity) && it.label !in asked && (it.runtime == null || it.runtime !in asked) }
        if (item == null) { chain = false; return }
        asked.add(item.label)
        item.ask(activity)
    }

    fun shown(context: Context) = Library.global(context, SHOWN_KEY, false)
    fun markShown(context: Context) = Library.setGlobal(context, SHOWN_KEY, true)
}
