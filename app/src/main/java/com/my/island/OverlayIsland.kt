package com.my.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.session.MediaController
import android.os.Build
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 카메라 구멍을 감싸는 다이나믹 아일랜드 (다른 앱 위에 표시 권한 필요)
 *
 *  IDLE      카메라를 감싸는 작은 링
 *  COMPACT   진행 중인 것 1개: 왼쪽 그림 + 오른쪽 글자/파형 (탭 = 열기, 길게 = 펼치기)
 *            2개 이상이면 두 번째는 섬 오른쪽에 떨어진 작은 원으로
 *  EXPANDED  펼친 음악 또는 펼친 진행 작업 (바깥 터치·위로 밀기 = 접기)
 *  ALERT     알림 카드 / EVENT 무음·이어폰·잠금 해제 표시. 끝나면 이전 상태로
 *
 *  전체화면(상태바 숨김)·가로 화면에서는 자동으로 숨음
 */
@SuppressLint("ViewConstructor")
class OverlayIsland(ctx: Context, private val wm: WindowManager) : FrameLayout(ctx) {

    enum class Shape { IDLE, COMPACT, EXPANDED, ALERT, EVENT }

    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private fun dpi(v: Int) = (v * density).roundToInt()

    /** 카메라 바깥 여백(px) */
    var ringPad = dpi(3)
        set(v) {
            field = v
            readCutout()
            if (!animating) settle(shape)
        }

    /** 음악 섬이 카메라 중심에서 왼쪽·오른쪽으로 늘어날 수 있는 최대 길이 (화면 폭 비율) */
    var leftPct = 0.33f
        set(v) { if (field == v) return; field = v; if (!animating) refresh() }
    var rightPct = 0.19f
        set(v) { if (field == v) return; field = v; if (!animating) refresh() }

    /** 음악 재생 중 작은 섬에 노래 제목·가수 표시 */
    var musicText = true
        set(v) {
            if (field == v) return
            field = v
            if (!animating) refresh()
        }

    /** 평소 섬 크기(px). 0이면 카메라 크기에 자동으로 맞춤 */
    var customW = 0
        set(v) {
            if (field == v) return
            field = v
            readCutout()
            if (!animating) settle(shape)
        }
    /** 펼친 카드(알림·음악·타이머) 가로·최소 세로·내려오는 거리 (px, 0 = 자동) */
    var cardW = 0
        set(v) { if (field == v) return; field = v; readCutout(); if (!animating) settle(shape) }
    var cardMinH = 0
        set(v) { if (field == v) return; field = v; if (!animating) settle(shape) }
    var cardDrop = 0
        set(v) { if (field == v) return; field = v; readCutout(); if (!animating) settle(shape) }

    var customH = 0
        set(v) {
            if (field == v) return
            field = v
            readCutout()
            if (!animating) settle(shape)
        }

    /** 아무것도 없을 때도 링을 보여줄지 */
    var idlePill = true
        set(v) {
            field = v
            if (!animating) settle(shape)
        }

    /** 눌렀을 때 PendingIntent 실행 (서비스가 처리) */
    var pendingIntentSender: ((PendingIntent) -> Unit)? = null

    // ======================= 크기 =======================
    private val slack = dpi(12)
    private val pressMargin = dpi(8)
    private var screenW = ctx.resources.displayMetrics.widthPixels
    /** 상태바 높이(px). 이 안의 터치는 상태바 창이 먼저 가져가서 섬에 오지 않음 */
    private var statusH = 0
    /** 상태바 아래로 내려오는 투명 터치 영역 높이 */
    private val touchReach = dpi(24)
    private var hole = Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))
    /** 카메라를 감싸는 원 크기 */
    private fun camW() = hole.width() + ringPad * 2
    /** 평소 섬 너비: 알약(아이폰처럼) 또는 카메라 링 */
    private fun idleW() = if (customW > 0) min(screenW - dpi(24), max(customW, dpi(8))) else camW()
    /** 카메라를 감싸는 원 높이 */
    private fun camH() = hole.height() + ringPad * 2
    /** 평소 섬 높이: 직접 정한 값, 없으면 카메라에 맞춤 */
    private fun idleH() = if (customH > 0) max(customH, dpi(8)) else camH()
    // 평소 섬을 넓게 해 두었으면 그 안에 아이콘·글자가 들어가므로 더 늘리지 않음 (상태바 시계·아이콘·시스템 칩을 덮지 않게)
    private fun baseCompactW() = min(screenW - dpi(24), max(camW() + dpi(46) * 2, idleW()))

    /**
     * 작은 섬이 카메라 중심에서 왼쪽·오른쪽으로 늘어나는 길이(px).
     * 음악이면 제목이 들어갈 만큼 늘어나되, 상태바 시계·아이콘을 가리지 않도록
     * 왼쪽·오른쪽 최대 길이(화면 폭 %) 안에서만 늘어남. 그래서 좌우 길이가 다를 수 있음.
     */
    /**
     * 상태바 왼쪽(시계·칩·알림 아이콘)이 끝나는 x(px). 서비스가 알림 목록으로 추정해 알려 줌. 0 = 모름.
     * 섬 왼쪽 끝이 이보다 왼쪽으로 가지 않게 왼쪽만 줄임 (카메라 옆 아이콘 자리는 남김).
     */
    var leftUsed = 0
        set(v) {
            if (field == v) return
            field = v
            if (animating) return
            if (shape == Shape.COMPACT) refresh() else if (shape == Shape.IDLE) settle(shape)
        }

    /** 카메라 중심에서 왼쪽으로 쓸 수 있는 길이 */
    private fun leftRoom(): Int = if (leftUsed <= 0) Int.MAX_VALUE else hole.centerX() - leftUsed

    /** 원하는 왼쪽 길이를 상태바 왼쪽에 겹치지 않게 줄임. 단 minL(꼭 필요한 자리)보다는 줄이지 않음 */
    private fun fitLeft(want: Int, minL: Int): Int = min(want, max(minL, leftRoom()))

    /** 평소 섬의 왼쪽·오른쪽 길이 */
    private fun idleSides(): Pair<Int, Int> {
        val half = idleW() / 2
        return fitLeft(half, camW() / 2 + dpi(4)) to half
    }

    private fun compactSides(): Pair<Int, Int> {
        val base = baseCompactW() / 2
        val p = primary() as? MediaState
        val half = camW() / 2
        val lead = max(dpi(14), idleH() - dpi(8))
        // 왼쪽 아이콘(앨범아트·앱 아이콘)과 카메라 사이 자리는 꼭 남김
        val minL = half + lead + dpi(12) + ringPad
        if (p == null || !musicText) return fitLeft(base, minL) to base
        val titleW = cTitle.paint.measureText(p.title).roundToInt()
        val artistW = if (p.artist.isEmpty()) 0 else cArtist.paint.measureText(p.artist).roundToInt() + dpi(8)
        val wantL = half + dpi(10) + titleW + dpi(8) + lead + dpi(4) + ringPad
        val waveR = half + dpi(10) + dpi(22) + dpi(10) + ringPad
        val wantR = waveR + artistW
        val maxL = min((screenW * leftPct).roundToInt(), hole.centerX() - dpi(6))
        val maxR = min((screenW * rightPct).roundToInt(), screenW - hole.centerX() - dpi(6))
        val l = fitLeft(min(max(wantL, base), maxL), minL)   // 자리가 모자라면 제목이 저절로 숨음
        val r = min(max(wantR, waveR), max(maxR, waveR))
        return l to r
    }
    private fun compactW(): Int = compactSides().let { it.first + it.second }
    /** 카메라 중심 기준 섬 중심의 좌우 치우침 (음수 = 왼쪽) */
    private fun compactOff(): Int = compactSides().let { (it.second - it.first) / 2 }
    // 평소 섬이 넓으면 조금만 늘림 (상태바 아이콘·시스템 칩을 덜 덮게)
    private fun eventW() = min(screenW - dpi(24), max(camW() + dpi(72) * 2, idleW() + dpi(40)))
    private fun expW() = if (cardW > 0) min(screenW - dpi(8), max(cardW, dpi(120))) else min(screenW - dpi(20), dpi(440))
    /** 펼친 카드 안 내용이 시작하는 높이: 카메라 아래부터 (카드를 내렸으면 그만큼 덜) */
    private fun contentTop() = max(dpi(14), idleH() + dpi(6) - cardDrop)
    private fun cardH(content: Int) = max(max(content, idleH() * 2), cardMinH)
    /** 섬은 항상 카메라 중심에 맞춰 위아래로 놓임 */
    private fun windowTop() = max(0, hole.centerY() - idleH() / 2)

    private fun overlayParams(title: String) = WindowManager.LayoutParams(
        1, 1,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        this.title = title
    }

    private val params = overlayParams("PixelIsland")

    private val bg = GradientDrawable().apply { setColor(Color.BLACK) }
    private val card = FrameLayout(ctx)

    // 작은 섬
    private val compactView = LinearLayout(ctx)
    private val cLead = ImageView(ctx)
    private val cWave = WaveView(ctx)
    private val cText = TextView(ctx)
    private val cTitle = TextView(ctx)
    private val cArtist = TextView(ctx)

    // 시스템 이벤트
    private val eventView = LinearLayout(ctx)
    private val eLabel = TextView(ctx)
    private val eValue = TextView(ctx)
    private val eLock = LockView(ctx)
    private val eIcon = ImageView(ctx)

    // 색 효과: 테두리(keyline)와 펼친 카드 뒤 은은한 색
    /** 테두리·배경 빛 효과 켜기 */
    var glow = true
    private val tintBg = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT))
    private val tint = View(ctx)

    /** 작은 섬이 처음 나타날 때, 섬 바로 아래(눌리는 곳)에 잠깐 보이는 작은 손잡이 */
    private val hint = View(ctx).apply {
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 2f * ctx.resources.displayMetrics.density }
        alpha = 0f
    }
    private var alertAccent = Color.WHITE

    // 좌우로 밀거나 작은 원을 눌러 앞으로 가져온 항목
    private var preferKey: String? = null

    // 알림 카드
    private val alertView = LinearLayout(ctx)
    private val aIcon = ImageView(ctx)
    private val aTitle = TextView(ctx)
    private val aApp = TextView(ctx)
    private val aBody = TextView(ctx)
    private val aActions = LinearLayout(ctx)

    // 펼친 음악
    private val mediaView = LinearLayout(ctx)
    private val mArt = ImageView(ctx)
    private val mTitle = TextView(ctx)
    private val mArtist = TextView(ctx)
    private val mWave = WaveView(ctx)
    private val mElapsed = TextView(ctx)
    private val mRemain = TextView(ctx)
    private val mBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal)
    private val mPlay = ImageButton(ctx)

    // 펼친 진행 작업
    private val actView = LinearLayout(ctx)
    private val xIcon = ImageView(ctx)
    private val xTitle = TextView(ctx)
    private val xText = TextView(ctx)
    private val xBig = TextView(ctx)
    private val xBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal)
    private val xActions = LinearLayout(ctx)
    private var xActionsKey: Any? = null          // 버튼을 다시 만들 필요가 있는지 (매번 만들면 누르는 중에 사라짐)

    private val allViews: List<View> get() = listOf(compactView, eventView, alertView, mediaView, actView)

    // ======================= 상태 =======================
    private var shape = Shape.IDLE
    private var media: MediaState? = null
    private val activities = LinkedHashMap<String, ActivityState>()
    private var openKey: String? = null
    private var pop: Any? = null                  // 지금 보이는 IslandInfo 또는 EventInfo
    private val queue = ArrayDeque<Pair<Any, Long>>()
    private val popTimeout = Runnable { pop = null; resetAlertLong(); refresh() }
    private var alertLong = false                 // 알림을 길게 눌러 전체 내용 보는 중

    private var hiddenFullscreen = false
    private var landscape = false
    private val hidden: Boolean get() = hiddenFullscreen || landscape
    /** 전체화면·가로라서 섬이 숨어 있는지 */
    val isHidden: Boolean get() = hidden
    /** 숨김 상태가 바뀔 때 (시스템 팝업을 다시 켜고 끄는 데 씀) */
    var onHiddenChanged: ((Boolean) -> Unit)? = null
    /** 전화·알람 카드를 사용자가 닫았을 때 (알림은 아직 살아 있을 수 있음) */
    var onStickyClosed: ((String) -> Unit)? = null
    private var lastHidden = false

    private var animating = false
    private var anim: ValueAnimator? = null
    private var curW = 0f
    private var curH = 0f
    private var curR = 0f
    private var curTop = 0f                       // 카드를 아래로 내린 거리
    private var curOff = 0f                       // 섬 중심이 카메라 중심에서 좌우로 치우친 정도
    private var winX = 0

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (shape == Shape.COMPACT || shape == Shape.EXPANDED) postDelayed(this, 500)
        }
    }

    // 누르는 느낌
    private var pressed = false
    private var pressAnim: ValueAnimator? = null
    private val holdGrow = Runnable {
        if (pressed && (shape == Shape.COMPACT || (shape == Shape.ALERT && !alertLong)))
            animatePress(1.06f, 300L) { f -> easeInOut(f) }
    }

    // 떨어진 작은 원 (두 번째 진행 중인 것)
    private val bubble = Bubble()

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (shape != Shape.IDLE) performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            when (shape) {
                Shape.ALERT -> { (pop as? IslandInfo)?.onTap?.invoke(); dismissPop() }
                Shape.EVENT -> dismissPop()
                // 작은 섬 탭 = 펼치기. 앱 열기는 펼친 카드 안의 '열기' 버튼으로 (실수로 앱이 열리지 않게)
                Shape.COMPACT -> { openKey = primary()?.let { keyOf(it) }; refresh() }
                Shape.EXPANDED -> { open(primary()); openKey = null; refresh() }
                Shape.IDLE -> {}
            }
            return true
        }
        override fun onLongPress(e: MotionEvent) {
            if (shape == Shape.ALERT && !alertLong) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                pressed = false
                removeCallbacks(holdGrow)
                releasePress()
                expandAlert()
                return
            }
            if (shape == Shape.COMPACT) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                pressed = false
                removeCallbacks(holdGrow)
                releasePress()
                openKey = primary()?.let { keyOf(it) }
                refresh()
            }
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val horizontal = kotlin.math.abs(velocityX) > kotlin.math.abs(velocityY)
            // 좌우로 밀기: 섬과 작은 원 자리 바꾸기
            if (horizontal && kotlin.math.abs(velocityX) > 900 && shape == Shape.COMPACT) {
                swap(); return true
            }
            // 아래로 당기기: 펼치기
            if (!horizontal && velocityY > 600) {
                when (shape) {
                    Shape.COMPACT -> {
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        openKey = primary()?.let { keyOf(it) }
                        refresh()
                    }
                    Shape.ALERT -> if (!alertLong) { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); expandAlert() }
                    else -> return false
                }
                return true
            }
            // 위로 밀기: 접기·닫기
            if (!horizontal && velocityY < -600) {
                when (shape) {
                    Shape.ALERT, Shape.EVENT -> dismissPop()
                    Shape.EXPANDED -> { openKey = null; refresh() }
                    else -> return false
                }
                return true
            }
            return false
        }
    })

    init {
        clipChildren = false
        card.background = bg
        card.outlineProvider = ViewOutlineProvider.BACKGROUND
        card.clipToOutline = true
        tint.background = tintBg
        tint.alpha = 0f
        card.addView(tint, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        buildCompact()
        buildEvent()
        buildAlert()
        buildMedia()
        buildActivity()
        addView(card, FrameLayout.LayoutParams(1, 1))
        addView(hint, FrameLayout.LayoutParams(1, 1))

        // 전체화면(상태바 숨김)이면 섬도 숨김
        setOnApplyWindowInsetsListener { _, insets ->
            val fs = !insets.isVisible(WindowInsets.Type.statusBars())
            if (fs != hiddenFullscreen) {
                hiddenFullscreen = fs
                applyHidden()
            }
            insets
        }
    }

    // ======================= 외부 API =======================

    fun attach() {
        landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        readCutout()
        curW = idleW().toFloat(); curH = idleH().toFloat(); curR = curH / 2f
        settle(Shape.IDLE)
        wm.addView(this, params)
        alpha = if (hidden) 0f else 1f
    }

    fun detach() {
        anim?.cancel()
        removeCallbacks(popTimeout)
        removeCallbacks(ticker)
        bubble.remove()
        try { wm.removeView(this) } catch (_: Exception) {}
    }

    /** 알림 카드. 여러 개면 차례대로 */
    fun alert(info: IslandInfo, durationMs: Long = 4000) = enqueue(info, durationMs)

    /** 무음·이어폰 같은 짧은 표시 */
    fun event(info: EventInfo, durationMs: Long = 2200) = enqueue(info, durationMs)

    /** 음악 상태 (null = 끝) */
    fun setMedia(m: MediaState?) {
        media = m
        refresh()
    }

    /** 진행 중인 작업 추가·갱신 */
    fun setActivity(a: ActivityState) {
        activities.remove(a.key)
        activities[a.key] = a
        refresh()
    }

    fun removeActivity(key: String) {
        if (activities.remove(key) != null) {
            if (openKey == key) openKey = null
            refresh()
        }
    }

    // ======================= 무엇을 보여줄지 =======================

    /** 우선순위: 재생 중인 음악 > 최근 갱신된 작업 > 일시정지된 음악 */
    private fun items(): List<Any> {
        val list = mutableListOf<Any>()
        val m = media
        val acts = activities.values.reversed()
        if (m != null && m.playing) {
            list.add(m); list.addAll(acts)
        } else {
            list.addAll(acts); if (m != null) list.add(m)
        }
        // 사용자가 앞으로 가져온 항목이 있으면 맨 앞으로
        val pk = preferKey
        if (pk != null) {
            val i = list.indexOfFirst { keyOf(it) == pk }
            if (i > 0) list.add(0, list.removeAt(i)) else if (i < 0) preferKey = null
        }
        return list
    }

    /** 섬과 작은 원의 자리 바꾸기 */
    private fun swap() {
        val sec = secondary() ?: return
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        preferKey = keyOf(sec)
        animatePress(0.9f, 90L) { f -> f }
        postDelayed({ releasePress() }, 90)
        refresh()
    }

    private fun primary(): Any? = items().firstOrNull()
    private fun secondary(): Any? = items().getOrNull(1)
    private fun keyOf(x: Any): String = if (x is ActivityState) x.key else "media"

    private fun desired(): Shape {
        val p = primary()
        return when {
            pop is IslandInfo -> Shape.ALERT
            pop is EventInfo -> Shape.EVENT
            p != null && openKey == keyOf(p) -> Shape.EXPANDED
            p != null -> Shape.COMPACT
            else -> Shape.IDLE
        }
    }

    private fun enqueue(item: Any, ms: Long) {
        if (hidden) return                         // 전체화면에서는 시스템 알림만
        if (item is IslandInfo) {
            // 같은 알림이 갱신됨(전화 시간, 메시지 추가 등): 자리를 지키고 내용만 바꿈
            val cur = pop as? IslandInfo
            if (cur != null && cur.key == item.key) {
                pop = item
                bindAlert(item)
                if (!item.sticky && !alertLong) { removeCallbacks(popTimeout); postDelayed(popTimeout, ms) }
                if (!animating && shape == Shape.ALERT && sizeFor(Shape.ALERT).h.roundToInt() != curH.roundToInt())
                    transition(Shape.ALERT, force = true)
                return
            }
            queue.removeAll { (it.first as? IslandInfo)?.key == item.key }
            // 전화·알람은 줄 서지 않고 바로 앞으로
            if (item.sticky) {
                queue.addFirst(item to ms)
                if (pop == null || (pop as? IslandInfo)?.sticky != true) nextPop()
                return
            }
        }
        queue.addLast(item to ms)
        if (pop == null) nextPop()
    }

    private fun nextPop() {
        val n = queue.removeFirstOrNull() ?: return
        val sameKind = (pop is IslandInfo && n.first is IslandInfo)
        resetAlertLong()
        pop = n.first
        when (val x = n.first) {
            is IslandInfo -> bindAlert(x)
            is EventInfo -> bindEvent(x)
        }
        removeCallbacks(popTimeout)
        if ((n.first as? IslandInfo)?.sticky != true) postDelayed(popTimeout, n.second)
        if (sameKind && shape == Shape.ALERT) transition(Shape.ALERT, force = true) else refresh()
    }

    /** 알림이 사라졌을 때 (전화를 받았거나 끊김, 알람을 끔) 그 카드도 닫음 */
    fun dismissAlert(key: String) {
        queue.removeAll { (it.first as? IslandInfo)?.key == key }
        if ((pop as? IslandInfo)?.key == key) dismissPop(byUser = false)
    }

    private fun dismissPop(byUser: Boolean = true) {
        removeCallbacks(popTimeout)
        val closed = (pop as? IslandInfo)?.takeIf { it.sticky && byUser }
        pop = null
        resetAlertLong()
        refresh()
        closed?.let { onStickyClosed?.invoke(it.key) }
    }

    private fun resetAlertLong() {
        alertLong = false
        aBody.maxLines = 2
    }

    /** 알림 길게 누르기: 자동으로 닫히지 않고 전체 내용(최대 8줄)을 보여줌 */
    private fun expandAlert() {
        if (alertLong) return
        alertLong = true
        removeCallbacks(popTimeout)
        aBody.maxLines = 8
        transition(Shape.ALERT, force = true)
    }

    private fun refresh() {
        val p = primary()
        if (openKey != null && (p == null || keyOf(p) != openKey)) openKey = null
        if (p != null) { bindCompact(p); bindExpanded(p) }
        val target = desired()
        if (target != shape) {
            transition(target)
        } else if (!animating && shape == Shape.EXPANDED &&
            sizeFor(shape).h.roundToInt() != curH.roundToInt()
        ) {
            transition(shape, force = true)          // 내용 길이가 바뀌면 크기만 다시 맞춤
        } else if (!animating && shape == Shape.COMPACT &&
            (kotlin.math.abs(compactW() - curW) > 1f || kotlin.math.abs(compactOff() - curOff) > 1f)
        ) {
            transition(shape, force = true)          // 곡이 바뀌어 제목 길이가 달라지면 너비를 부드럽게 맞춤
        }
        updateBubble()
    }

    private fun contentFor(s: Shape): View? = when (s) {
        Shape.IDLE -> null
        Shape.COMPACT -> compactView
        Shape.EVENT -> eventView
        Shape.ALERT -> alertView
        Shape.EXPANDED -> if (primary() is MediaState) mediaView else actView
    }

    private data class Size(val w: Float, val h: Float, val r: Float, val off: Float = 0f, val top: Float = 0f)

    private fun sizeFor(s: Shape): Size = when (s) {
        Shape.IDLE -> idleSides().let { (l, r) -> Size((l + r).toFloat(), idleH().toFloat(), idleH() / 2f, (r - l) / 2f) }
        Shape.COMPACT -> Size(compactW().toFloat(), idleH().toFloat(), idleH() / 2f, compactOff().toFloat())
        Shape.EVENT -> Size(eventWidth().toFloat(), idleH().toFloat(), idleH() / 2f)
        Shape.ALERT -> Size(expW().toFloat(), cardH(measure(alertView)).toFloat(), dp(28f), top = cardDrop.toFloat())
        Shape.EXPANDED -> {
            val v = contentFor(s) ?: actView
            Size(expW().toFloat(), cardH(measure(v)).toFloat(), dp(32f), top = cardDrop.toFloat())
        }
    }

    private fun measure(v: View): Int {
        v.measure(
            View.MeasureSpec.makeMeasureSpec(expW(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return v.measuredHeight
    }

    // ======================= 모양 바꾸기 (젤리 + 흐림) =======================

    private fun transition(to: Shape, force: Boolean = false) {
        if (to == shape && !force) return
        val target = sizeFor(to)
        val growing = target.w * target.h > curW * curH
        val incoming = contentFor(to)
        val views = allViews
        val startAlpha = views.associateWith { it.alpha }
        val startCardAlpha = card.alpha
        val startTint = tint.alpha
        val accent = accentFor(to)
        val tintTarget = if (glow && accent != null && (to == Shape.EXPANDED || to == Shape.ALERT)) 1f else 0f
        if (accent != null && tintTarget > 0f) {
            tintBg.colors = intArrayOf(withAlpha(accent, 0x55), withAlpha(accent, 0x14), Color.TRANSPARENT)
        }
        keyline(accent)
        val fw = curW
        val fo = curOff
        val fh = curH
        val ft = curTop
        val fr = curR
        if (to == Shape.COMPACT && shape == Shape.IDLE) hintPending = true   // 새로 나타날 때만 손잡이 안내
        shape = to

        setWindow(max(fw, target.w).roundToInt() + slack * 2, max(fh + ft, target.h + target.top).roundToInt() + slack, touchable = true,
            extra = max(kotlin.math.abs(fo), kotlin.math.abs(target.off)).roundToInt())
        if (incoming != null) {
            incoming.pivotX = (incoming.layoutParams?.width ?: 0) / 2f
            incoming.pivotY = 0f
        }

        val ms = if (growing) 760L else 480L
        val blurMax = dp(10f)
        anim?.cancel()
        animating = true
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = LinearInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                val t = f * ms / 1000f
                // 가로·세로를 서로 다른 스프링으로 움직여 젤리처럼 늘어나는 느낌
                val kw = if (growing) spring(t, 0.76, 0.40) else damped(t, 0.30)
                val kh = if (growing) spring(t, 0.68, 0.48) else damped(t, 0.36)
                curW = fw + (target.w - fw) * kw
                curOff = fo + (target.off - fo) * kw
                curH = fh + (target.h - fh) * kh
                curTop = ft + (target.top - ft) * kh
                curR = fr + (target.r - fr) * kh.coerceIn(0f, 1f)
                setCard()

                for (v in views) {
                    val a0 = startAlpha[v] ?: 0f
                    if (v === incoming) {
                        val c = ((f - 0.32f) / 0.38f).coerceIn(0f, 1f)
                        v.alpha = a0 + (1f - a0) * c
                        v.scaleX = 0.94f + 0.06f * c
                        v.scaleY = 0.94f + 0.06f * c
                        blur(v, (1f - c) * blurMax)
                    } else if (a0 > 0f) {
                        val o = (f / 0.25f).coerceIn(0f, 1f)
                        v.alpha = a0 * (1f - o)
                        blur(v, o * blurMax)
                    }
                }
                val tc = ((f - 0.25f) / 0.45f).coerceIn(0f, 1f)
                tint.alpha = startTint + (tintTarget - startTint) * tc
                if (!idlePill) {
                    card.alpha = if (to == Shape.IDLE) startCardAlpha * (1f - ((f - 0.6f) / 0.4f).coerceIn(0f, 1f))
                    else max(startCardAlpha, (f / 0.12f).coerceIn(0f, 1f))
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    animating = false
                    if (cancelled) return
                    settle(to)
                    if (pop == null && queue.isNotEmpty()) postDelayed({ if (pop == null) nextPop() }, 120)
                }
            })
            start()
        }

        removeCallbacks(ticker)
        if (to == Shape.COMPACT || to == Shape.EXPANDED) { tick(); postDelayed(ticker, 500) }
        updateBubble()
    }

    private fun blur(v: View, r: Float) {
        if (Build.VERSION.SDK_INT < 31) return
        v.setRenderEffect(if (r < 0.5f || v.alpha <= 0f) null else RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
    }

    /** 애니메이션이 끝난 뒤: 창을 딱 맞는 크기로 줄이고 정리 */
    private fun settle(s: Shape) {
        val size = sizeFor(s)
        curW = size.w; curH = size.h; curR = size.r; curOff = size.off; curTop = size.top
        val on = contentFor(s)
        for (v in allViews) {
            v.alpha = if (v === on) 1f else 0f
            v.scaleX = 1f; v.scaleY = 1f
            blur(v, 0f)
        }
        card.alpha = if (s == Shape.IDLE && !idlePill) 0f else 1f
        val acc = accentFor(s)
        tint.alpha = if (glow && acc != null && (s == Shape.EXPANDED || s == Shape.ALERT)) 1f else 0f
        keyline(acc)
        val m = media
        cWave.playing = m != null && m.playing && s == Shape.COMPACT && primary() is MediaState
        mWave.playing = m != null && m.playing && s == Shape.EXPANDED
        val margin = if (s == Shape.IDLE) 0 else pressMargin
        // 작은 섬은 통째로 상태바 안에 있어 눌리지 않음 → 창을 상태바 아래까지 투명하게 늘려 그 부분으로 누르고 끌어내림
        val reach = if (s == Shape.COMPACT || s == Shape.EVENT) statusH - windowTop() + touchReach else 0
        setWindow(size.w.roundToInt() + margin * 2, max((size.h + size.top).roundToInt() + margin, reach), extra = kotlin.math.abs(size.off).roundToInt(),
            touchable = s != Shape.IDLE, watchOutside = s == Shape.EXPANDED || (s == Shape.ALERT && alertLong))
        if (s == Shape.COMPACT && hintPending) { hintPending = false; showHint() } else if (s != Shape.COMPACT) hideHint()
        updateBubble()
    }

    // ======================= 누를 곳 안내 =======================

    private var hintPending = false
    private val hintFade = Runnable { hint.animate().alpha(0f).setDuration(400).start() }

    private fun showHint() {
        if (hidden || statusH <= 0) return
        placeHint()
        removeCallbacks(hintFade)
        hint.animate().cancel()
        hint.animate().alpha(0.55f).setDuration(250).start()
        postDelayed(hintFade, 2600)
    }

    private fun hideHint() {
        removeCallbacks(hintFade)
        if (hint.alpha > 0f) hint.animate().alpha(0f).setDuration(150).start()
    }

    private fun placeHint() {
        val w = dpi(36)
        hint.layoutParams = (hint.layoutParams as FrameLayout.LayoutParams).apply {
            width = w
            height = dpi(4)
            leftMargin = hole.centerX() - winX - w / 2
            topMargin = statusH - windowTop() + dpi(8)
        }
    }

    private fun setWindow(w: Int, h: Int, extra: Int = 0, touchable: Boolean, watchOutside: Boolean = false) {
        val winW = min(screenW, w + extra * 2)
        winX = (hole.centerX() - winW / 2).coerceIn(0, max(0, screenW - winW))
        params.x = winX
        params.y = windowTop()
        params.width = winW
        params.height = max(1, h)
        var f = params.flags
        f = if (touchable && !hidden) f and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else f or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        f = if (watchOutside) f or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        else f and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH.inv()
        params.flags = f
        setCard()
        if (isAttachedToWindow) {
            try { wm.updateViewLayout(this, params) } catch (_: Exception) {}
        }
    }

    private fun setCard() {
        val lp = card.layoutParams as FrameLayout.LayoutParams
        val wi = max(1, curW.roundToInt())
        lp.width = wi
        lp.height = max(1, curH.roundToInt())
        lp.leftMargin = hole.centerX() + curOff.roundToInt() - winX - wi / 2
        lp.topMargin = max(0, curTop.roundToInt())
        card.layoutParams = lp
        bg.cornerRadius = max(0f, min(curR, curH / 2f))
        card.invalidateOutline()
    }

    // ======================= 색 =======================

    /** 지금 모양에 어울리는 색 (없으면 null) */
    private fun accentFor(s: Shape): Int? = when (s) {
        Shape.IDLE -> null
        Shape.EVENT -> (pop as? EventInfo)?.color
        Shape.ALERT -> alertAccent
        Shape.COMPACT, Shape.EXPANDED -> when (val p = primary()) {
            is MediaState -> p.accent
            is ActivityState -> p.accent
            else -> null
        }
    }

    /** 섬 테두리에 은은한 색 (아이폰 keyline) */
    private fun keyline(color: Int?) {
        if (glow && color != null && color != Color.WHITE) bg.setStroke(max(1, dpi(1)), withAlpha(color, 0x70))
        else bg.setStroke(0, Color.TRANSPARENT)
    }

    private fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    /** 아이콘(프로필 사진 등)의 대표색을 밝게 */
    private fun accentOf(d: android.graphics.drawable.Drawable?): Int {
        if (d == null) return Color.WHITE
        return try {
            val bmp = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            val old = d.copyBounds()
            d.setBounds(0, 0, 8, 8)
            d.draw(c)
            d.bounds = old
            var r = 0; var g = 0; var b = 0; var n = 0
            val hsv = FloatArray(3)
            for (x in 0 until 8) for (y in 0 until 8) {
                val px = bmp.getPixel(x, y)
                if (Color.alpha(px) < 128) continue
                Color.colorToHSV(px, hsv)
                if (hsv[1] < 0.2f) continue
                r += Color.red(px); g += Color.green(px); b += Color.blue(px); n++
            }
            if (n == 0) return Color.WHITE
            Color.colorToHSV(Color.rgb(r / n, g / n, b / n), hsv)
            hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
            hsv[2] = hsv[2].coerceAtLeast(0.85f)
            Color.HSVToColor(hsv)
        } catch (_: Exception) { Color.WHITE }
    }

    // ======================= 전체화면·가로 =======================

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        landscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        readCutout()
        applyHidden()
    }

    private fun applyHidden() {
        if (hidden != lastHidden) {
            lastHidden = hidden
            onHiddenChanged?.invoke(hidden)
        }
        animate().cancel()
        animate().alpha(if (hidden) 0f else 1f).setDuration(if (hidden) 150L else 260L).start()
        if (hidden) {
            queue.clear()
            removeCallbacks(popTimeout)
            pop = null
            openKey = null
            refresh()
        }
        if (!animating) settle(shape)
        updateBubble()
    }

    // ======================= 화면 구성 =======================

    private fun readCutout() {
        val metrics = wm.currentWindowMetrics
        screenW = metrics.bounds.width()
        statusH = try { metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top } catch (_: Exception) { 0 }
        val cut = metrics.windowInsets.displayCutout?.boundingRectTop
        hole = if (cut != null && !cut.isEmpty) Rect(cut)
        else Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))

        val ih = idleH()
        compactView.layoutParams = (compactView.layoutParams as FrameLayout.LayoutParams).apply { width = compactW(); height = ih }
        eventView.layoutParams = (eventView.layoutParams as FrameLayout.LayoutParams).apply { width = eventW(); height = ih }
        val lead = max(dpi(14), ih - dpi(8))
        cLead.layoutParams = LinearLayout.LayoutParams(lead, lead)
        cWave.layoutParams = LinearLayout.LayoutParams(dpi(22), max(dpi(10), ih - dpi(14)))
        compactView.setPadding(dpi(4) + ringPad, 0, dpi(10) + ringPad, 0)
        eventView.setPadding(dpi(12) + ringPad, 0, dpi(12) + ringPad, 0)
        val side = (eventW() - camW()) / 2 - dpi(16)
        eLabel.maxWidth = side
        eValue.maxWidth = side

        for (v in listOf(alertView, mediaView, actView)) {
            v.layoutParams = (v.layoutParams as FrameLayout.LayoutParams).apply { width = expW() }
        }
        alertView.setPadding(dpi(16), contentTop(), dpi(16), dpi(16))
        mediaView.setPadding(dpi(18), contentTop(), dpi(18), dpi(12))
        actView.setPadding(dpi(18), contentTop(), dpi(18), dpi(16))
        bubble.place()
    }

    private fun rounded(v: View, r: Float) {
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
        v.clipToOutline = true
        v.invalidateOutline()
    }

    private fun oval(v: View) {
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        v.clipToOutline = true
        v.invalidateOutline()
    }

    private fun topCenter(w: Int, h: Int) = FrameLayout.LayoutParams(w, h).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    }

    private fun styleTitle(t: TextView) {
        t.setTextColor(Color.WHITE)
        t.textSize = 15f
        t.typeface = PixelStyle.text(500)
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
    }

    private fun buildCompact() {
        compactView.orientation = LinearLayout.HORIZONTAL
        compactView.gravity = Gravity.CENTER_VERTICAL
        compactView.alpha = 0f
        cLead.scaleType = ImageView.ScaleType.CENTER_CROP
        compactView.addView(cLead, LinearLayout.LayoutParams(dpi(24), dpi(24)))
        // 노래 제목: 카메라 왼쪽. 길면 흐르듯 지나감
        cTitle.setTextColor(Color.WHITE)
        cTitle.textSize = 13f
        cTitle.typeface = PixelStyle.text(500)
        cTitle.setSingleLine(true)
        cTitle.ellipsize = TextUtils.TruncateAt.MARQUEE
        cTitle.marqueeRepeatLimit = 3                 // 세 번 흐르고 멈춤 (배터리 절약)
        cTitle.isSelected = true
        compactView.addView(cTitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(8) })
        compactView.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        // 가수: 카메라 오른쪽
        cArtist.textSize = 12f
        cArtist.typeface = PixelStyle.text(400)
        cArtist.setSingleLine(true)
        cArtist.ellipsize = TextUtils.TruncateAt.END
        compactView.addView(cArtist, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dpi(8) })
        compactView.addView(cWave, LinearLayout.LayoutParams(dpi(22), dpi(16)))
        cText.setTextColor(Color.WHITE)
        cText.textSize = 13f
        cText.typeface = PixelStyle.text(500)
        cText.maxLines = 1
        cText.ellipsize = TextUtils.TruncateAt.END
        compactView.addView(cText)
        card.addView(compactView, topCenter(dpi(200), dpi(30)))
    }

    private fun buildEvent() {
        eventView.orientation = LinearLayout.HORIZONTAL
        eventView.gravity = Gravity.CENTER_VERTICAL
        eventView.alpha = 0f
        for (t in listOf(eLabel, eValue)) {
            t.textSize = 13f
            t.typeface = PixelStyle.text(500)
            t.maxLines = 1
            t.ellipsize = TextUtils.TruncateAt.END
        }
        eLabel.setTextColor(Color.WHITE)
        eventView.addView(eLock, LinearLayout.LayoutParams(dpi(20), dpi(20)))
        eventView.addView(eIcon, LinearLayout.LayoutParams(dpi(18), dpi(18)).apply { marginEnd = dpi(6) })
        eventView.addView(eLabel)
        eventView.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        eventView.addView(eValue)
        card.addView(eventView, topCenter(dpi(260), dpi(30)))
    }

    private fun buildAlert() {
        alertView.orientation = LinearLayout.VERTICAL
        alertView.alpha = 0f
        val alertRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        alertView.addView(alertRow)
        aIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        oval(aIcon)
        alertRow.addView(aIcon, LinearLayout.LayoutParams(dpi(40), dpi(40)))

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(12), 0, 0, 0) }
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        styleTitle(aTitle)
        top.addView(aTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        aApp.setTextColor(PixelStyle.faint(context))
        aApp.typeface = PixelStyle.text(400)
        aApp.textSize = 12f
        aApp.maxLines = 1
        aApp.setPadding(dpi(8), 0, 0, 0)
        top.addView(aApp)
        col.addView(top)
        aBody.setTextColor(PixelStyle.subtle(context))
        aBody.typeface = PixelStyle.text(400)
        aBody.textSize = 14f
        aBody.maxLines = 2
        aBody.ellipsize = TextUtils.TruncateAt.END
        aBody.setLineSpacing(0f, 1.1f)
        aBody.setPadding(0, dpi(2), 0, 0)
        col.addView(aBody)
        alertRow.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // 알림 버튼 줄 (예: 읽음, 받기·거절, 열기)
        aActions.orientation = LinearLayout.HORIZONTAL
        aActions.visibility = View.GONE
        alertView.addView(aActions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(12) })
        card.addView(alertView, topCenter(dpi(300), ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun buildMedia() {
        mediaView.orientation = LinearLayout.VERTICAL
        mediaView.alpha = 0f

        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        mArt.scaleType = ImageView.ScaleType.CENTER_CROP
        rounded(mArt, dp(12f))
        row.addView(mArt, LinearLayout.LayoutParams(dpi(56), dpi(56)))
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(12), 0, dpi(8), 0) }
        styleTitle(mTitle)
        mArtist.setTextColor(PixelStyle.subtle(context))
        mArtist.typeface = PixelStyle.text(400)
        mArtist.textSize = 13f
        mArtist.maxLines = 1
        mArtist.ellipsize = TextUtils.TruncateAt.END
        col.addView(mTitle)
        col.addView(mArtist)
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(mWave, LinearLayout.LayoutParams(dpi(26), dpi(22)))
        mediaView.addView(row)

        val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        for (t in listOf(mElapsed, mRemain)) {
            t.setTextColor(PixelStyle.faint(context))
            t.textSize = 11f
            t.typeface = PixelStyle.text(400)
            t.fontFeatureSettings = "tnum"
        }
        mBar.max = 1000
        mBar.progressTintList = ColorStateList.valueOf(PixelStyle.accent(context))
        mBar.progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#3AFFFFFF"))
        bar.addView(mElapsed)
        bar.addView(mBar, LinearLayout.LayoutParams(0, dpi(4), 1f).apply { marginStart = dpi(8); marginEnd = dpi(8) })
        bar.addView(mRemain)
        mediaView.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(14) })

        val controls = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun btn(b: ImageButton, icon: Int, size: Int, action: (MediaController.TransportControls) -> Unit) {
            b.setImageResource(icon)
            b.background = null
            b.setColorFilter(Color.WHITE)
            b.scaleType = ImageView.ScaleType.FIT_CENTER
            b.setPadding(dpi(6), dpi(6), dpi(6), dpi(6))
            b.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN ->
                        v.animate().scaleX(0.8f).scaleY(0.8f).setDuration(90).setInterpolator(null).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(OvershootInterpolator(3f)).start()
                }
                false
            }
            b.setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                media?.controller?.transportControls?.let(action)
            }
            controls.addView(b, LinearLayout.LayoutParams(dpi(size), dpi(size)).apply { marginStart = dpi(14); marginEnd = dpi(14) })
        }
        btn(ImageButton(context), R.drawable.ic_skip_prev, 44) { it.skipToPrevious() }
        btn(mPlay, R.drawable.ic_pause, 56) { tc -> if (media?.playing == true) tc.pause() else tc.play() }
        btn(ImageButton(context), R.drawable.ic_skip_next, 44) { it.skipToNext() }
        // 픽셀 미디어 플레이어처럼 둥근 사각형 재생 버튼
        mPlay.background = GradientDrawable().apply { setColor(PixelStyle.accent(context)); cornerRadius = dp(20f) }
        mPlay.setColorFilter(PixelStyle.onAccent(context))
        mPlay.setPadding(dpi(14), dpi(14), dpi(14), dpi(14))
        mediaView.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(4) })

        card.addView(mediaView, topCenter(dpi(300), ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun buildActivity() {
        actView.orientation = LinearLayout.VERTICAL
        actView.alpha = 0f
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        xIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        oval(xIcon)
        row.addView(xIcon, LinearLayout.LayoutParams(dpi(44), dpi(44)))
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(12), 0, dpi(8), 0) }
        styleTitle(xTitle)
        xText.setTextColor(PixelStyle.subtle(context))
        xText.typeface = PixelStyle.text(400)
        xText.textSize = 13f
        xText.maxLines = 2
        xText.ellipsize = TextUtils.TruncateAt.END
        col.addView(xTitle)
        col.addView(xText)
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        xBig.textSize = 28f
        xBig.typeface = PixelStyle.display(400)
        xBig.fontFeatureSettings = "tnum"
        xBig.maxLines = 1
        row.addView(xBig)
        actView.addView(row)
        xBar.max = 100
        xBar.progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#3AFFFFFF"))
        actView.addView(xBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(5)).apply { topMargin = dpi(14) })
        // 버튼 줄: 앱 버튼(일시중지·1분 추가 등) + 열기
        xActions.orientation = LinearLayout.HORIZONTAL
        actView.addView(xActions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(14) })
        card.addView(actView, topCenter(dpi(300), ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    // ======================= 내용 채우기 =======================

    /** 작은 섬 오른쪽 글자. 카메라 오른쪽 자리에 다 들어가도록 길면 글자를 줄임 (10:00, -0:12 등이 잘리지 않게) */
    private fun setCompactText(t: String) {
        val room = max(0, compactSides().second - camW() / 2 - dpi(4) - (dpi(10) + ringPad))
        var sp = 13f
        cText.textSize = sp
        while (sp > 9f && cText.paint.measureText(t) > room) { sp -= 0.5f; cText.textSize = sp }
        cText.maxWidth = room + dpi(2)
        if (cText.text.toString() != t) cText.text = t
    }

    private fun bindCompact(p: Any) {
        when (p) {
            is MediaState -> {
                card.contentDescription = context.getString(R.string.playing_desc, p.title + if (p.artist.isNotEmpty()) ", ${p.artist}" else "")
                if (p.art != null) cLead.setImageBitmap(p.art) else cLead.setImageDrawable(p.appIcon)
                rounded(cLead, dp(6f))
                cWave.visibility = View.VISIBLE
                cText.visibility = View.GONE
                // 제목·가수가 들어갈 자리 계산 (카메라 양쪽)
                val (l, r) = compactSides()
                compactView.layoutParams = (compactView.layoutParams as FrameLayout.LayoutParams).apply { width = l + r }
                val half = camW() / 2
                val lead = max(dpi(14), idleH() - dpi(8))
                val titleMax = l - half - dpi(10) - dpi(8) - lead - (dpi(4) + ringPad)
                val artistMax = r - half - dpi(10) - dpi(8) - dpi(22) - (dpi(10) + ringPad)
                if (cTitle.text.toString() != p.title) cTitle.text = p.title
                cTitle.maxWidth = max(0, titleMax)
                cTitle.visibility = if (musicText && titleMax >= dpi(24)) View.VISIBLE else View.GONE
                cTitle.isSelected = true
                cArtist.text = p.artist
                cArtist.setTextColor(withAlpha(p.accent, 0xDD))
                cArtist.maxWidth = max(0, artistMax)
                cArtist.visibility = if (musicText && p.artist.isNotEmpty() && artistMax >= dpi(40)) View.VISIBLE else View.GONE
                cWave.color = p.accent
                cWave.playing = p.playing && shape == Shape.COMPACT
            }
            is ActivityState -> {
                card.contentDescription = "${p.title} ${p.trailingText()}"
                compactView.layoutParams = (compactView.layoutParams as FrameLayout.LayoutParams).apply { width = compactW() }
                cTitle.visibility = View.GONE
                cArtist.visibility = View.GONE
                cLead.setImageDrawable(p.icon)
                oval(cLead)
                cWave.visibility = View.GONE
                cWave.playing = false
                cText.visibility = View.VISIBLE
                setCompactText(p.trailingText())
                cText.setTextColor(p.accent)
            }
        }
    }

    private fun bindExpanded(p: Any) {
        when (p) {
            is MediaState -> bindMedia(p)
            is ActivityState -> {
                xIcon.setImageDrawable(p.icon)
                xTitle.text = p.title
                xText.text = p.text
                xText.visibility = if (p.text.isEmpty()) View.GONE else View.VISIBLE
                val big = when {
                    p.chronoBase != null -> p.chrono()
                    !p.shortText.isNullOrBlank() -> p.shortText
                    p.progress >= 0 -> "${p.progress}%"
                    else -> ""
                }
                xBig.text = big
                xBig.setTextColor(p.accent)
                xBig.visibility = if (big.isEmpty()) View.GONE else View.VISIBLE
                xBar.visibility = if (p.progress >= 0 || p.indeterminate) View.VISIBLE else View.GONE
                xBar.isIndeterminate = p.indeterminate && p.progress < 0
                if (p.progress >= 0) xBar.progress = p.progress
                xBar.progressTintList = ColorStateList.valueOf(p.accent)
                xBar.indeterminateTintList = ColorStateList.valueOf(p.accent)
                val sig = p.key to (p.actions.map { it.first } + (p.open != null))
                if (sig != xActionsKey) {
                    xActionsKey = sig
                    val buttons = p.actions.take(2).map { (label, pi) ->
                        Triple(label, kindOf(label)) { pendingIntentSender?.invoke(pi); Unit }
                    } + listOfNotNull(p.open?.let { pi ->
                        Triple(context.getString(R.string.open), BtnKind.PRIMARY) { pendingIntentSender?.invoke(pi); Unit }
                    })
                    // 앱 버튼은 눌러도 카드를 그대로 두고(타이머 1분 추가 등), 열기는 카드를 접음
                    fillButtons(xActions, buttons) { }
                    val openPi = p.open
                    if (openPi != null) xActions.getChildAt(xActions.childCount - 1)?.setOnClickListener {
                        performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        pendingIntentSender?.invoke(openPi)
                        openKey = null
                        refresh()
                    }
                }
            }
        }
    }

    /** 화면 꺼짐/켜짐: 꺼져 있는 동안 파형·제목 흐르기·타이머 갱신을 멈춤 */
    fun setScreenOn(on: Boolean) {
        if (!on) {
            removeCallbacks(ticker)
            cWave.playing = false
            mWave.playing = false
            cTitle.isSelected = false
        } else {
            if (!animating) settle(shape)
            cTitle.isSelected = true
            removeCallbacks(ticker)
            if (shape == Shape.COMPACT || shape == Shape.EXPANDED) { tick(); postDelayed(ticker, 500) }
        }
    }

    private enum class BtnKind { TONAL, PRIMARY, GOOD, BAD }

    /** 받기는 초록, 거절·끊기는 빨강 */
    private fun kindOf(label: String) = when (label) {
        context.getString(R.string.answer) -> BtnKind.GOOD
        context.getString(R.string.decline), context.getString(R.string.hang_up) -> BtnKind.BAD
        else -> BtnKind.TONAL
    }

    /**
     * 카드 아래 버튼 줄. 눌러야 할 곳이 바로 보이도록 둥근 버튼으로.
     * after: 버튼을 누른 뒤 할 일 (카드 닫기·접기)
     */
    private fun fillButtons(row: LinearLayout, buttons: List<Triple<String, BtnKind, () -> Unit>>, after: () -> Unit) {
        row.removeAllViews()
        val acc = PixelStyle.accent(context)
        buttons.forEachIndexed { i, (label, kind, action) ->
            val (bgc, fg) = when (kind) {
                BtnKind.PRIMARY -> acc to PixelStyle.onAccent(context)
                BtnKind.GOOD -> PixelStyle.GREEN to Color.BLACK
                BtnKind.BAD -> PixelStyle.ERROR to Color.BLACK
                BtnKind.TONAL -> withAlpha(Color.WHITE, 0x24) to Color.WHITE
            }
            row.addView(TextView(context).apply {
                text = label
                textSize = 14f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                typeface = PixelStyle.text(500)
                setTextColor(fg)
                background = GradientDrawable().apply { setColor(bgc); cornerRadius = dp(22f) }
                setPadding(dpi(10), dpi(12), dpi(10), dpi(12))
                setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start()
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
                    }
                    false
                }
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    action()
                    after()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i > 0) marginStart = dpi(8)
            })
        }
        row.visibility = if (row.childCount > 0) View.VISIBLE else View.GONE
    }

    private fun bindAlert(info: IslandInfo) {
        card.contentDescription = listOfNotNull(info.trailing, info.title, info.text.takeIf { it.isNotEmpty() }).joinToString(", ")
        aIcon.setImageDrawable(info.icon)
        alertAccent = accentOf(info.icon)
        aTitle.text = info.title
        aApp.text = if (info.trailing.isNullOrEmpty()) context.getString(R.string.now) else "${info.trailing} · ${context.getString(R.string.now)}"
        aApp.visibility = View.VISIBLE
        // 카드 아래 버튼은 항상 보임: 앱 버튼(읽음, 받기·거절 등) + 열기
        val open = info.onTap
        val buttons = info.actions.take(if (open != null) 2 else 3).map { (label, pi) ->
            Triple(label, kindOf(label)) { pendingIntentSender?.invoke(pi); Unit }
        } + listOfNotNull(open?.let { Triple(context.getString(R.string.open), BtnKind.PRIMARY, it) })
        fillButtons(aActions, buttons) { dismissPop() }
        aBody.text = info.text
        aBody.visibility = if (info.text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun bindEvent(e: EventInfo) {
        eLabel.text = e.label
        eValue.text = e.value
        eValue.setTextColor(e.color)
        eLabel.visibility = if (e.label.isEmpty()) View.GONE else View.VISIBLE
        eLock.visibility = if (e.kind == EventInfo.UNLOCK) View.VISIBLE else View.GONE
        if (e.icon != 0) {
            eIcon.setImageResource(e.icon)
            eIcon.setColorFilter(e.color)
            eIcon.visibility = View.VISIBLE
        } else eIcon.visibility = View.GONE
        if (e.kind == EventInfo.UNLOCK) eLock.playOpen()
        eventView.layoutParams = (eventView.layoutParams as FrameLayout.LayoutParams).apply { width = eventWidth() }
    }

    /** 잠금 해제는 자물쇠만 보이도록 좁게 */
    private fun eventWidth(): Int =
        if ((pop as? EventInfo)?.kind == EventInfo.UNLOCK) min(screenW - dpi(24), max(camW() + dpi(34) * 2, idleW() + dpi(24))) else eventW()

    private fun bindMedia(m: MediaState) {
        if (m.art != null) mArt.setImageBitmap(m.art) else mArt.setImageDrawable(m.appIcon)
        mTitle.text = m.title
        mArtist.text = m.artist
        mArtist.visibility = if (m.artist.isEmpty()) View.GONE else View.VISIBLE
        mWave.color = m.accent
        mWave.playing = m.playing && shape == Shape.EXPANDED
        mPlay.setImageResource(if (m.playing) R.drawable.ic_pause else R.drawable.ic_play)
        updatePosition()
    }

    /** 0.5초마다: 재생 위치, 타이머 글자 갱신 */
    private fun tick() {
        when (val p = primary()) {
            is MediaState -> if (shape == Shape.EXPANDED) updatePosition()
            is ActivityState -> if (p.chronoBase != null) {
                setCompactText(p.trailingText())
                if (shape == Shape.EXPANDED) xBig.text = p.chrono()
            }
        }
    }

    private fun updatePosition() {
        val m = media ?: return
        val pos = m.currentPosition()
        val showBar = m.durationMs > 0
        mBar.visibility = if (showBar) View.VISIBLE else View.INVISIBLE
        mElapsed.text = fmt(pos)
        mRemain.text = if (showBar) "-" + fmt(m.durationMs - pos) else ""
        if (showBar) mBar.progress = (pos * 1000 / m.durationMs).toInt()
    }

    private fun fmt(ms: Long): String {
        val s = max(0, ms / 1000)
        return "%d:%02d".format(s / 60, s % 60)
    }

    private fun open(x: Any?) {
        val pi = when (x) {
            is MediaState -> x.open
            is ActivityState -> x.open
            else -> null
        }
        if (pi != null) pendingIntentSender?.invoke(pi)
    }

    // ======================= 떨어진 작은 원 =======================

    private fun updateBubble() {
        val sec = secondary()
        if (sec != null && shape == Shape.COMPACT && !hidden) bubble.showItem(sec) else bubble.hideItem()
    }

    @SuppressLint("ViewConstructor")
    private inner class Bubble : FrameLayout(context) {
        private val bp = overlayParams("PixelIslandBubble")
        private val img = ImageView(context)
        private val ring = RingView(context)
        private var item: Any? = null
        private var added = false
        private var shown = false
        private var popAnim: ValueAnimator? = null

        init {
            background = GradientDrawable().apply {
                setShape(GradientDrawable.OVAL)
                setColor(Color.BLACK)
            }
            img.scaleType = ImageView.ScaleType.CENTER_CROP
            oval(img)
            addView(img, FrameLayout.LayoutParams(dpi(20), dpi(20)).apply { gravity = Gravity.CENTER })
            addView(ring, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            alpha = 0f
            // 탭 = 섬과 자리 바꾸기, 길게 = 그 앱 열기
            setOnClickListener { swap() }
            setOnLongClickListener {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                open(item)
                true
            }
        }

        fun place() {
            val size = idleH()
            val pad = max(dpi(3), size / 7)
            img.layoutParams = FrameLayout.LayoutParams(size - pad * 2, size - pad * 2).apply { gravity = Gravity.CENTER }
            bp.width = size
            bp.height = size
            bp.x = hole.centerX() + compactSides().second + dpi(6)
            bp.y = windowTop()
            setTouchable(shown)
        }

        /** 숨어 있을 때는 터치를 아래 앱으로 통과시킴 */
        private fun setTouchable(on: Boolean) {
            bp.flags = if (on) bp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            else bp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            if (added) try { wm.updateViewLayout(this, bp) } catch (_: Exception) {}
        }

        fun showItem(x: Any) {
            item = x
            when (x) {
                is MediaState -> {
                    if (x.art != null) img.setImageBitmap(x.art) else img.setImageDrawable(x.appIcon)
                    ring.progress = -1
                }
                is ActivityState -> {
                    img.setImageDrawable(x.icon)
                    ring.color = x.accent
                    ring.progress = x.progress
                }
            }
            place()                                                    // 섬 너비가 바뀌면 원 위치도 따라감
            if (bp.x + bp.width > screenW - dpi(2)) { hideItem(); return } // 화면 밖이면 생략
            if (!added) {
                try { wm.addView(this, bp); added = true } catch (_: Exception) { return }
            }
            if (!shown) {
                shown = true
                setTouchable(true)
                pivotX = 0f
                pivotY = bp.height / 2f
                animatePop(0.2f, 1f, 0f, 1f, 560L) { t -> springPop(t * 0.56f) }
            }
        }

        fun hideItem() {
            if (!shown) return
            shown = false
            setTouchable(false)
            animatePop(scaleX, 0.2f, alpha, 0f, 200L) { t -> t * t }
        }

        fun remove() {
            popAnim?.cancel()
            if (added) try { wm.removeView(this) } catch (_: Exception) {}
            added = false
            shown = false
        }

        private fun animatePop(s0: Float, s1: Float, a0: Float, a1: Float, ms: Long, curve: (Float) -> Float) {
            popAnim?.cancel()
            popAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = ms
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val f = it.animatedValue as Float
                    val s = s0 + (s1 - s0) * curve(f)
                    this@Bubble.scaleX = s
                    this@Bubble.scaleY = s
                    this@Bubble.alpha = a0 + (a1 - a0) * f
                }
                start()
            }
        }
    }

    // ======================= 누르는 느낌 =======================

    private fun pressDown() {
        pressed = true
        removeCallbacks(holdGrow)
        animatePress(0.94f, 110L) { f -> 1f - (1f - f) * (1f - f) * (1f - f) }
        if (shape == Shape.COMPACT || shape == Shape.ALERT) postDelayed(holdGrow, 220)
    }

    private fun releasePress() {
        pressed = false
        removeCallbacks(holdGrow)
        animatePress(1f, 560L) { f -> springPop(f * 0.56f) }
    }

    private fun animatePress(target: Float, ms: Long, curve: (Float) -> Float) {
        pressAnim?.cancel()
        val from = card.scaleX
        pressAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = LinearInterpolator()
            addUpdateListener {
                val k = curve(it.animatedValue as Float)
                val sc = from + (target - from) * k
                card.pivotX = card.width / 2f
                card.pivotY = 0f
                card.scaleX = sc
                card.scaleY = sc
            }
            start()
        }
    }

    private fun easeInOut(f: Float) = if (f < 0.5f) 2 * f * f else 1 - (-2 * f + 2) * (-2 * f + 2) / 2

    // ======================= 움직임 곡선 =======================

    /** 감쇠 스프링. zeta = 감쇠비(작을수록 많이 튐), response = 반응 시간(초) */
    private fun spring(t: Float, zeta: Double, response: Double): Float {
        val omega = 2 * Math.PI / response
        val wd = omega * sqrt(1 - zeta * zeta)
        val e = exp(-zeta * omega * t)
        return (1 - e * (cos(wd * t) + zeta * omega / wd * sin(wd * t))).toFloat()
    }

    /** 튕김 없이 수렴 */
    private fun damped(t: Float, response: Double): Float {
        val omega = 2 * Math.PI / response
        return (1 - exp(-omega * t) * (1 + omega * t)).toFloat()
    }

    private fun springPop(t: Float) = spring(t, 0.58, 0.36)

    // ======================= 터치 =======================

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            if (shape == Shape.EXPANDED) { openKey = null; refresh() }
            if (shape == Shape.ALERT && alertLong) dismissPop()
            return true
        }
        if (shape == Shape.COMPACT || shape == Shape.ALERT || shape == Shape.EVENT) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> pressDown()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (pressed) releasePress()
            }
        }
        // 알림 카드를 만지는 동안은 저절로 닫히지 않게, 손을 떼면 조금 더 보여줌
        if (shape == Shape.ALERT) {
            val info = pop as? IslandInfo
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> removeCallbacks(popTimeout)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    if (info != null && !info.sticky && !alertLong) { removeCallbacks(popTimeout); postDelayed(popTimeout, 2500) }
            }
        }
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) hideHint()
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean =
        if (shape != Shape.IDLE) gestures.onTouchEvent(event) else false
}
