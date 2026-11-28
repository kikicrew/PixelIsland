package com.my.island

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var listBox: LinearLayout
    private var apps: List<AppRow> = emptyList()

    private data class AppRow(val pkg: String, val label: String, val icon: Drawable?)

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
        status = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, pad / 2) }
        root.addView(status)

        fun button(label: String, action: () -> Unit) = root.addView(
            Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        fun header(t: String) = root.addView(TextView(this).apply {
            text = t
            textSize = 13f
            setTextColor(Color.parseColor("#5E5CE6"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, pad, 0, pad / 4)
        })

        header("권한")
        button("① 알림 접근 허용") {
            try {
                startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(this, NotiListener::class.java).flattenToString()
                    )
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        button("② 다른 앱 위에 표시 허용") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }

        header("표시할 것")
        root.addView(Switch(this).apply {
            text = "섬에 알림 표시"
            textSize = 16f
            isChecked = Prefs.enabled(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on ->
                Prefs.setEnabled(this@MainActivity, on)
                NotiListener.instance?.applySettings()
            }
        })
        root.addView(Switch(this).apply {
            text = "음악 재생 중 섬에 표시"
            textSize = 16f
            isChecked = Prefs.music(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on ->
                Prefs.setMusic(this@MainActivity, on)
                NotiListener.instance?.refreshMedia()
            }
        })
        root.addView(Switch(this).apply {
            text = "음악 섬에 노래 제목·가수 표시"
            textSize = 16f
            isChecked = Prefs.musicText(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on ->
                Prefs.setMusicText(this@MainActivity, on)
                NotiListener.instance?.applySettings()
            }
        })
        root.addView(Switch(this).apply {
            text = "타이머·다운로드·내비·통화 표시"
            textSize = 16f
            isChecked = Prefs.activities(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on ->
                Prefs.setActivities(this@MainActivity, on)
                NotiListener.instance?.refreshMedia()
            }
        })
        root.addView(Switch(this).apply {
            text = "충전·무음·이어폰 연결 표시"
            textSize = 16f
            isChecked = Prefs.events(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on -> Prefs.setEvents(this@MainActivity, on) }
        })
        root.addView(Switch(this).apply {
            text = "잠금 해제할 때 자물쇠 애니메이션"
            textSize = 16f
            isChecked = Prefs.unlock(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on -> Prefs.setUnlock(this@MainActivity, on) }
        })
        root.addView(TextView(this).apply {
            text = "이 단어가 들어간 알림만 띄우기 (쉼표로 구분, 비우면 전체)"
            textSize = 14f
            setPadding(0, pad / 2, 0, 0)
        })
        root.addView(EditText(this).apply {
            hint = "예: 엄마, 택배, 회의"
            setSingleLine()
            setText(Prefs.keywordsRaw(this@MainActivity))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = Prefs.setKeywords(this@MainActivity, s?.toString().orEmpty())
            })
        })

        header("모양과 동작")
        // 평소 섬 크기: 0이면 카메라 크기에 자동으로 맞춤. 움직이면 바로 섬에 반영됨
        fun sizeSlider(title: String, maxDp: Int, get: () -> Int, set: (Int) -> Unit, autoText: String = "카메라에 맞춤 (자동)") {
            val label = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, 0) }
            fun show(v: Int) { label.text = if (v == 0) "$title: $autoText" else "$title: ${v}dp" }
            show(get())
            root.addView(label)
            root.addView(android.widget.SeekBar(this).apply {
                max = maxDp
                progress = get()
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar?, v: Int, fromUser: Boolean) {
                        show(v)
                        set(v)
                        NotiListener.instance?.applySettings()
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
                })
            })
        }
        sizeSlider("평소 섬 가로", 160, { Prefs.idleWdp(this) }, { Prefs.setIdleWdp(this, it) })
        sizeSlider("평소 섬 세로", 60, { Prefs.idleHdp(this) }, { Prefs.setIdleHdp(this, it) })
        // 음악 섬이 상태바 시계·아이콘을 가리지 않게 좌우 최대 길이 조절 (화면 폭 %)
        fun pctSlider(title: String, min: Int, maxV: Int, get: () -> Int, set: (Int) -> Unit) {
            val label = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, 0) }
            fun show(v: Int) { label.text = "$title: 화면의 $v%" }
            show(get())
            root.addView(label)
            root.addView(android.widget.SeekBar(this).apply {
                max = maxV - min
                progress = get() - min
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar?, v: Int, fromUser: Boolean) {
                        show(v + min)
                        set(v + min)
                        NotiListener.instance?.applySettings()
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
                })
            })
        }
        pctSlider("음악 섬 왼쪽 최대 길이", 12, 48, { Prefs.leftPct(this) }, { Prefs.setLeftPct(this, it) })
        pctSlider("음악 섬 오른쪽 최대 길이", 8, 48, { Prefs.rightPct(this) }, { Prefs.setRightPct(this, it) })
        root.addView(TextView(this).apply {
            textSize = 12f
            setTextColor(Color.DKGRAY)
            text = "카메라 중심에서 잰 길이예요. 오른쪽 상태바 아이콘이나 왼쪽 시계를 가리면 줄이세요."
        })

        // 펼친 카드(알림·음악·타이머) 크기와 위치
        sizeSlider("알림 카드 가로", 440, { Prefs.cardWdp(this) }, { Prefs.setCardWdp(this, it) }, "자동")
        sizeSlider("알림 카드 세로(최소)", 300, { Prefs.cardHdp(this) }, { Prefs.setCardHdp(this, it) }, "내용에 맞춤 (자동)")
        run {
            val label = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, 0) }
            fun show(v: Int) { label.text = if (v == 0) "알림 카드 위치: 카메라에 붙어서" else "알림 카드 위치: ${v}dp 아래로" }
            show(Prefs.cardDropDp(this))
            root.addView(label)
            root.addView(android.widget.SeekBar(this).apply {
                max = 160
                progress = Prefs.cardDropDp(this@MainActivity)
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar?, v: Int, fromUser: Boolean) {
                        show(v)
                        Prefs.setCardDropDp(this@MainActivity, v)
                        NotiListener.instance?.applySettings()
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                    // 손을 떼면 바뀐 크기·위치로 카드를 한 번 보여줌
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar?) = previewCard()
                })
            })
        }
        button("알림 카드 미리보기") { previewCard() }
        button("알림 카드 크기·위치 기본값으로") {
            Prefs.setCardWdp(this, 0); Prefs.setCardHdp(this, 0); Prefs.setCardDropDp(this, 0)
            NotiListener.instance?.applySettings()
            recreate()
        }

        button("섬 크기를 카메라에 맞춤으로 되돌리기") {
            Prefs.setIdleWdp(this, 0)
            Prefs.setIdleHdp(this, 0)
            NotiListener.instance?.applySettings()
            recreate()
        }
        root.addView(Switch(this).apply {
            text = "섬 테두리·배경 색 효과"
            textSize = 16f
            isChecked = Prefs.glow(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on ->
                Prefs.setGlow(this@MainActivity, on)
                NotiListener.instance?.applySettings()
            }
        })
        root.addView(Switch(this).apply {
            text = "알림이 없을 때도 작은 섬 보이기"
            textSize = 16f
            isChecked = Prefs.idlePill(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on ->
                Prefs.setIdlePill(this@MainActivity, on)
                NotiListener.instance?.applySettings()
            }
        })

        root.addView(Switch(this).apply {
            text = "조용히 오는 알림은 띄우지 않기"
            textSize = 16f
            isChecked = Prefs.skipQuiet(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on -> Prefs.setSkipQuiet(this@MainActivity, on) }
        })

        val durLabel = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, 0) }
        fun showDur(sec: Int) { durLabel.text = "알림 표시 시간: ${sec}초" }
        showDur((Prefs.durationMs(this) / 1000).toInt())
        root.addView(durLabel)
        root.addView(android.widget.SeekBar(this).apply {
            max = 8                                           // 2~10초
            progress = ((Prefs.durationMs(this@MainActivity) / 1000).toInt() - 2).coerceIn(0, 8)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, v: Int, fromUser: Boolean) {
                    showDur(v + 2)
                    Prefs.setDurationMs(this@MainActivity, (v + 2) * 1000L)
                }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
            })
        })

        val padLabel = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, 0) }
        fun showPad(v: Int) { padLabel.text = "카메라 주변 여백: ${v}dp (0 = 카메라 크기 그대로)" }
        showPad(Prefs.ringPadDp(this))
        root.addView(padLabel)
        root.addView(android.widget.SeekBar(this).apply {
            max = 16
            progress = Prefs.ringPadDp(this@MainActivity)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, v: Int, fromUser: Boolean) {
                    showPad(v)
                    Prefs.setRingPadDp(this@MainActivity, v)
                    NotiListener.instance?.applySettings()
                }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
            })
        })

        root.addView(TextView(this).apply {
            textSize = 13f
            setTextColor(Color.DKGRAY)
            setPadding(0, pad / 2, 0, 0)
            text = "조작법\n• 탭: 앱 열기\n• 길게 누르기 또는 아래로 당기기: 펼치기\n" +
                "• 위로 밀기 / 바깥 누르기: 접기\n• 좌우로 밀기 또는 옆의 작은 원 탭: 두 항목 자리 바꾸기\n" +
                "• 작은 원 길게 누르기: 그 앱 열기"
        })

        header("테스트")
        button("섬 바로 띄워보기") {
            val svc = NotiListener.instance
            val msg = when {
                !NotiListener.isGranted(this) -> "먼저 ① 알림 접근을 허용해 주세요"
                !Settings.canDrawOverlays(this) -> "먼저 ② 다른 앱 위에 표시를 허용해 주세요"
                svc == null -> "알림 서비스가 아직 연결되지 않았어요. ①에서 껐다가 다시 켜 주세요"
                !svc.hasIsland() -> "섬을 만들지 못했어요. 폰을 재시작해 보세요"
                else -> null
            }
            if (msg != null) {
                android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
            } else {
                svc!!.show(IslandInfo("test", applicationInfo.loadIcon(packageManager), "Pixel Island", "섬이 잘 동작하고 있어요 👋", trailing = "테스트"))
            }
        }

        button("테스트 알림 보내기 (3초 뒤, 홈으로 나가서 확인)") {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            } else {
                status.postDelayed({ postTestNotification() }, 3000)
            }
        }

        root.addView(TextView(this).apply {
            text = "알림 받을 앱"
            textSize = 18f
            setTextColor(Color.BLACK)
            setPadding(0, pad, 0, pad / 4)
        })
        val search = EditText(this).apply { hint = "앱 이름 검색"; setSingleLine() }
        root.addView(search)
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = renderList(s?.toString().orEmpty())
        })

        val scroll = ScrollView(this).apply { addView(root) }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.getInsets(WindowInsets.Type.systemBars()).top, 0, 0)
            insets
        }
        setContentView(scroll)
        window.insetsController?.setSystemBarsAppearance(
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
        )

        listBox.addView(TextView(this).apply { text = "앱 목록 불러오는 중…" })
        thread {
            val pm = packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val rows = pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != packageName }
                .mapNotNull { pkg ->
                    try {
                        val ai = pm.getApplicationInfo(pkg, 0)
                        AppRow(pkg, pm.getApplicationLabel(ai).toString(), pm.getApplicationIcon(ai))
                    } catch (_: Exception) { null }
                }
            runOnUiThread {
                val sel = Prefs.selected(this)
                // 선택한 앱을 위로, 나머지는 이름순
                apps = rows.sortedWith(compareBy<AppRow>({ it.pkg !in sel }, { it.label.lowercase() }))
                renderList(search.text.toString())
            }
        }
    }

    /** 지금 설정으로 알림 카드를 한 번 띄워 봄 */
    private fun previewCard() {
        NotiListener.instance?.show(
            IslandInfo("preview", applicationInfo.loadIcon(packageManager), "Pixel Island",
                "알림 카드 크기와 위치를 이렇게 바꿨어요. 마음에 들 때까지 조절해 보세요.", trailing = "미리보기")
        )
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val listener = NotiListener.isGranted(this)
        // 권한은 있는데 서비스가 끊겨 있으면 다시 연결 요청
        if (listener && NotiListener.instance == null) {
            android.service.notification.NotificationListenerService.requestRebind(ComponentName(this, NotiListener::class.java))
        }
        val overlay = Settings.canDrawOverlays(this)
        fun mark(b: Boolean) = if (b) "✅" else "❌"
        NotiListener.instance?.applySettings()
        status.text = "${mark(listener)} 알림 접근\n${mark(overlay)} 다른 앱 위에 표시\n" +
            "${mark(NotiListener.instance != null)} 알림 서비스 연결됨\n" +
            "선택한 앱 ${Prefs.selected(this).size}개"
    }

    private fun renderList(query: String) {
        listBox.removeAllViews()
        val d = resources.displayMetrics.density
        val sel = Prefs.selected(this)
        apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }.forEach { app ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
            }
            row.addView(
                ImageView(this).apply { setImageDrawable(app.icon) },
                LinearLayout.LayoutParams((36 * d).toInt(), (36 * d).toInt())
            )
            val cb = CheckBox(this).apply {
                text = app.label
                textSize = 15f
                isChecked = app.pkg in sel
                setPadding((8 * d).toInt(), 0, 0, 0)
                setOnCheckedChangeListener { _, on ->
                    Prefs.setSelected(this@MainActivity, app.pkg, on)
                    refresh()
                }
            }
            row.addView(cb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            // 체크한 앱만: '내용 숨김' 칩 (켜면 보낸 사람만 보이고 메시지 내용은 가림)
            val chip = TextView(this).apply {
                textSize = 12f
                setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
            }
            fun paintChip() {
                val on = app.pkg in Prefs.hiddenApps(this)
                chip.text = if (on) "🔒 내용 숨김" else "내용 보임"
                chip.setTextColor(if (on) Color.WHITE else Color.DKGRAY)
                chip.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 14 * d
                    setColor(if (on) Color.parseColor("#5E5CE6") else Color.parseColor("#E5E5EA"))
                }
                chip.visibility = if (app.pkg in Prefs.selected(this)) android.view.View.VISIBLE else android.view.View.GONE
            }
            paintChip()
            chip.setOnClickListener {
                Prefs.setHidden(this, app.pkg, app.pkg !in Prefs.hiddenApps(this))
                paintChip()
            }
            cb.setOnCheckedChangeListener { _, on ->
                Prefs.setSelected(this@MainActivity, app.pkg, on)
                paintChip()
                refresh()
            }
            row.addView(chip)
            listBox.addView(row)
        }
    }

    private fun postTestNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel("test") == null) {
            nm.createNotificationChannel(NotificationChannel("test", "테스트", NotificationManager.IMPORTANCE_DEFAULT))
        }
        nm.notify(
            1,
            Notification.Builder(this, "test")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Pixel Island")
                .setContentText("섬에 알림이 잘 떠요 👋")
                .setAutoCancel(true)
                .build()
        )
    }
}
