package com.my.island

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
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
        HeadsUp.guardCrash(this)
        watchOverlayPermission()
        applySettings()
        try {
            val msm = getSystemService(MediaSessionManager::class.java)
            val cn = ComponentName(this, NotiListener::class.java)
            msm.addOnActiveSessionsChangedListener(sessionsChanged, cn, main)
            sessions = msm
            watch(msm.getActiveSessions(cn))
        } catch (_: Exception) {
        }
        // 이미 떠 있는 진행 중 알림(타이머 등) 불러오기
        try { activeNotifications?.forEach { trackActivity(it) } } catch (_: Exception) {}
        try { updateStatusLeft() } catch (_: Exception) {}
        rescanUrgent()
        startEvents()
    }

    // ======================= 진행 중 작업 (타이머·다운로드·내비·통화) =======================

    private val shownActivities = HashSet<String>()

    /** 진행 중인 작업이면 섬에 등록하고 true */
    private fun trackActivity(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        if (!sbn.isOngoing) return false
        if (sbn.packageName == packageName) return false
        if (sbn.packageName == "android" || sbn.packageName == "com.android.systemui") return false
        val ex = n.extras ?: return false
        if (ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) return false

        val max = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indet = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val promoted = PROMOTED_FLAG != 0 && (n.flags and PROMOTED_FLAG) != 0
        val cat = n.category
        val looksLive = isUrgent(n) || max > 0 || indet || chrono || promoted ||
            cat == Notification.CATEGORY_NAVIGATION || cat == Notification.CATEGORY_CALL ||
            cat == Notification.CATEGORY_STOPWATCH || cat == Notification.CATEGORY_PROGRESS
        if (!looksLive) return false
        if (!Prefs.enabled(this) || !Prefs.activities(this)) return true   // 진행 중이지만 표시 꺼짐

        val progress = if (max > 0) (ex.getInt(Notification.EXTRA_PROGRESS, 0) * 100 / max).coerceIn(0, 100) else -1
        // Android 17 MetricStyle(시계 타이머 등): 남은 시간·값이 android.metrics 안에만 있음
        val metric = readMetric(ex)
        val chronoBase = if (chrono) n.`when` else metric?.chronoBase
        val countDown = if (chrono) ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false) else metric?.countDown ?: false
        val accent = when {
            cat == Notification.CATEGORY_CALL -> PixelStyle.GREEN
            chronoBase != null -> PixelStyle.accent3(this)
            n.color != 0 && n.color != Notification.COLOR_DEFAULT -> brighten(n.color)
            else -> PixelStyle.accent(this)
        }
        val a = ActivityState(
            key = sbn.key,
            pkg = sbn.packageName,
            icon = appIcon(sbn.packageName),
            title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }
                ?: metric?.label ?: appLabel(sbn.packageName),
            text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
                ?: metric?.label?.let { appLabel(sbn.packageName) } ?: "",
            progress = progress,
            indeterminate = indet,
            chronoBase = chronoBase,
            countDown = countDown,
            shortText = shortCritical(n) ?: metric?.text,
            accent = accent,
            open = n.contentIntent,
            actions = actionsOf(n),
        )
        shownActivities.add(sbn.key)
        val isl = ensureIsland() ?: return true
        isl.post { isl.setActivity(a) }
        return true
    }

    private fun untrackActivity(key: String) {
        if (!shownActivities.remove(key)) return
        val isl = island ?: return
        isl.post { isl.removeActivity(key) }
    }

    /** Android 16의 상태바 칩 글자 */
    private fun shortCritical(n: Notification): String? =
        try { n.javaClass.getMethod("getShortCriticalText").invoke(n)?.toString()?.takeIf { it.isNotBlank() } } catch (_: Exception) { null }

    /** MetricStyle 알림의 첫 번째 값 (이름, 흐르는 시간 또는 고정 글자) */
    private data class Metric(val label: String?, val chronoBase: Long?, val countDown: Boolean, val text: String?)

    @Suppress("DEPRECATION")
    private fun readMetric(ex: android.os.Bundle): Metric? = try {
        val first = (ex.get("android.metrics") as? List<*>)?.firstOrNull() as? android.os.Bundle
        first?.let { m ->
            val label = m.getCharSequence("label")?.toString()?.takeIf { it.isNotBlank() }
            val v = m.get("value") as? android.os.Bundle ?: android.os.Bundle.EMPTY
            val keys = v.keySet()
            val down = v.getBoolean("countDown", false)
            // 흐르는 시간이면 기준 시각을 벽시계 시각으로 바꿔 둠. 멈춘 시간·숫자 같은 고정 값은 글자로
            val base = if ("zeroElapsedRealtime" in keys)
                System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - v.getLong("zeroElapsedRealtime"))
            else null
            val paused = keys.firstOrNull { it.contains("paused", true) }?.let { k -> v.get(k) as? Long }
            val fixed = when {
                paused != null -> fmtDuration(paused)
                base == null -> keys.filterNot { it.startsWith("_") || it == "format" || it == "countDown" }
                    .firstNotNullOfOrNull { k -> v.get(k)?.takeIf { it is CharSequence || it is Number }?.toString() }
                else -> null
            }
            Metric(label, if (paused == null) base else null, down, fixed)
        }
    } catch (_: Exception) { null }

    private fun fmtDuration(ms: Long): String {
        val s = kotlin.math.abs(ms) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** 검은 섬 위에서 잘 보이게 밝게 */
    private fun brighten(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[2] = hsv[2].coerceAtLeast(0.85f)
        hsv[1] = hsv[1].coerceAtMost(0.85f)
        return Color.HSVToColor(hsv)
    }

    // ======================= 시스템 이벤트 (무음·이어폰·잠금 해제) =======================

    private var eventsOn = false
    private var audioReady = false
    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (isInitialStickyBroadcast) return
            // 화면이 꺼지면 애니메이션을 멈춰 배터리 절약
            if (i.action == Intent.ACTION_SCREEN_OFF || i.action == Intent.ACTION_SCREEN_ON) {
                val on = i.action == Intent.ACTION_SCREEN_ON
                island?.let { isl -> isl.post { isl.setScreenOn(on) } }
                return
            }
            if (!Prefs.enabled(this@NotiListener) || !Prefs.events(this@NotiListener)) return
            when (i.action) {
                Intent.ACTION_USER_PRESENT -> if (Prefs.unlock(this@NotiListener)) {
                    event(EventInfo("", "", Color.WHITE, kind = EventInfo.UNLOCK), 1200)
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> when (i.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)) {
                    AudioManager.RINGER_MODE_SILENT -> event(EventInfo(getString(R.string.ev_silent), getString(R.string.ev_on), PixelStyle.accent3(this@NotiListener), icon = R.drawable.ic_bell_off))
                    AudioManager.RINGER_MODE_VIBRATE -> event(EventInfo(getString(R.string.ev_vibrate), getString(R.string.ev_on), PixelStyle.accent2(this@NotiListener), icon = R.drawable.ic_vibration))
                    AudioManager.RINGER_MODE_NORMAL -> event(EventInfo(getString(R.string.ev_sound), getString(R.string.ev_on), PixelStyle.accent(this@NotiListener), icon = R.drawable.ic_bell))
                }
            }
        }
    }

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (!audioReady) return           // 처음 등록할 때 이미 연결된 기기 목록은 무시
            if (!Prefs.enabled(this@NotiListener) || !Prefs.events(this@NotiListener)) return
            added.firstOrNull { isHeadset(it) }?.let { d ->
                val name = d.productName?.toString()?.takeIf { it.isNotBlank() } ?: getString(R.string.ev_earphones)
                event(EventInfo(name, getString(R.string.connected), PixelStyle.accent(this@NotiListener), icon = R.drawable.ic_headphones))
            }
        }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (!Prefs.enabled(this@NotiListener) || !Prefs.events(this@NotiListener)) return
            if (removed.any { isHeadset(it) }) event(EventInfo(getString(R.string.ev_earphones), getString(R.string.ev_disconnected), PixelStyle.faint(this@NotiListener), icon = R.drawable.ic_headphones))
        }
    }

    private fun isHeadset(d: AudioDeviceInfo): Boolean = d.isSink && when (d.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> true
        else -> Build.VERSION.SDK_INT >= 31 && (d.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
    }

    private fun event(e: EventInfo, ms: Long = 2200) {
        val isl = ensureIsland() ?: return
        isl.post { isl.event(e, ms) }
    }

    private fun startEvents() {
        if (eventsOn) return
        eventsOn = true
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(systemReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(systemReceiver, f)
        audioReady = false
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(audioCallback, main)
        main.postDelayed({ audioReady = true }, 1500)
    }

    private fun stopEvents() {
        if (!eventsOn) return
        eventsOn = false
        try { unregisterReceiver(systemReceiver) } catch (_: Exception) {}
        try { getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(audioCallback) } catch (_: Exception) {}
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
        try { pushMediaInner() } catch (_: Exception) {}
    }

    private fun pushMediaInner() {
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
        if (bmp == null || bmp.isRecycled) return PixelStyle.accent(this)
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
            if (n == 0) return PixelStyle.accent(this)
            val hsv = FloatArray(3)
            Color.colorToHSV(Color.rgb(r / n, g / n, b / n), hsv)
            hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
            hsv[2] = hsv[2].coerceAtLeast(0.85f)     // 검은 섬 위에서 잘 보이게 밝게
            Color.HSVToColor(hsv)
        } catch (_: Exception) { Color.WHITE }
    }

    /** 설정이 바뀌었거나 권한을 방금 켰을 때 섬을 다시 맞춤 */
    fun applySettings() {
        val isl = ensureIsland()
        if (isl == null) { HeadsUp.restore(this); return }   // 섬을 못 그리면 팝업을 꺼 두면 안 됨
        isl.post {
            val d = resources.displayMetrics.density
            isl.ringPad = (Prefs.ringPadDp(this) * d).toInt()
            isl.idlePill = Prefs.enabled(this) && Prefs.idlePill(this)
            isl.glow = Prefs.glow(this)
            isl.musicText = Prefs.musicText(this)
            isl.cardW = (Prefs.cardWdp(this) * d).toInt()
            isl.cardMinH = (Prefs.cardHdp(this) * d).toInt()
            isl.cardDrop = (Prefs.cardDropDp(this) * d).toInt()
            isl.leftPct = Prefs.leftPct(this) / 100f
            isl.rightPct = Prefs.rightPct(this) / 100f
            isl.customW = (Prefs.idleWdp(this) * d).toInt()
            isl.customH = (Prefs.idleHdp(this) * d).toInt()
            HeadsUp.apply(this, !isl.isHidden)
        }
    }

    private var overlayWatcher: android.app.AppOpsManager.OnOpChangedListener? = null

    /** '다른 앱 위에 표시'를 끄면 섬이 사라지므로 팝업을 바로 되돌림. 다시 켜면 섬도 다시 */
    private fun watchOverlayPermission() {
        if (overlayWatcher != null) return
        val w = android.app.AppOpsManager.OnOpChangedListener { _, _ ->
            main.postDelayed({
                if (instance == null) return@postDelayed
                if (!Settings.canDrawOverlays(this)) {
                    island?.detach()
                    island = null
                }
                applySettings()
            }, 300)
        }
        overlayWatcher = w
        getSystemService(android.app.AppOpsManager::class.java)
            .startWatchingMode(android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, w)
    }

    private fun unwatchOverlayPermission() {
        overlayWatcher?.let { getSystemService(android.app.AppOpsManager::class.java).stopWatchingMode(it) }
        overlayWatcher = null
    }

    /** 권한 상태와 상관없이 지금 섬이 있는지 */
    fun hasIsland() = ensureIsland() != null

    override fun onListenerDisconnected() {
        instance = null
        HeadsUp.restore(this)          // 섬이 없으면 시스템 팝업을 되돌려야 알림을 놓치지 않음
        stopAll()
        island?.detach()
        island = null
    }

    private fun stopAll() {
        stopMedia()
        stopEvents()
        unwatchOverlayPermission()
        shownActivities.clear()
        urgentKeys.clear(); urgentClosed.clear(); urgentSkipped.clear()
    }

    private fun stopMedia() {
        try { sessions?.removeOnActiveSessionsChangedListener(sessionsChanged) } catch (_: Exception) {}
        controllers.forEach { it.unregisterCallback(mediaCallback) }
        controllers.clear()
        main.removeCallbacks(clearPaused)
    }

    /** 음악·진행 작업 표시 설정을 바꿨을 때 */
    fun refreshMedia() {
        pushMedia()
        val isl = island
        if (isl != null && !(Prefs.enabled(this) && Prefs.activities(this))) {
            shownActivities.toList().forEach { untrackActivity(it) }
        } else {
            try { activeNotifications?.forEach { trackActivity(it) } } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        instance = null
        HeadsUp.restore(this)
        stopAll()
        island?.detach()
        island = null
        super.onDestroy()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        try { untrackActivity(sbn.key) } catch (_: Exception) {}
        try { endUrgent(sbn.key) } catch (_: Exception) {}
        try { updateStatusLeft() } catch (_: Exception) {}
    }

    // 다른 앱 알림은 형식이 제각각이라, 하나가 이상해도 앱 전체가 멈추지 않게 감쌈
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try { updateStatusLeft() } catch (_: Exception) {}
        try { handlePosted(sbn) } catch (_: Exception) {}
    }

    // ======================= 상태바 왼쪽 자리 계산 =======================

    /**
     * 상태바 왼쪽(시계 + 시스템 칩 + 알림 아이콘)이 어디까지 차 있는지 추정해 섬에 알려 줌.
     * 다른 앱은 상태바 아이콘 위치를 알 수 없어서, 알림 목록으로 무엇이 떠 있을지 계산함.
     * Pixel 8 Pro에서 잰 값: 시계는 28dp에서 시작, 칩은 6dp 간격·아이콘과 여백 약 34dp + 글자.
     */
    private fun updateStatusLeft() {
        val isl = island ?: return
        val list = try { activeNotifications } catch (_: Exception) { null } ?: return
        val dm = resources.displayMetrics
        fun dp(v: Float) = v * dm.density
        val paint = android.graphics.Paint().apply {
            textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 15f, dm)
            typeface = PixelStyle.text(500)
        }
        var x = dp(28f) + paint.measureText("00:00")          // 시계
        var chips = 0
        var icons = 0
        val rank = NotificationListenerService.Ranking()
        for (sbn in list) {
            val n = sbn.notification ?: continue
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) continue
            val promoted = PROMOTED_FLAG != 0 && (n.flags and PROMOTED_FLAG) != 0
            val call = sbn.isOngoing && n.category == Notification.CATEGORY_CALL
            if ((promoted || call) && chips < 2) {             // 시계 옆 칩 (타이머·통화 등)
                chips++
                x += dp(6f) + dp(34f) + paint.measureText(chipText(n))
                continue
            }
            if (sbn.packageName == packageName) continue
            // 소리 나는 알림만 상태바에 아이콘이 뜸 (조용한 알림은 숨김이 기본)
            if (currentRanking?.getRanking(sbn.key, rank) == true &&
                rank.importance >= android.app.NotificationManager.IMPORTANCE_DEFAULT) icons++
        }
        if (icons > 0) x += dp(6f) + kotlin.math.min(icons, 3) * dp(20f)
        x += dp(6f)                                            // 섬과 사이 여유
        val used = x.toInt()
        isl.post { isl.leftUsed = used }
    }

    /** 칩에 보일 글자: 앱이 정한 짧은 글자, 흐르는 시간이면 "00:00" 길이 */
    private fun chipText(n: Notification): String {
        shortCritical(n)?.let { return it }
        val ex = n.extras ?: return ""
        val m = readMetric(ex)
        if (ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) || m?.chronoBase != null) return "00:00"
        return m?.text ?: ""
    }

    // ======================= 급한 알림 (수신 전화·알람·타이머 종료) =======================

    private val urgentKeys = HashSet<String>()
    private val urgentClosed = HashSet<String>()      // 사용자가 카드를 닫음 → 작은 섬으로만
    private val urgentSkipped = HashSet<String>()     // 잠금 화면에서 시작됨 → 앱의 전체 화면이 대신 뜸

    /** 지금 울리는 중인지: 전체화면 인텐트가 있거나 수신 전화. 이미 받은 통화(callType 2)는 아님 */
    private fun isUrgent(n: Notification): Boolean {
        val callType = n.extras?.getInt("android.callType", 0) ?: 0
        if (callType == 2) return false
        return n.fullScreenIntent != null || callType == 1 || callType == 3
    }

    /** 이미 떠 있는 알림 중 아직 울리는 것을 다시 섬에 */
    private fun rescanUrgent() {
        if (!Prefs.enabled(this)) return
        try { activeNotifications?.forEach { handleUrgent(it) } } catch (_: Exception) {}
    }

    /** 카드를 밀어 닫았는데 아직 울리면 작은 섬으로 남겨 다시 펼칠 수 있게 */
    private fun onUrgentClosed(key: String) {
        urgentClosed.add(key)
        main.postDelayed({
            try { activeNotifications?.firstOrNull { it.key == key }?.let { trackActivity(it) } } catch (_: Exception) {}
        }, 700)
    }

    /**
     * 전체화면 인텐트가 있는 알림(전화 수신, 울리는 알람·타이머)은 원래 화면 위 팝업으로 뜸.
     * 시스템 팝업을 꺼 두었으면 이걸 놓치지 않도록, 고른 앱이 아니어도 섬에 버튼과 함께 계속 띄움.
     */
    private fun handleUrgent(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        if (!isUrgent(n)) {
            endUrgent(sbn.key)                   // 전화를 받아 일반 통화 알림으로 바뀐 경우
            return false
        }
        if (!HeadsUp.suppressed(this) || sbn.packageName == packageName) return false
        if (sbn.key in urgentClosed || sbn.key in urgentSkipped) return false
        val isl = ensureIsland() ?: return false
        if (isl.isHidden) return false
        // 잠겨 있거나 화면이 꺼져 있으면 앱의 전체 화면이 뜨므로 그 위를 가리지 않음
        if (sbn.key !in urgentKeys &&
            (!getSystemService(android.os.PowerManager::class.java).isInteractive ||
                getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked)) {
            urgentSkipped.add(sbn.key)
            return false
        }
        // 방해 금지로 막힌 전화는 원래 팝업도 안 뜸
        val rank = NotificationListenerService.Ranking()
        if (currentRanking?.getRanking(sbn.key, rank) == true && !rank.matchesInterruptionFilter()) return false
        if (shownActivities.contains(sbn.key)) untrackActivity(sbn.key)
        val ex = n.extras
        val pkg = sbn.packageName
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }
            ?: (ex.get("android.callPerson") as? android.app.Person)?.name?.toString()
            ?: appLabel(pkg)
        val text = (ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() })
            ?: readMetric(ex)?.label ?: ""
        val icon = n.getLargeIcon()?.loadDrawable(this) ?: appIcon(pkg)
        val tap = n.contentIntent ?: n.fullScreenIntent
        show(
            IslandInfo(sbn.key, icon, title, text, trailing = appLabel(pkg),
                onTap = tap?.let { t -> { open(t) } }, actions = actionsOf(n, urgent = true), sticky = true)
        )
        urgentKeys.add(sbn.key)
        return true
    }

    private fun endUrgent(key: String) {
        urgentClosed.remove(key)
        urgentSkipped.remove(key)
        if (!urgentKeys.remove(key)) return
        val isl = island ?: return
        isl.post { isl.dismissAlert(key) }
    }

    /**
     * 카드에 넣을 버튼: 글을 써야 하는 답장 같은 건 빼고.
     * CallStyle(전화)은 받기·거절이 actions가 아니라 extras에 들어 있어 따로 꺼냄.
     */
    @Suppress("DEPRECATION")
    private fun actionsOf(n: Notification, urgent: Boolean = false): List<Pair<String, PendingIntent>> {
        val ex = n.extras
        val call = buildList {
            (ex.get("android.declineIntent") as? PendingIntent)?.let { add(getString(R.string.decline) to it) }
            (ex.get("android.hangUpIntent") as? PendingIntent)?.let { add(getString(R.string.hang_up) to it) }
            (ex.get("android.answerIntent") as? PendingIntent)?.let { add(getString(R.string.answer) to it) }
        }
        if (call.isNotEmpty()) return call
        return n.actions.orEmpty()
            .filter { it.actionIntent != null && it.remoteInputs.isNullOrEmpty() && !it.title.isNullOrBlank() }
            .map { it.title.toString() to it.actionIntent }
            .take(if (urgent) 3 else 2)
    }

    private fun handlePosted(sbn: StatusBarNotification) {
        if (Prefs.enabled(this) && handleUrgent(sbn)) return
        if (trackActivity(sbn)) return
        if (shownActivities.contains(sbn.key)) untrackActivity(sbn.key)   // 진행이 끝난 알림
        if (!Prefs.enabled(this)) return
        val pkg = sbn.packageName
        if (pkg != packageName && pkg !in Prefs.selected(this)) return

        val n = sbn.notification ?: return
        if (sbn.isOngoing) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // 음악 플레이어 알림은 알림 카드 대신 음악 표시로 처리
        if (n.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) return
        if (n.category == Notification.CATEGORY_TRANSPORT) return

        // 화면이 꺼져 있으면 띄우지 않음 (켰을 때 지난 알림이 몰려 나오지 않게)
        if (!getSystemService(android.os.PowerManager::class.java).isInteractive) return
        // 방해 금지 모드에서 막힌 알림, 무음(조용히) 알림은 섬에 띄우지 않음
        val rank = NotificationListenerService.Ranking()
        if (currentRanking?.getRanking(sbn.key, rank) == true) {
            if (!rank.matchesInterruptionFilter()) return
            if (Prefs.skipQuiet(this) && rank.importance < android.app.NotificationManager.IMPORTANCE_DEFAULT) return
        }

        val ex = n.extras
        val msg = lastMessage(ex)                       // 카톡 같은 대화형 알림은 보낸 사람 + 마지막 메시지
        val convo = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val title = msg?.first ?: ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appLabel(pkg)
        val text = msg?.second
            ?: (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString()
            ?: ""
        if (title.isBlank() && text.isBlank()) return
        val sub = if (!convo.isNullOrBlank() && convo != title) convo else appLabel(pkg)

        // 키워드를 정해 두었으면 그 단어가 들어간 알림만
        val kws = Prefs.keywords(this)
        if (kws.isNotEmpty() && kws.none { k -> title.contains(k, true) || text.contains(k, true) }) return

        val sig = "$title|$text"
        if (lastShown[sbn.key] == sig) return
        lastShown[sbn.key] = sig
        if (lastShown.size > 200) lastShown.clear()

        val icon = n.getLargeIcon()?.loadDrawable(this) ?: appIcon(pkg)
        val pi = n.contentIntent
        // 입력창이 필요 없는 알림 버튼만 (예: 읽음 표시, 좋아요). 답장처럼 글을 써야 하는 건 제외
        val actions = actionsOf(n)
        // 이 앱은 '내용 숨기기'로 해 두었으면 보낸 사람(제목)만 보이고 내용은 가림
        val shownText = if (pkg in Prefs.hiddenApps(this)) getString(R.string.hidden_msg) else text
        show(IslandInfo(sbn.key, icon, title, shownText, trailing = sub, onTap = pi?.let { p -> { open(p) } }, actions = actions))
    }

    /** MessagingStyle 알림에서 (보낸 사람, 마지막 메시지) */
    @Suppress("DEPRECATION")
    private fun lastMessage(ex: android.os.Bundle): Pair<String?, String>? {
        val arr = try { ex.getParcelableArray(Notification.EXTRA_MESSAGES) } catch (_: Exception) { null }
        val last = arr?.lastOrNull() as? android.os.Bundle ?: return null
        val text = last.getCharSequence("text")?.toString() ?: return null
        val person = try {
            if (Build.VERSION.SDK_INT >= 33) last.getParcelable("sender_person", android.app.Person::class.java)
            else last.getParcelable<android.app.Person>("sender_person")
        } catch (_: Exception) { null }
        val sender = person?.name?.toString() ?: last.getCharSequence("sender")?.toString()
        return sender to text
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
                // 전체화면·가로에서 섬이 숨으면 시스템 팝업을 다시 켜서 알림을 놓치지 않게
                it.onHiddenChanged = { h ->
                    HeadsUp.apply(this, !h)
                    if (!h) main.postDelayed({ rescanUrgent() }, 300)   // 아직 울리는 전화·알람이면 다시 띄움
                }
                it.onStickyClosed = { key -> onUrgentClosed(key) }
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

        /** Notification.FLAG_PROMOTED_ONGOING (Android 16+), 없으면 0 */
        private val PROMOTED_FLAG: Int =
            try { Notification::class.java.getField("FLAG_PROMOTED_ONGOING").getInt(null) } catch (_: Exception) { 0 }

        fun isGranted(ctx: Context): Boolean {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
            return nm.isNotificationListenerAccessGranted(
                android.content.ComponentName(ctx, NotiListener::class.java)
            )
        }
    }
}
