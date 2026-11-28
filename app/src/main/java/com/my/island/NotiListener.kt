package com.my.island

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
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

    // ---------- 음악 ----------
    private val main = Handler(Looper.getMainLooper())
    private var sessions: MediaSessionManager? = null
    private val controllers = mutableListOf<MediaController>()
    private var lastController: MediaController? = null
    private var artCacheKey: Any? = null
    private var artCache: Pair<Bitmap?, Int>? = null
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        watch(list ?: emptyList())
    }
    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = pushMedia()
        override fun onMetadataChanged(metadata: MediaMetadata?) = pushMedia()
        override fun onSessionDestroyed() = pushMedia()
    }
    // 일시정지 후 이 시간이 지나면 섬에서 음악을 내림 (아이폰처럼)
    private val clearPaused = Runnable { lastController = null; island?.setMedia(null) }

    override fun onListenerConnected() {
        instance = this
        applySettings()
        try {
            val msm = getSystemService(MediaSessionManager::class.java)
            val cn = ComponentName(this, NotiListener::class.java)
            msm.addOnActiveSessionsChangedListener(sessionsChanged, cn, main)
            sessions = msm
            watch(msm.getActiveSessions(cn))
        } catch (_: Exception) {
        }
    }

    private fun watch(list: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(mediaCallback) }
        controllers.clear()
        list.forEach {
            it.registerCallback(mediaCallback, main)
            controllers.add(it)
        }
        pushMedia()
    }

    /** 지금 재생 중인 음악을 골라 섬에 전달 */
    private fun pushMedia() {
        val isl = ensureIsland() ?: return
        if (!Prefs.enabled(this) || !Prefs.music(this)) {
            isl.post { isl.setMedia(null) }
            return
        }
        val playing = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        val c = playing ?: lastController?.let { last ->
            controllers.firstOrNull { it.sessionToken == last.sessionToken }
        }
        main.removeCallbacks(clearPaused)
        if (c == null) {
            lastController = null
            isl.post { isl.setMedia(null) }
            return
        }
        lastController = c
        if (playing == null) main.postDelayed(clearPaused, 8000)
        val state = toState(c)
        isl.post { isl.setMedia(state) }
    }

    private fun toState(c: MediaController): MediaState {
        val md = c.metadata
        val ps = c.playbackState
        val bmp = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        // 앨범아트가 바뀔 때만 색을 다시 계산
        if (artCacheKey !== bmp) {
            artCacheKey = bmp
            artCache = bmp to accentOf(bmp)
        }
        return MediaState(
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: appLabel(c.packageName),
            artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
            art = bmp,
            appIcon = appIcon(c.packageName),
            accent = artCache?.second ?: Color.WHITE,
            playing = ps?.state == PlaybackState.STATE_PLAYING,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            positionMs = ps?.position ?: 0L,
            positionAt = ps?.lastPositionUpdateTime ?: android.os.SystemClock.elapsedRealtime(),
            speed = ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            controller = c,
            open = c.sessionActivity,
        )
    }

    /** 앨범아트의 대표색을 밝게 만들어 파형 색으로 사용 */
    private fun accentOf(bmp: Bitmap?): Int {
        if (bmp == null || bmp.isRecycled) return Color.WHITE
        return try {
            val small = Bitmap.createScaledBitmap(bmp.copy(Bitmap.Config.ARGB_8888, false), 8, 8, true)
            var r = 0; var g = 0; var b = 0; var n = 0
            for (x in 0 until 8) for (y in 0 until 8) {
                val px = small.getPixel(x, y)
                val hsv = FloatArray(3)
                Color.colorToHSV(px, hsv)
                if (hsv[1] < 0.2f) continue          // 회색·흰색·검은색은 건너뜀
                r += Color.red(px); g += Color.green(px); b += Color.blue(px); n++
            }
            if (n == 0) return Color.WHITE
            val hsv = FloatArray(3)
            Color.colorToHSV(Color.rgb(r / n, g / n, b / n), hsv)
            hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
            hsv[2] = hsv[2].coerceAtLeast(0.85f)     // 검은 섬 위에서 잘 보이게 밝게
            Color.HSVToColor(hsv)
        } catch (_: Exception) { Color.WHITE }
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
        stopMedia()
        island?.detach()
        island = null
    }

    private fun stopMedia() {
        try { sessions?.removeOnActiveSessionsChangedListener(sessionsChanged) } catch (_: Exception) {}
        controllers.forEach { it.unregisterCallback(mediaCallback) }
        controllers.clear()
        main.removeCallbacks(clearPaused)
    }

    /** 음악 표시 설정을 바꿨을 때 */
    fun refreshMedia() = pushMedia()

    override fun onDestroy() {
        instance = null
        stopMedia()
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
        // 음악 플레이어 알림은 알림 카드 대신 음악 표시로 처리
        if (n.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) return
        if (n.category == Notification.CATEGORY_TRANSPORT) return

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
                it.pendingIntentSender = { pi -> open(pi) }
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
