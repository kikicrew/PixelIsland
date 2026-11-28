package com.my.island

import android.app.PendingIntent
import android.graphics.drawable.Drawable
import android.media.session.MediaController

/** 섬에 표시할 내용 */
data class IslandInfo(
    val key: String,
    val icon: Drawable?,
    val title: String,
    val text: String,
    val media: MediaController? = null,
    val isPlaying: Boolean = false,
    val contentIntent: PendingIntent? = null,
    val trailing: String? = null,   // 작은 섬 오른쪽 글자 (예: "8분")
    val progress: Int = -1,         // 0~100, -1이면 진행바 없음
)

/** 알림 리스너 → 섬 서비스로 이벤트 전달 (같은 프로세스) */
object IslandBus {
    var onMedia: ((IslandInfo?) -> Unit)? = null
    var onAlert: ((IslandInfo) -> Unit)? = null
    var onLive: ((IslandInfo) -> Unit)? = null      // Live Activity 시작/갱신
    var onLiveEnd: ((String) -> Unit)? = null       // Live Activity 종료 (key)
    val lives = LinkedHashMap<String, IslandInfo>()
    var lastMedia: IslandInfo? = null
        private set

    fun media(info: IslandInfo?) {
        lastMedia = info
        onMedia?.invoke(info)
    }

    fun live(info: IslandInfo) {
        lives.remove(info.key)
        lives[info.key] = info          // 가장 최근 갱신이 맨 뒤
        onLive?.invoke(info)
    }

    fun endLive(key: String) {
        if (lives.remove(key) != null) onLiveEnd?.invoke(key)
    }

    fun alert(info: IslandInfo) {
        onAlert?.invoke(info)
    }
}
