package com.piggyemul.n3ds

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast

/** 설치 세션의 결과: 사용자 확인이 필요하면 설치 확인 화면을 띄운다. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // 업데이트가 설치돼 새 앱으로 바뀜: 우리가 시작한 업데이트면(10분 안) 앱을 다시 연다.
        // 런처에서 켜던 게임은 MainActivity가 "resume"으로 이어서 켠다.
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = Library.prefs(context)
            val started = prefs.getLong("updating", 0)
            prefs.edit().remove("updating").apply()
            if (System.currentTimeMillis() - started < 10 * 60 * 1000L) done(context)
            return
        }
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> Toast.makeText(context, "업데이트 설치 실패: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), Toast.LENGTH_LONG).show()
        }
    }

    /**
     * 설치가 끝나면 앱이 닫힌다. 안드로이드가 백그라운드에서 화면을 여는 것을 막으므로(Android 10+)
     * "업데이트했어요" 알림을 띄우고, 누르면 앱이 열린다(런처에서 켜던 게임은 MainActivity가 이어서 켠다).
     */
    private fun done(context: Context) {
        UpdateJob.channel(context)
        val version = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (_: Exception) { null } ?: ""
        val open = PendingIntent.getActivity(context, 1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(context, UpdateJob.CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("업데이트했어요")
            .setContentText("${context.getString(R.string.app_name)} $version 버전으로 바뀌었어요. 눌러서 여세요.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { context.getSystemService(NotificationManager::class.java)?.notify(UpdateJob.NOTIFY_ID, n) } catch (_: SecurityException) {}
    }
}
