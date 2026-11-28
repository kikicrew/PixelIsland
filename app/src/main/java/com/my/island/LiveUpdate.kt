package com.my.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.os.Build

/**
 * Android 16+ Live Updates (= 아이폰 Live Activity에 해당).
 * 일반 알림 권한만 쓰며, 상태바 칩 / 잠금화면 / 알림창 맨 위에 표시됩니다.
 * Android 15 이하에서는 일반 진행 알림으로 보입니다.
 *
 *   LiveUpdate.update(ctx, "order-1", "치킨 배달 중", "기사님 이동 중", shortText = "8분", progress = 60)
 *   LiveUpdate.end(ctx, "order-1")
 *
 * 다른 앱에서 쓰려면 이 파일을 복사하고 매니페스트에 아래 두 권한을 넣으세요:
 *   android.permission.POST_NOTIFICATIONS
 *   android.permission.POST_PROMOTED_NOTIFICATIONS
 */
object LiveUpdate {
    private const val CHANNEL = "live_updates"
    private const val API_36 = 36

    /** 이 기기가 Live Updates를 지원하고, 사용자가 이 앱에 허용해 두었는지 */
    fun isAvailable(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < API_36) return false
        return ctx.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
    }

    fun update(
        ctx: Context,
        id: String,
        title: String,
        text: String = "",
        shortText: String? = null,          // 상태바 칩 글자 (7자 정도까지)
        progress: Int = -1,                 // 0~100, -1이면 진행바 없음
        countdownTo: Long? = null,          // 이 시각(ms)까지 카운트다운 (타이머)
        tap: PendingIntent? = null,
        smallIcon: Int = android.R.drawable.ic_popup_sync,
    ) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        ensureChannel(nm)

        val b = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
        tap?.let { b.setContentIntent(it) }

        if (countdownTo != null) {
            b.setWhen(countdownTo)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }

        if (Build.VERSION.SDK_INT >= API_36) {
            // Notification.EXTRA_REQUEST_PROMOTED_ONGOING ("Live Update로 승격 요청")
            b.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            shortText?.let { b.setShortCriticalText(it) }
            if (progress >= 0) {
                b.setStyle(
                    Notification.ProgressStyle()
                        .setProgressSegments(
                            listOf(Notification.ProgressStyle.Segment(100).setColor(Color.parseColor("#34C759")))
                        )
                        .setProgress(progress.coerceIn(0, 100))
                )
            }
        } else if (progress >= 0) {
            b.setProgress(100, progress.coerceIn(0, 100), false)
        }

        nm.notify(id.hashCode(), b.build())
    }

    fun end(ctx: Context, id: String) {
        ctx.getSystemService(NotificationManager::class.java).cancel(id.hashCode())
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL) != null) return
        // Live Update는 '최소' 중요도 채널에서는 승격되지 않음 → 기본 중요도, 소리·진동 없음
        val ch = NotificationChannel(CHANNEL, "진행 중인 작업", NotificationManager.IMPORTANCE_DEFAULT)
        ch.setSound(null, null)
        ch.enableVibration(false)
        nm.createNotificationChannel(ch)
    }
}
