package com.piggyemul.n3ds

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast

/** 설치 세션의 결과: 사용자 확인이 필요하면 설치 확인 화면을 띄운다. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // 업데이트가 설치돼 새 앱으로 바뀜: 다시 켜기는 기본 설치 관리자의 "열기"로 한다.
        // 런처에서 켜던 게임은 MainActivity가 "resume"으로 이어서 켠다. 남은 "업데이트가 있습니다" 알림만 지운다.
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Library.prefs(context).edit().remove("updating").apply()
            try { context.getSystemService(NotificationManager::class.java)?.cancel(UpdateJob.NOTIFY_ID) } catch (_: Exception) {}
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
            else -> Toast.makeText(context, L.t("업데이트 설치 실패: ") + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), Toast.LENGTH_LONG).show()
        }
    }
}
