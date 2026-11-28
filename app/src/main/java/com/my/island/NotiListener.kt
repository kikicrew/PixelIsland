package com.my.island

import android.app.Notification
import android.app.NotificationManager
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotiListener : NotificationListenerService() {

    companion object {
        // Notification.FLAG_PROMOTED_ONGOING (Android 16+). 없는 OS에서는 0
        private val FLAG_PROMOTED_ONGOING: Int =
            try { Notification::class.java.getField("FLAG_PROMOTED_ONGOING").getInt(null) } catch (_: Exception) { 0 }
    }

    private var controller: MediaController? = null
    private var mediaKey: String? = null

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = pushMedia()
        override fun onMetadataChanged(metadata: MediaMetadata?) = pushMedia()
        override fun onSessionDestroyed() = clearMedia()
    }

    override fun onListenerConnected() {
        try {
            activeNotifications?.forEach { handle(it, initial = true) }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() = clearMedia()

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn, initial = false)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key == mediaKey) clearMedia()
        IslandBus.endLive(sbn.key)
    }

    private fun handle(sbn: StatusBarNotification, initial: Boolean) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return

        // 1) 음악/영상 재생 알림
        val token = mediaToken(n)
        if (token != null) {
            if (controller?.sessionToken != token) {
                controller?.unregisterCallback(callback)
                controller = MediaController(this, token).also {
                    it.registerCallback(callback, Handler(Looper.getMainLooper()))
                }
                mediaKey = sbn.key
            }
            pushMedia()
            return
        }

        // 2) 진행 중 알림(다운로드, 배달, 타이머 등) → Live Activity처럼 표시
        val ex0 = n.extras
        val pMax = ex0.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val promoted = FLAG_PROMOTED_ONGOING != 0 && (n.flags and FLAG_PROMOTED_ONGOING) != 0
        if (sbn.isOngoing && (pMax > 0 || promoted)) {
            val p = if (pMax > 0) ex0.getInt(Notification.EXTRA_PROGRESS, 0) * 100 / pMax else -1
            val pc = p.coerceIn(-1, 100)
            val title = ex0.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appLabel(sbn.packageName)
            val text = ex0.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
            val shortText = shortCritical(n)
            IslandBus.live(
                IslandInfo(
                    sbn.key, appIcon(sbn.packageName), title, text,
                    contentIntent = n.contentIntent,
                    trailing = shortText ?: if (pc >= 0) "$pc%" else null,
                    progress = pc,
                )
            )
            return
        }

        // 3) 일반 알림 (새로 온 것, 소리 나는 것만)
        if (initial || sbn.isOngoing) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ranking = NotificationListenerService.Ranking()
        if (currentRanking.getRanking(sbn.key, ranking) &&
            ranking.importance < NotificationManager.IMPORTANCE_DEFAULT
        ) return

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appLabel(sbn.packageName)
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val icon = n.getLargeIcon()?.loadDrawable(this) ?: appIcon(sbn.packageName)
        IslandBus.alert(IslandInfo(sbn.key, icon, title, text, contentIntent = n.contentIntent))
    }

    private fun pushMedia() {
        val c = controller ?: return
        val md = c.metadata
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: appLabel(c.packageName)
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val bmp = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val art: Drawable? = bmp?.let { BitmapDrawable(resources, it) } ?: appIcon(c.packageName)
        IslandBus.media(
            IslandInfo("media", art, title, artist, media = c, isPlaying = playing, contentIntent = c.sessionActivity)
        )
    }

    private fun clearMedia() {
        controller?.unregisterCallback(callback)
        controller = null
        mediaKey = null
        IslandBus.media(null)
    }

    /** Android 16의 상태바 칩 글자(setShortCriticalText). API가 없으면 null */
    private fun shortCritical(n: Notification): String? =
        try {
            n.javaClass.getMethod("getShortCriticalText").invoke(n)?.toString()
        } catch (_: Exception) { null }

    @Suppress("DEPRECATION")
    private fun mediaToken(n: Notification): MediaSession.Token? {
        val ex = n.extras ?: return null
        return if (Build.VERSION.SDK_INT >= 33) {
            ex.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            ex.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        }
    }

    private fun appIcon(pkg: String): Drawable? =
        try { packageManager.getApplicationIcon(pkg) } catch (_: Exception) { null }

    private fun appLabel(pkg: String): String =
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg }
}
