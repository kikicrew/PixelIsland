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

    /** 잠금 해제할 때 자물쇠 애니메이션 */
    fun unlock(ctx: Context) = sp(ctx).getBoolean("unlock", true)
    fun setUnlock(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("unlock", on).apply()

    /** 섬 테두리·배경 색 효과 */
    fun glow(ctx: Context) = sp(ctx).getBoolean("glow", true)
    fun setGlow(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("glow", on).apply()

    /** 내용을 숨길 앱 (보낸 사람만 보임) */
    fun hiddenApps(ctx: Context): Set<String> = sp(ctx).getStringSet("hiddenApps", emptySet()) ?: emptySet()
    fun setHidden(ctx: Context, pkg: String, on: Boolean) {
        val s = hiddenApps(ctx).toMutableSet()
        if (on) s.add(pkg) else s.remove(pkg)
        sp(ctx).edit().putStringSet("hiddenApps", s).apply()
    }

    /** 이 단어가 들어간 알림만 띄우기 (쉼표로 구분, 비우면 전체) */
    fun keywordsRaw(ctx: Context) = sp(ctx).getString("keywords", "") ?: ""
    fun keywords(ctx: Context) = keywordsRaw(ctx).split(",").map { it.trim() }.filter { it.isNotEmpty() }
    fun setKeywords(ctx: Context, raw: String) = sp(ctx).edit().putString("keywords", raw).apply()

    /** 평소 섬 가로·세로 (dp). 0 = 카메라 크기에 자동으로 맞춤 */
    fun idleWdp(ctx: Context) = sp(ctx).getInt("idleW", 0)
    fun setIdleWdp(ctx: Context, v: Int) = sp(ctx).edit().putInt("idleW", v).apply()
    fun idleHdp(ctx: Context) = sp(ctx).getInt("idleH", 0)
    fun setIdleHdp(ctx: Context, v: Int) = sp(ctx).edit().putInt("idleH", v).apply()

    /** 음악 재생 중 작은 섬에 노래 제목·가수 표시 */
    fun musicText(ctx: Context) = sp(ctx).getBoolean("musicText", true)
    fun setMusicText(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("musicText", on).apply()

    /** 음악 섬이 카메라 중심에서 왼쪽·오른쪽으로 늘어날 최대 길이 (화면 폭 %) */
    fun leftPct(ctx: Context) = sp(ctx).getInt("leftPct", 33)
    fun setLeftPct(ctx: Context, v: Int) = sp(ctx).edit().putInt("leftPct", v).apply()
    fun rightPct(ctx: Context) = sp(ctx).getInt("rightPct", 19)
    fun setRightPct(ctx: Context, v: Int) = sp(ctx).edit().putInt("rightPct", v).apply()

    /** 펼친 카드(알림 등) 가로·최소 세로·내려오는 거리 (dp, 0 = 자동) */
    fun cardWdp(ctx: Context) = sp(ctx).getInt("cardW", 0)
    fun setCardWdp(ctx: Context, v: Int) = sp(ctx).edit().putInt("cardW", v).apply()
    fun cardHdp(ctx: Context) = sp(ctx).getInt("cardH", 0)
    fun setCardHdp(ctx: Context, v: Int) = sp(ctx).edit().putInt("cardH", v).apply()
    fun cardDropDp(ctx: Context) = sp(ctx).getInt("cardDrop", 0)
    fun setCardDropDp(ctx: Context, v: Int) = sp(ctx).edit().putInt("cardDrop", v).apply()

    /** 섬을 쓰는 동안 시스템 팝업(헤드업) 알림 끄기 (WRITE_SECURE_SETTINGS 필요) */
    fun hidePopups(ctx: Context) = sp(ctx).getBoolean("hidePopups", true)
    fun setHidePopups(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("hidePopups", on).apply()

    /** 시스템 팝업을 끄기 전 원래 값. -1 = 이 앱이 끈 적 없음 */
    fun savedHeadsUp(ctx: Context) = sp(ctx).getInt("savedHeadsUp", -1)
    fun setSavedHeadsUp(ctx: Context, v: Int) = sp(ctx).edit().putInt("savedHeadsUp", v).commit()

    fun durationMs(ctx: Context) = sp(ctx).getLong("duration", 4000L)
    fun setDurationMs(ctx: Context, ms: Long) = sp(ctx).edit().putLong("duration", ms).apply()
}
