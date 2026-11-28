package com.my.island

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView

    // full 버전에만 알림 리스너가 들어 있음
    private val listenerName get() = "$packageName.NotiListener"
    private val hasListener: Boolean by lazy {
        try { Class.forName("com.my.island.NotiListener"); true } catch (_: Exception) { false }
    }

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
            setPadding(0, pad / 2, 0, pad)
        }
        root.addView(status)

        fun button(label: String, action: () -> Unit) {
            root.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        button("① 다른 앱 위에 표시 허용") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        if (hasListener) button("② 알림 접근 허용 (음악·알림 표시용)") {
            val cn = ComponentName(packageName, listenerName).flattenToString()
            try {
                startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn)
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        if (hasListener) button("②-1 알림 접근이 회색이면: 앱 정보 → ⋮ → 제한된 설정 허용") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        button("③ 배터리 제한 없음") {
            try {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
        button("▶ 섬 켜기") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "먼저 ①을 허용해 주세요", Toast.LENGTH_SHORT).show()
            } else {
                startForegroundService(Intent(this, IslandService::class.java))
                status.postDelayed({ refresh() }, 300)
            }
        }
        button("■ 섬 끄기") {
            stopService(Intent(this, IslandService::class.java))
            status.postDelayed({ refresh() }, 300)
        }
        button("테스트 알림 띄우기") {
            if (!IslandService.running) {
                Toast.makeText(this, "먼저 섬을 켜 주세요", Toast.LENGTH_SHORT).show()
            } else {
                IslandBus.alert(
                    IslandInfo("test", applicationInfo.loadIcon(packageManager), "Pixel Island", "섬이 잘 동작하고 있어요 👋")
                )
            }
        }

        button("Live Activity 테스트 (배달 15초)") {
            if (!IslandService.running) {
                Toast.makeText(this, "먼저 섬을 켜 주세요", Toast.LENGTH_SHORT).show()
                return@button
            }
            val icon = applicationInfo.loadIcon(packageManager)
            var sec = 0
            val h = android.os.Handler(mainLooper)
            val tick = object : Runnable {
                override fun run() {
                    if (sec > 15) { IslandBus.endLive("test-live"); return }
                    val left = 15 - sec
                    IslandBus.live(
                        IslandInfo(
                            "test-live", icon, "치킨 배달 중", "기사님이 이동 중이에요",
                            trailing = if (left > 0) "${left}초" else "도착",
                            progress = sec * 100 / 15,
                        )
                    )
                    sec++
                    h.postDelayed(this, 1000)
                }
            }
            h.post(tick)
        }

        root.addView(TextView(this).apply {
            textSize = 13f
            setPadding(0, pad, 0, 0)
            text = "사용법\n• 탭: 해당 앱 열기 (펼친 상태면 접기)\n• 길게 누르기: 펼치기\n• 펼친 상태에서 위로 밀기: 접기\n• 음악 재생 중이면 섬에 계속 표시됩니다"
        })

        setContentView(ScrollView(this).apply { addView(root) })

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val overlay = Settings.canDrawOverlays(this)
        val nm = getSystemService(NotificationManager::class.java)
        val listener = hasListener &&
            nm.isNotificationListenerAccessGranted(ComponentName(packageName, listenerName))
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        fun mark(b: Boolean) = if (b) "✅" else "❌"
        status.text = "${mark(overlay)} 다른 앱 위에 표시\n" +
            (if (hasListener) "${mark(listener)} 알림 접근\n" else "ℹ️ 라이트 버전 (음악·알림 자동 감지 없음)\n") +
            "${mark(battery)} 배터리 제한 없음\n" +
            "${mark(IslandService.running)} 섬 실행 중"
    }
}
