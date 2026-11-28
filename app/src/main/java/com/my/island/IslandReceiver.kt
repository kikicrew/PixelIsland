package com.my.island

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build

/**
 * 다른 앱이 섬에 직접 내용을 띄우는 입구 (ActivityKit 비슷한 역할)
 *
 * action:
 *   com.my.island.START   Live Activity 시작/갱신 (같은 id면 갱신)
 *   com.my.island.END     Live Activity 종료
 *   com.my.island.ALERT   4초 동안 펼쳐졌다 사라지는 알림
 *
 * extras: id, title, text, trailing, progress(0~100), icon(Icon), tap(PendingIntent)
 */
class IslandReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val sender = intent.getStringExtra(EXTRA_SENDER) ?: "app"
        val id = sender + ":" + (intent.getStringExtra(EXTRA_ID) ?: "default")

        when (intent.action) {
            ACTION_END -> {
                IslandBus.endLive(id)
                return
            }
            ACTION_START, ACTION_ALERT -> Unit
            else -> return
        }

        val icon = parcel(intent, EXTRA_ICON, Icon::class.java)?.loadDrawable(context)
            ?: try { context.packageManager.getApplicationIcon(sender) } catch (_: Exception) { null }

        val info = IslandInfo(
            key = id,
            icon = icon,
            title = intent.getStringExtra(EXTRA_TITLE) ?: "",
            text = intent.getStringExtra(EXTRA_TEXT) ?: "",
            contentIntent = parcel(intent, EXTRA_TAP, PendingIntent::class.java),
            trailing = intent.getStringExtra(EXTRA_TRAILING),
            progress = intent.getIntExtra(EXTRA_PROGRESS, -1).coerceIn(-1, 100),
        )

        if (intent.action == ACTION_ALERT) IslandBus.alert(info) else IslandBus.live(info)
    }

    @Suppress("DEPRECATION")
    private fun <T : android.os.Parcelable> parcel(i: Intent, key: String, cls: Class<T>): T? =
        try {
            if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(key, cls)
            else i.getParcelableExtra<T>(key)
        } catch (_: Exception) { null }

    companion object {
        const val ACTION_START = "com.my.island.START"
        const val ACTION_END = "com.my.island.END"
        const val ACTION_ALERT = "com.my.island.ALERT"
        const val EXTRA_SENDER = "sender"
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_TRAILING = "trailing"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_ICON = "icon"
        const val EXTRA_TAP = "tap"
    }
}
