package com.my.island

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var island: InAppIsland
    private val handler = Handler(Looper.getMainLooper())
    private var demo: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val d = resources.displayMetrics.density
        val pad = (20 * d).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "Pixel Island"
            textSize = 26f
            setTextColor(Color.BLACK)
        })
        status = TextView(this).apply {
            textSize = 15f
            setPadding(0, pad / 2, 0, pad / 2)
        }
        root.addView(status)

        fun section(t: String) = root.addView(TextView(this).apply {
            text = t
            textSize = 13f
            setTextColor(Color.DKGRAY)
            setPadding(0, pad, 0, pad / 4)
        })

        fun button(label: String, action: () -> Unit) {
            root.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        section("앱 안 섬 (권한 필요 없음)")
        button("섬: 배달 진행 보기") { runDemo(inApp = true, live = false) }
        button("섬 숨기기") { stopDemo(); island.hide() }

        section("내 앱 알림 → 섬으로 표시")
        val titleIn = EditText(this).apply { hint = "제목"; setText("결제 완료") }
        val textIn = EditText(this).apply { hint = "내용"; setText("23,000원이 결제됐어요") }
        root.addView(titleIn)
        root.addView(textIn)
        button("지금 알림 보내기 (앱 켜져 있으면 섬)") {
            IslandNotifier.notify(this, titleIn.text.toString(), textIn.text.toString(), tap = openApp())
        }
        button("5초 뒤 알림 (홈으로 나가서 확인)") {
            if (!notifAllowed()) {
                Toast.makeText(this, "먼저 '알림 권한 허용'을 눌러 주세요", Toast.LENGTH_SHORT).show()
                return@button
            }
            val t = titleIn.text.toString()
            val b = textIn.text.toString()
            handler.postDelayed({ IslandNotifier.notify(applicationContext, t, b, tap = openApp()) }, 5000)
            Toast.makeText(this, "5초 뒤에 알림이 와요. 홈으로 나가 보세요", Toast.LENGTH_SHORT).show()
        }
        button("알림 3개 연달아 (대기열 확인)") {
            IslandNotifier.notify(this, "카카오페이", "5,000원 송금 완료")
            IslandNotifier.notify(this, "택배", "오늘 도착 예정이에요")
            IslandNotifier.notify(this, "캘린더", "10분 뒤 회의")
        }

        section("상태바 Live Update (Android 16+, 알림 권한만 사용)")
        button("알림 권한 허용") {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        button("Live Update: 배달 진행 (홈으로 나가서 상태바 확인)") { runDemo(inApp = true, live = true) }
        button("Live Update: 5분 타이머") {
            LiveUpdate.update(
                this, "timer", "타이머", "5분 타이머 진행 중",
                countdownTo = System.currentTimeMillis() + 5 * 60_000,
                tap = openApp(),
                smallIcon = android.R.drawable.ic_lock_idle_alarm,
            )
            refresh()
        }
        button("Live Update 모두 끄기") {
            stopDemo()
            LiveUpdate.end(this, "delivery")
            LiveUpdate.end(this, "timer")
            island.hide()
        }
        button("이 앱 알림 설정 열기") {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }

        root.addView(TextView(this).apply {
            textSize = 13f
            setPadding(0, pad, 0, 0)
            text = "섬 조작\n• 탭: 연결된 동작 실행 (펼친 상태면 접기)\n• 길게 누르기: 펼치기\n• 위로 밀기: 접기 / 알림 넘기기"
        })

        val scroll = ScrollView(this).apply { addView(root) }
        // 화면이 상태바 밑까지 그려지므로 내용은 상태바 아래부터 시작
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val top = insets.getInsets(WindowInsets.Type.systemBars()).top
            v.setPadding(0, top, 0, 0)
            insets
        }
        setContentView(scroll)
        // 밝은 배경이므로 상태바 아이콘을 어둡게
        window.insetsController?.setSystemBarsAppearance(
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
        )

        island = InAppIsland(this)
        island.attach()
    }

    override fun onResume() {
        super.onResume()
        IslandNotifier.island = island     // 앱이 화면에 있을 때는 알림을 섬으로
        refresh()
    }

    override fun onPause() {
        IslandNotifier.island = null       // 백그라운드에서는 시스템 알림 + 상태바 칩
        super.onPause()
    }

    private fun notifAllowed() = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        stopDemo()
        super.onDestroy()
    }

    private fun refresh() {
        val notif = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val live = LiveUpdate.isAvailable(this)
        fun mark(b: Boolean) = if (b) "✅" else "❌"
        status.text = "${mark(notif)} 알림 권한\n" +
            "${mark(live)} Live Updates 사용 가능 (Android 16+)"
    }

    /** 30초짜리 배달 시뮬레이션 */
    private fun runDemo(inApp: Boolean, live: Boolean) {
        if (live && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, "먼저 '알림 권한 허용'을 눌러 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        stopDemo()
        val total = 30
        var sec = 0
        val icon = appIcon()
        val r = object : Runnable {
            override fun run() {
                if (sec > total) {
                    if (live) LiveUpdate.end(this@MainActivity, "delivery")
                    if (inApp) island.hide()
                    demo = null
                    return
                }
                val left = total - sec
                val pct = sec * 100 / total
                val short = if (left > 0) "${left}초" else "도착"
                val text = if (left > 0) "기사님이 이동 중이에요" else "배달이 도착했어요"
                if (inApp) island.show(IslandInfo("delivery", icon, "치킨 배달 중", text, short, pct), expand = null)
                if (live) LiveUpdate.update(
                    this@MainActivity, "delivery", "치킨 배달 중", text,
                    shortText = short, progress = pct, tap = openApp(),
                )
                sec++
                handler.postDelayed(this, 1000)
            }
        }
        demo = r
        handler.post(r)
    }

    private fun stopDemo() {
        demo?.let { handler.removeCallbacks(it) }
        demo = null
    }

    private fun appIcon() = applicationInfo.loadIcon(packageManager)

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
