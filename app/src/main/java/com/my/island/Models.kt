package com.my.island

import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.media.session.MediaController
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.max

/** 잠깐 펼쳐지는 알림 카드 */
data class IslandInfo(
    val key: String,
    val icon: Drawable?,
    val title: String,
    val text: String = "",
    val trailing: String? = null,   // 앱 이름 등 오른쪽 위 작은 글자
    val progress: Int = -1,
    val onTap: (() -> Unit)? = null,
    val actions: List<Pair<String, PendingIntent>> = emptyList(),   // 카드 아래 버튼 (예: 읽음, 받기·거절)
    val sticky: Boolean = false,    // 전화·알람처럼 알림이 사라질 때까지 계속 보임
)

/** 충전·무음·이어폰 같은 짧은 시스템 표시 (작은 섬 좌우에 글자) */
data class EventInfo(
    val label: String,              // 카메라 왼쪽 (예: "충전 중")
    val value: String,              // 카메라 오른쪽 (예: "85%")
    val color: Int = Color.WHITE,   // 오른쪽 글자·테두리 색
    val kind: Int = TEXT,           // TEXT / BATTERY(배터리 그림이 차오름) / UNLOCK(자물쇠가 열림)
    val level: Int = -1,            // BATTERY일 때 %
    val icon: Int = 0,              // 왼쪽 아이콘 (drawable 리소스, 0이면 없음)
) {
    companion object {
        const val TEXT = 0
        const val BATTERY = 1
        const val UNLOCK = 2
    }
}

/** 재생 중인 음악 */
data class MediaState(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val appIcon: Drawable?,
    val accent: Int,
    val playing: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val positionAt: Long,
    val speed: Float,
    val controller: MediaController,
    val open: PendingIntent?,
) {
    fun currentPosition(): Long {
        if (!playing) return positionMs
        val p = positionMs + ((SystemClock.elapsedRealtime() - positionAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else max(0, p)
    }
}

/** 타이머·다운로드·내비·통화처럼 계속되는 작업 (아이폰 Live Activity) */
data class ActivityState(
    val key: String,
    val pkg: String,
    val icon: Drawable?,
    val title: String,
    val text: String,
    val progress: Int = -1,           // 0~100
    val indeterminate: Boolean = false,
    val chronoBase: Long? = null,     // 타이머 기준 시각 (System.currentTimeMillis 기준)
    val countDown: Boolean = false,
    val shortText: String? = null,    // 앱이 정한 짧은 글자 (Android 16 상태바 칩 글자)
    val accent: Int = Color.WHITE,
    val open: PendingIntent? = null,
    val actions: List<Pair<String, PendingIntent>> = emptyList(),   // 펼쳤을 때 버튼 (예: 일시중지, 1분 추가)
) {
    /** 작은 섬 오른쪽에 보일 짧은 글자 */
    fun trailingText(): String = when {
        !shortText.isNullOrBlank() -> shortText
        chronoBase != null -> chrono()
        progress >= 0 -> "$progress%"
        else -> ""
    }

    fun chrono(): String {
        val base = chronoBase ?: return ""
        val diff = if (countDown) base - System.currentTimeMillis() else System.currentTimeMillis() - base
        val s = abs(diff) / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        val sign = if (diff < 0 && countDown) "-" else ""
        return if (h > 0) "%s%d:%02d:%02d".format(sign, h, m, sec) else "%s%d:%02d".format(sign, m, sec)
    }
}
