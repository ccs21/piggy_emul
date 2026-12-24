package com.piggyemul.n3ds

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlin.concurrent.thread

/**
 * 앱을 켜지 않아도 하루 한 번 GitHub 릴리스를 확인해, 새 버전이 있으면 "업데이트가 있습니다" 알림을 띄운다.
 * 알림을 누르면 게임 목록이 열리고 바로 업데이트를 물어본다. 같은 버전은 한 번만 알린다.
 */
class UpdateJob : JobService() {
    companion object {
        private const val JOB_ID = 4201
        const val NOTIFY_ID = JOB_ID
        const val CHANNEL = "updates"
        const val ACTION_UPDATE = "com.piggyemul.n3ds.UPDATE"

        /** 하루 한 번(네트워크 연결 시) 확인 예약. 이미 있으면 그대로. */
        fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            js.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJob::class.java))
                .setPeriodic(24 * 60 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build())
        }

        fun channel(context: Context) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL, L.t("업데이트"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = L.t("새 버전이 나오면 알려 줘요")
                })
        }
    }

    override fun onStartJob(params: JobParameters): Boolean {
        if (!Library.global(this, "autoUpdate", true)) return false
        // 게임 중에는 확인하지 않는다(게임에 영향 없게). 다음 주기에 다시
        if (gameRunning()) return false
        thread {
            try {
                val release = Updater.fetch(15000)
                val current = packageManager.getPackageInfo(packageName, 0).versionName ?: "0"
                val prefs = Library.prefs(this)
                if (release != null && Updater.newer(release.version, current) && prefs.getString("updateNotified", null) != release.version) {
                    notify(release.version)
                    prefs.edit().putString("updateNotified", release.version).apply()
                }
            } catch (_: Exception) {
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    private fun gameRunning(): Boolean {
        val am = getSystemService(android.app.ActivityManager::class.java) ?: return false
        return am.runningAppProcesses.orEmpty().any { it.processName.endsWith(":az") || it.processName.endsWith(":game") }
    }

    private fun notify(version: String) {
        channel(this)
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).setAction(ACTION_UPDATE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = android.app.Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(L.t("업데이트가 있습니다"))
            .setContentText(L.f("{0} {1} 버전이 나왔어요. 눌러서 업데이트하세요.", getString(R.string.app_name), version))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { getSystemService(NotificationManager::class.java)?.notify(JOB_ID, n) } catch (_: SecurityException) {}
    }
}
