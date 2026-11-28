package com.my.island

import android.content.Context

/** 설정 저장: 켜기/끄기, 알림을 받을 앱 목록, 표시 시간 */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("island", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = sp(ctx).getBoolean("enabled", true)
    fun setEnabled(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("enabled", on).apply()

    fun selected(ctx: Context): Set<String> = sp(ctx).getStringSet("apps", emptySet()) ?: emptySet()
    fun setSelected(ctx: Context, pkg: String, on: Boolean) {
        val s = selected(ctx).toMutableSet()
        if (on) s.add(pkg) else s.remove(pkg)
        sp(ctx).edit().putStringSet("apps", s).apply()
    }

    fun idlePill(ctx: Context) = sp(ctx).getBoolean("idle", true)
    fun setIdlePill(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("idle", on).apply()

    /** 카메라 주변 여백 (dp) */
    fun ringPadDp(ctx: Context) = sp(ctx).getInt("ringPad", 3)
    fun setRingPadDp(ctx: Context, dp: Int) = sp(ctx).edit().putInt("ringPad", dp).apply()

    fun music(ctx: Context) = sp(ctx).getBoolean("music", true)
    fun setMusic(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("music", on).apply()

    fun activities(ctx: Context) = sp(ctx).getBoolean("activities", true)
    fun setActivities(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("activities", on).apply()

    fun events(ctx: Context) = sp(ctx).getBoolean("events", true)
    fun setEvents(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("events", on).apply()

    /** 조용히(무음) 오는 알림은 섬에 띄우지 않기 */
    fun skipQuiet(ctx: Context) = sp(ctx).getBoolean("skipQuiet", true)
    fun setSkipQuiet(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("skipQuiet", on).apply()

    fun durationMs(ctx: Context) = sp(ctx).getLong("duration", 4000L)
    fun setDurationMs(ctx: Context, ms: Long) = sp(ctx).edit().putLong("duration", ms).apply()
}
