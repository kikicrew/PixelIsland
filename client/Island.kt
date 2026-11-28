// ─────────────────────────────────────────────────────────────
// 내 다른 앱에 이 파일 하나만 복사하면 Pixel Island에 띄울 수 있습니다.
// (패키지 이름은 그 앱에 맞게 바꾸세요)
//
// 그 앱의 AndroidManifest.xml 에 추가:
//   <uses-permission android:name="com.my.island.permission.POST" />
//   <queries> <package android:name="com.my.island" /> </queries>
//
// ※ Pixel Island 앱을 먼저 설치한 뒤에 이 앱을 설치해야 권한이 잡힙니다.
// ─────────────────────────────────────────────────────────────
package your.app.pkg

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

object Island {
    private const val PKG = "com.my.island"

    /** Live Activity 시작 또는 갱신 (같은 id로 다시 부르면 갱신) */
    fun update(
        ctx: Context,
        id: String,
        title: String,
        text: String = "",
        trailing: String? = null,      // 작은 섬 오른쪽 짧은 글자: "8분", "3:21"
        progress: Int = -1,            // 0~100, -1이면 진행바 없음
        icon: Icon? = null,            // 없으면 내 앱 아이콘
        tap: PendingIntent? = null,    // 길게 눌렀을 때 열 화면
    ) = send(ctx, "com.my.island.START", id) {
        putExtra("title", title)
        putExtra("text", text)
        trailing?.let { putExtra("trailing", it) }
        putExtra("progress", progress)
        icon?.let { putExtra("icon", it) }
        tap?.let { putExtra("tap", it) }
    }

    /** Live Activity 종료 */
    fun end(ctx: Context, id: String) = send(ctx, "com.my.island.END", id) {}

    /** 4초 동안 펼쳐졌다 사라지는 알림 */
    fun alert(ctx: Context, title: String, text: String = "", icon: Icon? = null) =
        send(ctx, "com.my.island.ALERT", "alert") {
            putExtra("title", title)
            putExtra("text", text)
            icon?.let { putExtra("icon", it) }
        }

    private fun send(ctx: Context, action: String, id: String, fill: Intent.() -> Unit) {
        val i = Intent(action).setPackage(PKG)
            .putExtra("sender", ctx.packageName)
            .putExtra("id", id)
        i.fill()
        ctx.sendBroadcast(i)
    }
}

/* 사용 예
Island.update(this, "order-1024", "치킨 배달 중", "기사님이 이동 중이에요",
              trailing = "8분", progress = 60)
Island.update(this, "order-1024", "치킨 배달 중", "곧 도착해요",
              trailing = "1분", progress = 95)
Island.end(this, "order-1024")
Island.alert(this, "결제 완료", "23,000원")
*/
