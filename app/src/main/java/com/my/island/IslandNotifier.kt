package com.my.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import java.util.concurrent.atomic.AtomicInteger

/**
 * 내 앱의 알림을 다이나믹 아일랜드처럼 띄우기.
 *
 *  - 앱이 화면에 떠 있을 때: 시스템 알림 대신 섬이 펼쳐졌다 접힘 (아이폰과 같은 느낌)
 *  - 앱이 백그라운드일 때: 일반 알림(헤드업) + Android 16+에서는 상태바 칩이 몇 초 동안 표시
 *
 * 사용:
 *   // Activity
 *   override fun onResume() { super.onResume(); IslandNotifier.island = island }
 *   override fun onPause()  { IslandNotifier.island = null; super.onPause() }
 *
 *   // 어디서든
 *   IslandNotifier.notify(context, "결제 완료", "23,000원이 결제됐어요")
 *
 * 필요한 권한: POST_NOTIFICATIONS (+ 상태바 칩용 POST_PROMOTED_NOTIFICATIONS)
 */
object IslandNotifier {
    private const val CHANNEL_ALERT = "island_alerts"
    private const val CHANNEL_CHIP = "island_chip"
    private const val API_36 = 36
    private val ids = AtomicInteger(1000)

    /** 지금 화면에 떠 있는 섬. Activity의 onResume/onPause에서 설정 */
    @Volatile var island: InAppIsland? = null

    fun notify(
        ctx: Context,
        title: String,
        text: String = "",
        icon: Drawable? = null,                 // 섬에 보일 아이콘 (없으면 앱 아이콘)
        tap: PendingIntent? = null,             // 눌렀을 때 열 화면
        chipText: String? = null,               // 상태바 칩 글자 (없으면 제목 앞부분)
        smallIcon: Int = android.R.drawable.ic_dialog_info,
    ) {
        val isl = island
        if (isl != null) {
            // 포그라운드: 섬으로만 표시
            val appIcon = icon ?: ctx.applicationInfo.loadIcon(ctx.packageManager)
            isl.post {
                isl.alert(
                    IslandInfo(
                        "alert-" + ids.incrementAndGet(), appIcon, title, text,
                        onTap = tap?.let { pi -> { try { pi.send() } catch (_: Exception) {} } },
                    )
                )
            }
            return
        }

        // 백그라운드: 일반 알림 + 상태바 칩
        val nm = ctx.getSystemService(NotificationManager::class.java)
        ensureChannels(nm)

        val n = Notification.Builder(ctx, CHANNEL_ALERT)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
        tap?.let { n.setContentIntent(it) }
        nm.notify(ids.incrementAndGet(), n.build())

        if (Build.VERSION.SDK_INT >= API_36) {
            val chip = Notification.Builder(ctx, CHANNEL_CHIP)
                .setSmallIcon(smallIcon)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(6000)          // 6초 뒤 칩 자동으로 사라짐
                .setShortCriticalText(chipText ?: title.take(6))
            chip.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            tap?.let { chip.setContentIntent(it) }
            nm.notify(ids.incrementAndGet(), chip.build())
        }
    }

    private fun ensureChannels(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ALERT) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERT, "알림", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        if (nm.getNotificationChannel(CHANNEL_CHIP) == null) {
            val ch = NotificationChannel(CHANNEL_CHIP, "상태바 칩", NotificationManager.IMPORTANCE_DEFAULT)
            ch.setSound(null, null)
            ch.enableVibration(false)
            nm.createNotificationChannel(ch)
        }
    }
}
