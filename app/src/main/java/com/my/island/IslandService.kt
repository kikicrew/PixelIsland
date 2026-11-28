package com.my.island

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager

class IslandService : Service() {

    private var island: IslandView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var media: IslandInfo? = null
    private var alert: IslandInfo? = null

    private val clearAlert = Runnable {
        alert = null
        val next = background()
        if (next != null) island?.show(next, expand = false) else island?.hide()
    }

    /** 알림이 없을 때 섬에 머무를 내용: 최근 Live Activity > 재생 중인 음악 */
    private fun background(): IslandInfo? =
        IslandBus.lives.values.lastOrNull() ?: media?.takeIf { it.isPlaying }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf(); return
        }
        val wm = getSystemService(WindowManager::class.java)
        val view = IslandView(this, wm)
        // iOS와 동일: 탭 = 앱 열기(펼쳐져 있으면 접기), 길게 누르기 = 펼치기
        view.onTap = {
            val pi = view.currentInfo()?.contentIntent
            if (view.mode == IslandView.Mode.EXPANDED || pi == null) view.toggle() else open(pi)
        }
        view.onHold = { if (view.mode != IslandView.Mode.EXPANDED) view.toggle() }
        view.attach()
        island = view

        IslandBus.onMedia = { info ->
            media = info
            if (alert == null) render()
        }
        IslandBus.onAlert = { info ->
            alert = info
            handler.removeCallbacks(clearAlert)
            handler.postDelayed(clearAlert, 4000)
            island?.show(info, expand = true)
        }
        IslandBus.onLive = { if (alert == null) render() }
        IslandBus.onLiveEnd = { if (alert == null) render() }
        media = IslandBus.lastMedia
        render()
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun render() {
        val next = background()
        if (next != null) island?.show(next, expand = null) else island?.hide()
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
        island?.let { if (it.mode == IslandView.Mode.EXPANDED) it.toggle() }
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Pixel Island 실행 상태", NotificationManager.IMPORTANCE_MIN)
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.star_on)
            .setContentTitle("Pixel Island 실행 중")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(clearAlert)
        IslandBus.onMedia = null
        IslandBus.onAlert = null
        IslandBus.onLive = null
        IslandBus.onLiveEnd = null
        island?.detach()
        island = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "island"
        @Volatile var running = false
    }
}
