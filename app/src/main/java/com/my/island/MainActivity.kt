package com.my.island

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * 설정 화면. 구글 픽셀 설정 앱처럼:
 * 큰 제목, 둥근 타일 묶음, 바탕화면 색(Material You), 다크 모드 지원.
 */
class MainActivity : Activity() {

    private data class AppRow(val pkg: String, val label: String, val icon: Drawable?)

    private lateinit var root: LinearLayout
    private lateinit var statusGroup: LinearLayout
    private lateinit var listGroup: LinearLayout
    private lateinit var search: EditText
    private var apps: List<AppRow> = emptyList()

    // ---------- 크기·색 ----------
    private val density get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private fun dpf(v: Float) = v * density
    private val dark get() =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private var cBg = 0           // 화면 배경
    private var cTile = 0         // 타일 배경
    private var cOn = 0           // 기본 글자
    private var cOnVar = 0        // 보조 글자
    private var cPri = 0          // 강조색
    private var cPriC = 0         // 강조색 컨테이너 (연한 강조)
    private var cOnPriC = 0       // 컨테이너 위 글자
    private var cField = 0        // 입력칸 배경
    private var cOutline = 0

    /** 바탕화면에서 뽑은 시스템 색 (Android 12+), 없으면 기본 색 */
    private fun palette() {
        fun sys(light: String, darkName: String, fbLight: String, fbDark: String): Int {
            val name = if (dark) darkName else light
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    return getColor(android.R.color::class.java.getField(name).getInt(null))
                } catch (_: Exception) {
                }
            }
            return Color.parseColor(if (dark) fbDark else fbLight)
        }
        cBg = sys("system_neutral1_50", "system_neutral1_900", "#F8F9FF", "#111318")
        cTile = sys("system_neutral1_10", "system_neutral1_800", "#FFFFFF", "#1E2025")
        cOn = sys("system_neutral1_900", "system_neutral1_100", "#1A1C1E", "#E2E2E6")
        cOnVar = sys("system_neutral2_700", "system_neutral2_200", "#44474E", "#C4C6D0")
        cPri = sys("system_accent1_600", "system_accent1_200", "#3A5BA9", "#A8C7FA")
        cPriC = sys("system_accent1_100", "system_accent1_700", "#D8E2FF", "#284777")
        cOnPriC = sys("system_accent1_900", "system_accent1_100", "#001A41", "#D8E2FF")
        cField = sys("system_neutral2_100", "system_neutral2_800", "#E1E2EC", "#2E3036")
        cOutline = sys("system_neutral2_400", "system_neutral2_500", "#8E9099", "#74777F")
    }

    // ======================= 화면 만들기 =======================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
        palette()

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(40))
        }

        // 큰 제목
        root.addView(TextView(this).apply {
            text = "Camera Island"
            textSize = 36f
            typeface = PixelStyle.display(400)
            setTextColor(cOn)
            setPadding(dp(8), dp(56), dp(8), dp(4))
        })
        root.addView(TextView(this).apply {
            text = "카메라 주변의 다이나믹 아일랜드"
            textSize = 15f
            typeface = PixelStyle.text(400)
            setTextColor(cOnVar)
            setPadding(dp(8), 0, dp(8), dp(20))
        })

        hero()

        // 상태
        statusGroup = group()

        // ---------- 표시할 것 ----------
        section("표시할 것")
        group().also { g ->
            switchRow(g, "섬에 알림 표시", "고른 앱의 새 알림을 섬에 띄워요", Prefs.enabled(this)) {
                Prefs.setEnabled(this, it); NotiListener.instance?.applySettings()
            }
            switchRow(g, "음악", "재생 중인 곡을 섬에 표시해요", Prefs.music(this)) {
                Prefs.setMusic(this, it); NotiListener.instance?.refreshMedia()
            }
            switchRow(g, "진행 중인 작업", "타이머·다운로드·내비·통화", Prefs.activities(this)) {
                Prefs.setActivities(this, it); NotiListener.instance?.refreshMedia()
            }
            switchRow(g, "시스템 표시", "충전, 무음·진동, 이어폰 연결", Prefs.events(this)) {
                Prefs.setEvents(this, it)
            }
            switchRow(g, "잠금 해제 애니메이션", "잠금을 풀면 자물쇠가 열려요", Prefs.unlock(this)) {
                Prefs.setUnlock(this, it)
            }
            switchRow(g, "조용한 알림 숨기기", "무음으로 오는 알림은 띄우지 않아요", Prefs.skipQuiet(this)) {
                Prefs.setSkipQuiet(this, it)
            }
            fieldRow(g, "키워드 필터", "이 단어가 들어간 알림만 (쉼표로 구분, 비우면 전체)",
                "예: 엄마, 택배, 회의", Prefs.keywordsRaw(this)) { Prefs.setKeywords(this, it) }
            finish(g)
        }

        // ---------- 평소 섬 ----------
        section("평소 섬")
        group().also { g ->
            switchRow(g, "항상 보이기", "알림이 없을 때도 카메라 주변에 섬을 띄워요", Prefs.idlePill(this)) {
                Prefs.setIdlePill(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, "가로", 0, 160, Prefs.idleWdp(this), { if (it == 0) "카메라에 맞춤" else "${it}dp" }) {
                Prefs.setIdleWdp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, "세로", 0, 60, Prefs.idleHdp(this), { if (it == 0) "카메라에 맞춤" else "${it}dp" }) {
                Prefs.setIdleHdp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, "카메라 주변 여백", 0, 16, Prefs.ringPadDp(this), { "${it}dp" }) {
                Prefs.setRingPadDp(this, it); NotiListener.instance?.applySettings()
            }
            actionRow(g, "카메라에 맞춤으로 되돌리기", null) {
                Prefs.setIdleWdp(this, 0); Prefs.setIdleHdp(this, 0)
                NotiListener.instance?.applySettings(); recreate()
            }
            finish(g)
        }

        // ---------- 음악 섬 ----------
        section("음악 섬")
        group().also { g ->
            switchRow(g, "제목·가수 표시", "작은 섬에 노래 제목을 보여줘요", Prefs.musicText(this)) {
                Prefs.setMusicText(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, "왼쪽 최대 길이", 12, 48, Prefs.leftPct(this), { "화면의 $it%" }) {
                Prefs.setLeftPct(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, "오른쪽 최대 길이", 8, 48, Prefs.rightPct(this), { "화면의 $it%" }) {
                Prefs.setRightPct(this, it); NotiListener.instance?.applySettings()
            }
            noteRow(g, "카메라 중심에서 잰 길이예요. 시계나 상태바 아이콘을 가리면 줄이세요.")
            finish(g)
        }

        // ---------- 알림 카드 ----------
        section("알림 카드")
        group().also { g ->
            sliderRow(g, "가로", 0, 440, Prefs.cardWdp(this), { if (it == 0) "자동" else "${it}dp" }) {
                Prefs.setCardWdp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, "세로(최소)", 0, 300, Prefs.cardHdp(this), { if (it == 0) "내용에 맞춤" else "${it}dp" }) {
                Prefs.setCardHdp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, "위치", 0, 160, Prefs.cardDropDp(this), { if (it == 0) "카메라에 붙어서" else "${it}dp 아래로" },
                onStop = { previewCard() }) {
                Prefs.setCardDropDp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, "표시 시간", 2, 10, (Prefs.durationMs(this) / 1000).toInt(), { "${it}초" }) {
                Prefs.setDurationMs(this, it * 1000L)
            }
            actionRow(g, "미리보기", "지금 설정으로 알림 카드를 띄워 봐요") { previewCard() }
            actionRow(g, "기본값으로", null) {
                Prefs.setCardWdp(this, 0); Prefs.setCardHdp(this, 0); Prefs.setCardDropDp(this, 0)
                NotiListener.instance?.applySettings(); recreate()
            }
            finish(g)
        }

        // ---------- 효과 ----------
        section("효과")
        group().also { g ->
            switchRow(g, "색 테두리와 빛", "앨범·알림 색으로 섬 테두리와 카드를 물들여요", Prefs.glow(this)) {
                Prefs.setGlow(this, it); NotiListener.instance?.applySettings()
            }
            finish(g)
        }

        // ---------- 조작법 ----------
        section("조작법")
        group().also { g ->
            for ((t, s) in listOf(
                "탭" to "앱 열기",
                "길게 누르기 · 아래로 당기기" to "펼치기 (알림은 전체 내용과 버튼)",
                "위로 밀기 · 바깥 누르기" to "접기",
                "좌우로 밀기 · 작은 원 탭" to "두 항목 자리 바꾸기",
                "작은 원 길게 누르기" to "그 앱 열기",
            )) infoRow(g, t, s)
            finish(g)
        }

        // ---------- 테스트 ----------
        section("테스트")
        group().also { g ->
            actionRow(g, "섬 바로 띄워보기", "알림 없이 섬을 펼쳐 봐요") { testIsland() }
            actionRow(g, "테스트 알림 보내기", "3초 뒤에 와요. 홈으로 나가서 확인하세요") { testNotification() }
            finish(g)
        }

        // ---------- 알림 받을 앱 ----------
        section("알림 받을 앱")
        search = EditText(this).apply {
            hint = "앱 검색"
            setSingleLine()
            textSize = 16f
            typeface = PixelStyle.text(400)
            setTextColor(cOn)
            setHintTextColor(cOnVar)
            background = GradientDrawable().apply { setColor(cField); cornerRadius = dpf(28f) }
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        root.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        listGroup = group()
        infoRow(listGroup, "앱 목록 불러오는 중…", null)
        finish(listGroup)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = renderList()
        })

        val scroll = ScrollView(this).apply {
            setBackgroundColor(cBg)
            isVerticalScrollBarEnabled = false
            addView(root)
        }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        setContentView(scroll)
        window.decorView.setBackgroundColor(cBg)
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (dark) 0 else lightBars, lightBars)

        loadApps()
    }

    override fun onResume() {
        super.onResume()
        // 권한은 있는데 서비스가 끊겨 있으면 다시 연결 요청
        if (NotiListener.isGranted(this) && NotiListener.instance == null) {
            NotificationListenerService.requestRebind(ComponentName(this, NotiListener::class.java))
        }
        NotiListener.instance?.applySettings()
        renderStatus()
    }

    // ======================= 맨 위 미리보기 그림 =======================

    /** 휴대폰 위쪽을 본뜬 그림: 시계·상태 아이콘 사이에 섬. 누르면 알림 카드 미리보기 */
    private fun hero() {
        val card = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(cPriC); cornerRadius = dpf(28f) }
            setPadding(dp(20), dp(20), dp(20), dp(18))
            foreground = RippleDrawable(ColorStateList.valueOf(withAlpha(cOnPriC, 0x1F)), null,
                GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dpf(28f) })
            setOnClickListener { previewCard() }
        }
        val phone = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (dark) "#0B0C0E" else "#1B1C1F"))
                val r = dpf(22f)
                val s = dpf(8f)
                cornerRadii = floatArrayOf(r, r, r, r, s, s, s, s)
            }
        }
        card.addView(phone, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(80)))
        phone.addView(TextView(this).apply {
            text = "12:00"
            textSize = 14f
            typeface = PixelStyle.text(500)
            setTextColor(Color.WHITE)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.START; leftMargin = dp(22); topMargin = dp(14)
        })
        phone.addView(TextView(this).apply {
            text = "▲ ▮"
            textSize = 11f
            setTextColor(Color.WHITE)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.END; rightMargin = dp(22); topMargin = dp(16)
        })
        // 섬 + 카메라 + 앨범아트 + 파형
        val island = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dpf(14f) }
        }
        phone.addView(island, FrameLayout.LayoutParams(dp(104), dp(28)).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; topMargin = dp(10)
        })
        island.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2A2B2F"))
            }
        }, FrameLayout.LayoutParams(dp(12), dp(12)).apply { gravity = Gravity.CENTER })
        island.addView(View(this).apply {
            background = GradientDrawable().apply { setColor(PixelStyle.accent(this@MainActivity)); cornerRadius = dpf(3f) }
        }, FrameLayout.LayoutParams(dp(16), dp(16)).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START; leftMargin = dp(7) })
        island.addView(WaveView(this).apply {
            color = PixelStyle.accent(this@MainActivity)
            playing = true
        }, FrameLayout.LayoutParams(dp(16), dp(12)).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; rightMargin = dp(10) })

        card.addView(TextView(this).apply {
            text = "눌러서 알림 카드 미리보기"
            textSize = 14f
            typeface = PixelStyle.text(500)
            setTextColor(cOnPriC)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.START
        })
        root.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(148)).apply { bottomMargin = dp(16) })
    }

    // ======================= 상태 =======================

    private fun renderStatus() {
        statusGroup.removeAllViews()
        val listener = NotiListener.isGranted(this)
        val overlay = Settings.canDrawOverlays(this)
        val connected = NotiListener.instance != null
        val count = Prefs.selected(this).size

        if (listener && overlay && connected) {
            statusRow(statusGroup, true, "준비 완료", "알림 받을 앱 ${count}개 선택됨", null, null)
        } else {
            statusRow(statusGroup, listener, "알림 접근",
                if (listener) "허용됨" else "알림을 읽어 섬에 띄우려면 필요해요",
                if (listener) null else "허용") { showDisclosure() }
            statusRow(statusGroup, overlay, "다른 앱 위에 표시",
                if (overlay) "허용됨" else "섬을 화면 위에 그리려면 필요해요",
                if (overlay) null else "허용") {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            if (listener) statusRow(statusGroup, connected, "알림 서비스",
                if (connected) "연결됨" else "연결 중이에요. 잠시 뒤에도 안 되면 알림 접근을 껐다 켜 주세요", null, null)
        }
        finish(statusGroup)
    }

    /**
     * 알림 접근을 켜기 전에 무엇을 읽고 어떻게 쓰는지 먼저 알림 (Play 사용자 데이터 정책의 '눈에 띄는 공개')
     */
    private fun showDisclosure() {
        android.app.AlertDialog.Builder(this)
            .setTitle("알림 접근 권한 안내")
            .setMessage(
                "Camera Island는 카메라 주변 섬에 알림을 보여주기 위해 다음 정보를 읽어요.\n\n" +
                "• 내가 고른 앱 알림의 제목·내용·보낸 사람·아이콘\n" +
                "• 재생 중인 음악의 제목·가수·앨범아트\n" +
                "• 타이머·다운로드처럼 진행 중인 알림의 진행 상태\n\n" +
                "읽은 내용은 섬에 잠깐 보여줄 때만 휴대폰 안에서 쓰고, 저장하거나 밖으로 보내지 않아요. " +
                "인터넷 권한도 없어요.\n\n" +
                "다음 화면에서 Camera Island를 켜 주세요."
            )
            .setPositiveButton("동의하고 계속") { _, _ -> openListenerSettings() }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun openListenerSettings() {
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

    // ======================= 앱 목록 =======================

    private fun loadApps() {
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
                apps = rows.sortedWith(compareBy<AppRow>({ it.pkg !in sel }, { it.label.lowercase() }))
                renderList()
            }
        }
    }

    private fun renderList() {
        listGroup.removeAllViews()
        val q = search.text.toString()
        val shown = apps.filter { q.isBlank() || it.label.contains(q, ignoreCase = true) }
        if (shown.isEmpty()) infoRow(listGroup, if (apps.isEmpty()) "앱 목록 불러오는 중…" else "찾는 앱이 없어요", null)
        for (app in shown) appRow(listGroup, app)
        finish(listGroup)
    }

    private fun appRow(g: LinearLayout, app: AppRow) {
        val row = baseRow()
        row.addView(ImageView(this).apply { setImageDrawable(app.icon) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), 0, dp(8), 0) }
        col.addView(titleText(app.label))
        // 고른 앱만: 내용 숨김 칩
        val chip = TextView(this).apply {
            textSize = 12f
            typeface = PixelStyle.text(500)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        fun paintChip() {
            val on = app.pkg in Prefs.hiddenApps(this)
            chip.text = if (on) "내용 숨김" else "내용 보임"
            chip.setTextColor(if (on) cOnPriC else cOnVar)
            chip.background = GradientDrawable().apply {
                cornerRadius = dpf(8f)
                if (on) setColor(cPriC) else {
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), cOutline)
                }
            }
            chip.visibility = if (app.pkg in Prefs.selected(this)) View.VISIBLE else View.GONE
        }
        paintChip()
        chip.setOnClickListener {
            Prefs.setHidden(this, app.pkg, app.pkg !in Prefs.hiddenApps(this))
            paintChip()
        }
        col.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = pixelSwitch(app.pkg in Prefs.selected(this)) { on ->
            Prefs.setSelected(this, app.pkg, on)
            paintChip()
            renderStatus()
        }
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        g.addView(row)
    }

    // ======================= 테스트 =======================

    private fun previewCard() {
        val svc = NotiListener.instance
        if (svc == null || !Settings.canDrawOverlays(this)) {
            toast("먼저 위쪽 권한을 허용해 주세요")
            return
        }
        svc.show(
            IslandInfo("preview", applicationInfo.loadIcon(packageManager), "Camera Island",
                "알림 카드가 이렇게 보여요. 크기와 위치는 아래 '알림 카드'에서 바꿀 수 있어요.", trailing = "미리보기")
        )
    }

    private fun testIsland() {
        val svc = NotiListener.instance
        val msg = when {
            !NotiListener.isGranted(this) -> "먼저 알림 접근을 허용해 주세요"
            !Settings.canDrawOverlays(this) -> "먼저 다른 앱 위에 표시를 허용해 주세요"
            svc == null -> "알림 서비스가 아직 연결되지 않았어요. 알림 접근을 껐다가 다시 켜 주세요"
            !svc.hasIsland() -> "섬을 만들지 못했어요. 폰을 재시작해 보세요"
            else -> null
        }
        if (msg != null || svc == null) {
            toast(msg ?: "")
            return
        }
        svc.show(IslandInfo("test", applicationInfo.loadIcon(packageManager), "Camera Island", "섬이 잘 동작하고 있어요", trailing = "테스트"))
    }

    private fun testNotification() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // 이 앱의 알림 권한이 꺼져 있으면(한 번 거절하면 다시 묻지 않음) 진짜 알림 대신 섬에 바로 띄움
            val svc = NotiListener.instance
            if (svc == null || !Settings.canDrawOverlays(this)) {
                toast("먼저 위쪽 권한을 허용해 주세요")
                return
            }
            toast("알림 권한이 꺼져 있어 3초 뒤 섬에 바로 띄울게요. 홈으로 나가 보세요")
            root.postDelayed({
                svc.show(IslandInfo("test-noti", applicationInfo.loadIcon(packageManager), "Camera Island",
                    "섬에 알림이 잘 떠요", trailing = "테스트"))
            }, 3000)
            return
        }
        toast("3초 뒤에 알림이 와요. 홈으로 나가 보세요")
        root.postDelayed({
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel("test") == null) {
                nm.createNotificationChannel(NotificationChannel("test", "테스트", NotificationManager.IMPORTANCE_DEFAULT))
            }
            nm.notify(
                1,
                Notification.Builder(this, "test")
                    .setSmallIcon(R.drawable.ic_bell)
                    .setContentTitle("Camera Island")
                    .setContentText("섬에 알림이 잘 떠요")
                    .setAutoCancel(true)
                    .build()
            )
        }, 3000)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ======================= 픽셀 설정 스타일 부품 =======================

    private fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    /** 묶음 제목 (강조색, 작은 글씨) */
    private fun section(t: String) {
        root.addView(TextView(this).apply {
            text = t
            textSize = 14f
            typeface = PixelStyle.text(500)
            setTextColor(cPri)
            setPadding(dp(20), dp(24), dp(20), dp(10))
        })
    }

    /** 타일 묶음. 행을 다 넣은 뒤 finish()로 모서리를 다듬음 */
    private fun group(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        root.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** 픽셀 설정처럼: 묶음의 처음·끝은 크게 둥글게, 가운데는 살짝, 행 사이 2dp 틈 */
    private fun finish(g: LinearLayout) {
        val n = g.childCount
        val big = dpf(24f)
        val small = dpf(4f)
        for (i in 0 until n) {
            val v = g.getChildAt(i)
            val top = if (i == 0) big else small
            val bottom = if (i == n - 1) big else small
            val radii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            val tile = GradientDrawable().apply { setColor(cTile); cornerRadii = radii }
            val mask = GradientDrawable().apply { setColor(Color.WHITE); cornerRadii = radii }
            v.background = if (v.isClickable) RippleDrawable(ColorStateList.valueOf(withAlpha(cOn, 0x1F)), tile, mask) else tile
            val lp = (v.layoutParams as? LinearLayout.LayoutParams)
                ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = if (i == 0) 0 else dp(2)
            v.layoutParams = lp
        }
    }

    private fun baseRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(72)
        setPadding(dp(20), dp(14), dp(20), dp(14))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun titleText(t: String) = TextView(this).apply {
        text = t
        textSize = 17f
        typeface = PixelStyle.text(400)
        setTextColor(cOn)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun summaryText(t: String) = TextView(this).apply {
        text = t
        textSize = 14f
        typeface = PixelStyle.text(400)
        setTextColor(cOnVar)
        setPadding(0, dp(2), 0, 0)
    }

    private fun textCol(title: String, summary: String?) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(titleText(title))
        if (!summary.isNullOrEmpty()) addView(summaryText(summary))
    }

    private fun pixelSwitch(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        isChecked = checked
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(if (dark) cOnPriC else Color.WHITE, cOutline))
        trackTintList = ColorStateList(states, intArrayOf(cPri, cField))
        setOnCheckedChangeListener { _, on -> onChange(on) }
    }

    private fun switchRow(g: LinearLayout, title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
        val row = baseRow()
        row.addView(textCol(title, summary), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = pixelSwitch(checked, onChange)
        row.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(16) })
        row.setOnClickListener { sw.toggle() }
        g.addView(row)
    }

    private fun sliderRow(
        g: LinearLayout, title: String, min: Int, max: Int, value: Int,
        fmt: (Int) -> String, onStop: (() -> Unit)? = null, onChange: (Int) -> Unit,
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(8), 0)
        }
        top.addView(titleText(title), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val valueText = TextView(this).apply {
            textSize = 14f
            typeface = PixelStyle.text(500)
            setTextColor(cPri)
            text = fmt(value)
        }
        top.addView(valueText)
        row.addView(top)
        row.addView(SeekBar(this).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            progressTintList = ColorStateList.valueOf(cPri)
            thumbTintList = ColorStateList.valueOf(cPri)
            progressBackgroundTintList = ColorStateList.valueOf(cPriC)
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                    valueText.text = fmt(v + min)
                    if (fromUser) onChange(v + min)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { onStop?.invoke() }
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        g.addView(row)
    }

    private fun actionRow(g: LinearLayout, title: String, summary: String?, onClick: () -> Unit) {
        val row = baseRow()
        row.addView(textCol(title, summary), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 22f
            setTextColor(cOnVar)
        })
        row.setOnClickListener { onClick() }
        g.addView(row)
    }

    private fun infoRow(g: LinearLayout, title: String, summary: String?) {
        val row = baseRow()
        row.addView(textCol(title, summary), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        g.addView(row)
    }

    private fun noteRow(g: LinearLayout, text: String) {
        val row = baseRow().apply { minimumHeight = 0 }
        row.addView(summaryText(text))
        g.addView(row)
    }

    private fun fieldRow(g: LinearLayout, title: String, summary: String, hint: String, value: String, onChange: (String) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        row.addView(textCol(title, summary))
        row.addView(EditText(this).apply {
            this.hint = hint
            setSingleLine()
            setText(value)
            textSize = 16f
            typeface = PixelStyle.text(400)
            setTextColor(cOn)
            setHintTextColor(cOnVar)
            background = GradientDrawable().apply { setColor(cField); cornerRadius = dpf(16f) }
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = onChange(s?.toString().orEmpty())
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        g.addView(row)
    }

    /** 상태 행: 초록/주황 점 + 설명 + (필요하면) 허용 버튼 */
    private fun statusRow(g: LinearLayout, ok: Boolean, title: String, summary: String, button: String?, onClick: (() -> Unit)?) {
        val row = baseRow()
        row.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (ok) PixelStyle.GREEN else Color.parseColor("#FFB4A9"))
            }
        }, LinearLayout.LayoutParams(dp(12), dp(12)).apply { marginEnd = dp(16) })
        row.addView(textCol(title, summary), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (button != null && onClick != null) {
            row.addView(TextView(this).apply {
                text = button
                textSize = 14f
                typeface = PixelStyle.text(500)
                setTextColor(cOnPriC)
                gravity = Gravity.CENTER
                background = RippleDrawable(ColorStateList.valueOf(withAlpha(cOnPriC, 0x1F)),
                    GradientDrawable().apply { setColor(cPriC); cornerRadius = dpf(20f) }, null)
                setPadding(dp(18), dp(10), dp(18), dp(10))
                setOnClickListener { onClick() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
        }
        g.addView(row)
    }
}
