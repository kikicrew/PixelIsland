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
            text = getString(R.string.subtitle)
            textSize = 15f
            typeface = PixelStyle.text(400)
            setTextColor(cOnVar)
            setPadding(dp(8), 0, dp(8), dp(20))
        })

        hero()

        // 상태
        statusGroup = group()

        // ---------- 표시할 것 ----------
        section(getString(R.string.sec_show))
        group().also { g ->
            switchRow(g, getString(R.string.show_alerts), getString(R.string.show_alerts_sum), Prefs.enabled(this)) {
                Prefs.setEnabled(this, it); NotiListener.instance?.applySettings()
            }
            // 섬을 쓰는 동안 시스템 팝업 끄기 (adb로 권한을 줘야 동작)
            hadWrite = HeadsUp.canWrite(this)
            switchRow(g, getString(R.string.hide_popups),
                getString(if (hadWrite) R.string.hide_popups_sum else R.string.hide_popups_need), Prefs.hidePopups(this)) {
                Prefs.setHidePopups(this, it)
                if (!it) HeadsUp.forceOn(this)
                NotiListener.instance?.applySettings()
            }
            if (!hadWrite) actionRow(g, getString(R.string.copy_adb), getString(R.string.copy_adb_sum)) {
                copyCmd("adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS")
            }
            // 다시 설치해서 권한이 없는데 팝업이 꺼진 채 남은 경우: 되돌리는 명령
            if (!hadWrite && HeadsUp.suppressed(this))
                actionRow(g, getString(R.string.restore_popups), getString(R.string.restore_popups_sum)) { copyCmd(HeadsUp.RESTORE_CMD) }
            switchRow(g, getString(R.string.music), getString(R.string.music_sum), Prefs.music(this)) {
                Prefs.setMusic(this, it); NotiListener.instance?.refreshMedia()
            }
            switchRow(g, getString(R.string.activities), getString(R.string.activities_sum), Prefs.activities(this)) {
                Prefs.setActivities(this, it); NotiListener.instance?.refreshMedia()
            }
            switchRow(g, getString(R.string.events), getString(R.string.events_sum), Prefs.events(this)) {
                Prefs.setEvents(this, it)
            }
            switchRow(g, getString(R.string.unlock), getString(R.string.unlock_sum), Prefs.unlock(this)) {
                Prefs.setUnlock(this, it)
            }
            switchRow(g, getString(R.string.skip_quiet), getString(R.string.skip_quiet_sum), Prefs.skipQuiet(this)) {
                Prefs.setSkipQuiet(this, it)
            }
            fieldRow(g, getString(R.string.keywords), getString(R.string.keywords_sum),
                getString(R.string.keywords_hint), Prefs.keywordsRaw(this)) { Prefs.setKeywords(this, it) }
            finish(g)
        }

        // ---------- 평소 섬 ----------
        section(getString(R.string.sec_idle))
        group().also { g ->
            switchRow(g, getString(R.string.always_show), getString(R.string.always_show_sum), Prefs.idlePill(this)) {
                Prefs.setIdlePill(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, getString(R.string.width), 0, 160, Prefs.idleWdp(this), { if (it == 0) getString(R.string.fit_camera) else getString(R.string.dp_value, it) }) {
                Prefs.setIdleWdp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, getString(R.string.height), 0, 60, Prefs.idleHdp(this), { if (it == 0) getString(R.string.fit_camera) else getString(R.string.dp_value, it) }) {
                Prefs.setIdleHdp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, getString(R.string.ring_pad), 0, 16, Prefs.ringPadDp(this), { getString(R.string.dp_value, it) }) {
                Prefs.setRingPadDp(this, it); NotiListener.instance?.applySettings()
            }
            actionRow(g, getString(R.string.reset_fit), null) {
                Prefs.setIdleWdp(this, 0); Prefs.setIdleHdp(this, 0)
                NotiListener.instance?.applySettings(); recreate()
            }
            finish(g)
        }

        // ---------- 음악 섬 ----------
        section(getString(R.string.sec_music))
        group().also { g ->
            switchRow(g, getString(R.string.music_text), getString(R.string.music_text_sum), Prefs.musicText(this)) {
                Prefs.setMusicText(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, getString(R.string.left_max), 12, 48, Prefs.leftPct(this), { getString(R.string.pct_screen, it) }) {
                Prefs.setLeftPct(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, getString(R.string.right_max), 8, 48, Prefs.rightPct(this), { getString(R.string.pct_screen, it) }) {
                Prefs.setRightPct(this, it); NotiListener.instance?.applySettings()
            }
            noteRow(g, getString(R.string.music_note))
            finish(g)
        }

        // ---------- 알림 카드 ----------
        section(getString(R.string.sec_card))
        group().also { g ->
            sliderRow(g, getString(R.string.width), 0, 440, Prefs.cardWdp(this), { if (it == 0) getString(R.string.auto) else getString(R.string.dp_value, it) }) {
                Prefs.setCardWdp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, getString(R.string.min_height), 0, 300, Prefs.cardHdp(this), { if (it == 0) getString(R.string.fit_content) else getString(R.string.dp_value, it) }) {
                Prefs.setCardHdp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, getString(R.string.position), 0, 160, Prefs.cardDropDp(this), { if (it == 0) getString(R.string.at_camera) else getString(R.string.dp_down, it) },
                onStop = { previewCard() }) {
                Prefs.setCardDropDp(this, it); NotiListener.instance?.applySettings()
            }
            sliderRow(g, getString(R.string.duration), 2, 10, (Prefs.durationMs(this) / 1000).toInt(), { getString(R.string.seconds, it) }) {
                Prefs.setDurationMs(this, it * 1000L)
            }
            actionRow(g, getString(R.string.preview), getString(R.string.preview_sum)) { previewCard() }
            actionRow(g, getString(R.string.defaults), null) {
                Prefs.setCardWdp(this, 0); Prefs.setCardHdp(this, 0); Prefs.setCardDropDp(this, 0)
                NotiListener.instance?.applySettings(); recreate()
            }
            finish(g)
        }

        // ---------- 효과 ----------
        section(getString(R.string.sec_effects))
        group().also { g ->
            switchRow(g, getString(R.string.glow), getString(R.string.glow_sum), Prefs.glow(this)) {
                Prefs.setGlow(this, it); NotiListener.instance?.applySettings()
            }
            finish(g)
        }

        // ---------- 조작법 ----------
        section(getString(R.string.sec_gestures))
        group().also { g ->
            noteRow(g, getString(R.string.g_where))
            for ((t, s) in listOf(
                R.string.g_tap to R.string.g_tap_sum,
                R.string.g_hold to R.string.g_hold_sum,
                R.string.g_up to R.string.g_up_sum,
                R.string.g_side to R.string.g_side_sum,
            )) infoRow(g, getString(t), getString(s))
            finish(g)
        }

        // ---------- 테스트 ----------
        section(getString(R.string.sec_test))
        group().also { g ->
            actionRow(g, getString(R.string.test_island), getString(R.string.test_island_sum)) { testIsland() }
            actionRow(g, getString(R.string.test_noti), getString(R.string.test_noti_sum)) { testNotification() }
            finish(g)
        }

        // ---------- 알림 받을 앱 ----------
        section(getString(R.string.sec_apps))
        search = EditText(this).apply {
            hint = getString(R.string.search_apps)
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
        infoRow(listGroup, getString(R.string.loading_apps), null)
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

    private var hadWrite = false

    /** adb 명령을 클립보드에 */
    private fun copyCmd(cmd: String) {
        getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("adb", cmd))
        toast(getString(R.string.copied))
    }

    override fun onResume() {
        super.onResume()
        // adb로 권한을 막 받았으면 화면을 다시 그려 안내 문구를 바꿈
        if (HeadsUp.canWrite(this) != hadWrite) { recreate(); return }
        // 권한은 있는데 서비스가 끊겨 있으면 다시 연결 요청
        if (NotiListener.isGranted(this) && NotiListener.instance == null) {
            NotificationListenerService.requestRebind(ComponentName(this, NotiListener::class.java))
        }
        // 섬을 띄울 수 없는 상태면 팝업을 꺼 두지 않음
        if (!NotiListener.isGranted(this) || !Settings.canDrawOverlays(this)) HeadsUp.restore(this)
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
            text = getString(R.string.hero_hint)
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
            statusRow(statusGroup, true, getString(R.string.ready), getString(R.string.apps_selected, count), null, null)
        } else {
            statusRow(statusGroup, listener, getString(R.string.listener_access),
                if (listener) getString(R.string.allowed) else getString(R.string.listener_need),
                if (listener) null else getString(R.string.allow)) { showDisclosure() }
            statusRow(statusGroup, overlay, getString(R.string.overlay_access),
                if (overlay) getString(R.string.allowed) else getString(R.string.overlay_need),
                if (overlay) null else getString(R.string.allow)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            if (listener) statusRow(statusGroup, connected, getString(R.string.service),
                if (connected) getString(R.string.connected) else getString(R.string.connecting), null, null)
        }
        finish(statusGroup)
    }

    /**
     * 알림 접근을 켜기 전에 무엇을 읽고 어떻게 쓰는지 먼저 알림 (Play 사용자 데이터 정책의 '눈에 띄는 공개')
     */
    private fun showDisclosure() {
        android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.disclosure_title))
            .setMessage(getString(R.string.disclosure_msg))
            .setPositiveButton(getString(R.string.agree_continue)) { _, _ -> openListenerSettings() }
            .setNegativeButton(getString(R.string.cancel), null)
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
        if (shown.isEmpty()) infoRow(listGroup, if (apps.isEmpty()) getString(R.string.loading_apps) else getString(R.string.no_apps), null)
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
            chip.text = if (on) getString(R.string.chip_hidden) else getString(R.string.chip_shown)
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
            toast(getString(R.string.toast_grant_first))
            return
        }
        svc.show(
            IslandInfo("preview", applicationInfo.loadIcon(packageManager), "Camera Island",
                getString(R.string.preview_card_text), trailing = getString(R.string.preview))
        )
    }

    private fun testIsland() {
        val svc = NotiListener.instance
        val msg = when {
            !NotiListener.isGranted(this) -> getString(R.string.toast_need_listener)
            !Settings.canDrawOverlays(this) -> getString(R.string.toast_need_overlay)
            svc == null -> getString(R.string.toast_not_connected)
            !svc.hasIsland() -> getString(R.string.toast_no_island)
            else -> null
        }
        if (msg != null || svc == null) {
            toast(msg ?: "")
            return
        }
        svc.show(IslandInfo("test", applicationInfo.loadIcon(packageManager), "Camera Island", getString(R.string.test_works), trailing = getString(R.string.test_tag)))
    }

    private fun testNotification() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // 이 앱의 알림 권한이 꺼져 있으면(한 번 거절하면 다시 묻지 않음) 진짜 알림 대신 섬에 바로 띄움
            val svc = NotiListener.instance
            if (svc == null || !Settings.canDrawOverlays(this)) {
                toast(getString(R.string.toast_grant_first))
                return
            }
            toast(getString(R.string.toast_noti_fallback))
            root.postDelayed({
                svc.show(IslandInfo("test-noti", applicationInfo.loadIcon(packageManager), "Camera Island",
                    getString(R.string.test_noti_text), trailing = getString(R.string.test_tag)))
            }, 3000)
            return
        }
        toast(getString(R.string.toast_noti_soon))
        root.postDelayed({
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel("test") == null) {
                nm.createNotificationChannel(NotificationChannel("test", getString(R.string.test_tag), NotificationManager.IMPORTANCE_DEFAULT))
            }
            nm.notify(
                1,
                Notification.Builder(this, "test")
                    .setSmallIcon(R.drawable.ic_bell)
                    .setContentTitle("Camera Island")
                    .setContentText(getString(R.string.test_noti_text))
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
