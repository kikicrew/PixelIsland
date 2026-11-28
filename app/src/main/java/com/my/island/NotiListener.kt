package com.my.island

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.WindowManager

/**
 * 선택한 앱의 알림을 받아 섬에 띄웁니다.
 * 시스템이 이 서비스를 계속 살려 두므로 별도의 상주 서비스가 필요 없습니다.
 */
class NotiListener : NotificationListenerService() {

    private var island: OverlayIsland? = null
    private val lastShown = HashMap<String, String>()   // 같은 알림 반복 표시 방지

    override fun onListenerConnected() {
        instance = this
        applySettings()
    }

    /** 설정이 바뀌었거나 권한을 방금 켰을 때 섬을 다시 맞춤 */
    fun applySettings() {
        val isl = ensureIsland() ?: return
        isl.post {
            isl.ringPad = (Prefs.ringPadDp(this) * resources.displayMetrics.density).toInt()
            isl.idlePill = Prefs.enabled(this) && Prefs.idlePill(this)
        }
    }

    /** 권한 상태와 상관없이 지금 섬이 있는지 */
    fun hasIsland() = ensureIsland() != null

    override fun onListenerDisconnected() {
        instance = null
        island?.detach()
        island = null
    }

    override fun onDestroy() {
        instance = null
        island?.detach()
        island = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Prefs.enabled(this)) return
        val pkg = sbn.packageName
        if (pkg != packageName && pkg !in Prefs.selected(this)) return

        val n = sbn.notification ?: return
        if (sbn.isOngoing) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appLabel(pkg)
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString() ?: ""
        if (title.isBlank() && text.isBlank()) return

        val sig = "$title|$text"
        if (lastShown[sbn.key] == sig) return
        lastShown[sbn.key] = sig
        if (lastShown.size > 200) lastShown.clear()

        val icon = n.getLargeIcon()?.loadDrawable(this) ?: appIcon(pkg)
        val pi = n.contentIntent
        show(IslandInfo(sbn.key, icon, title, text, trailing = appLabel(pkg), onTap = pi?.let { p -> { open(p) } }))
    }

    fun show(info: IslandInfo) {
        val isl = ensureIsland() ?: return
        isl.post { isl.alert(info, Prefs.durationMs(this)) }
    }

    private fun ensureIsland(): OverlayIsland? {
        island?.let { return it }
        if (!Settings.canDrawOverlays(this)) return null
        return try {
            OverlayIsland(this, getSystemService(WindowManager::class.java)).also {
                it.attach()
                island = it
                it.post {
                    it.ringPad = (Prefs.ringPadDp(this) * resources.displayMetrics.density).toInt()
                    it.idlePill = Prefs.enabled(this) && Prefs.idlePill(this)
                }
            }
        } catch (_: Exception) { null }
    }

    private fun open(pi: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val opts = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
                pi.send(this, 0, null, null, null, null, opts.toBundle())
            } else {
                pi.send()
            }
        } catch (_: Exception) {
        }
    }

    private fun appIcon(pkg: String) =
        try { packageManager.getApplicationIcon(pkg) } catch (_: Exception) { null }

    private fun appLabel(pkg: String): String =
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg }

    companion object {
        @Volatile var instance: NotiListener? = null

        fun isGranted(ctx: Context): Boolean {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
            return nm.isNotificationListenerAccessGranted(
                android.content.ComponentName(ctx, NotiListener::class.java)
            )
        }
    }
}
