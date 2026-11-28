package com.my.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.session.MediaController
import android.os.SystemClock
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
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

/** 섬에 표시할 알림 */
data class IslandInfo(
    val key: String,
    val icon: Drawable?,
    val title: String,
    val text: String = "",
    val trailing: String? = null,   // 앱 이름 등 오른쪽 위 작은 글자
    val progress: Int = -1,
    val onTap: (() -> Unit)? = null,
)

/** 재생 중인 음악 정보 */
data class MediaState(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val appIcon: Drawable?,
    val accent: Int,                 // 앨범아트에서 뽑은 색 (파형 색)
    val playing: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val positionAt: Long,            // positionMs를 잰 시각 (elapsedRealtime)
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

/**
 * 카메라 구멍을 감싸는 다이나믹 아일랜드 (다른 앱 위에 표시 권한 필요)
 *
 *  IDLE    카메라를 감싸는 작은 링
 *  COMPACT 음악 재생 중: 왼쪽 앨범아트, 오른쪽 파형 (탭 = 앱 열기, 길게 = 펼치기)
 *  MEDIA   펼친 음악: 곡 정보, 재생 위치, 이전/재생/다음 (바깥 터치·위로 밀기 = 접기)
 *  ALERT   알림 카드 (탭 = 열기, 위로 밀기 = 닫기). 끝나면 이전 상태로 돌아감
 */
@SuppressLint("ViewConstructor")
class OverlayIsland(ctx: Context, private val wm: WindowManager) : FrameLayout(ctx) {

    enum class Shape { IDLE, COMPACT, MEDIA, ALERT }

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

    /** 알림이 없을 때도 링을 보여줄지 */
    var idlePill = true
        set(v) {
            field = v
            if (!animating) settle(shape)
        }

    // ---------- 크기 ----------
    private val slack = dpi(10)
    private var screenW = ctx.resources.displayMetrics.widthPixels
    private var hole = Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))
    private fun idleW() = hole.width() + ringPad * 2
    private fun idleH() = hole.height() + ringPad * 2
    private fun compactW() = min(screenW - dpi(24), idleW() + dpi(44) * 2)
    private fun expW() = min(screenW - dpi(20), dpi(440))
    private fun windowTop() = max(0, hole.top - ringPad)

    private val params = WindowManager.LayoutParams(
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
        title = "PixelIsland"
    }

    private val bg = GradientDrawable().apply { setColor(Color.BLACK) }
    private val card = FrameLayout(ctx)

    // 작은 섬 (음악)
    private val compactView = LinearLayout(ctx)
    private val cArt = ImageView(ctx)
    private val cWave = WaveView(ctx)

    // 알림 카드
    private val alertView = LinearLayout(ctx)
    private val aIcon = ImageView(ctx)
    private val aTitle = TextView(ctx)
    private val aApp = TextView(ctx)
    private val aBody = TextView(ctx)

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

    // ---------- 상태 ----------
    private var shape = Shape.IDLE
    private var media: MediaState? = null
    private var mediaOpen = false                 // 사용자가 길게 눌러 펼쳤는지
    private var alertInfo: IslandInfo? = null
    private val queue = ArrayDeque<Pair<IslandInfo, Long>>()
    private val alertTimeout = Runnable { alertInfo = null; refresh() }

    private var animating = false
    private var anim: ValueAnimator? = null
    private var curW = 0f
    private var curH = 0f
    private var curR = 0f
    private var winX = 0
    private var winW = 0

    // ---------- 누르는 느낌 ----------
    private var pressed = false
    private var pressAnim: ValueAnimator? = null
    private val pressMargin = dpi(8)               // 커질 때 잘리지 않도록 창에 두는 여유
    /** 길게 누르고 있으면 섬이 조금씩 커지며 '곧 펼쳐짐'을 알려줌 */
    private val holdGrow = Runnable {
        if (pressed && shape == Shape.COMPACT) animatePress(1.06f, 300L) { f -> easeInOut(f) }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (shape == Shape.MEDIA) {
                updatePosition()
                postDelayed(this, 500)
            }
        }
    }

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (shape != Shape.IDLE) performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            when (shape) {
                Shape.ALERT -> { alertInfo?.onTap?.invoke(); dismissAlert() }
                Shape.COMPACT -> openPendingIntent(media?.open)
                Shape.MEDIA -> { openPendingIntent(media?.open); mediaOpen = false; refresh() }
                Shape.IDLE -> {}
            }
            return true
        }
        override fun onLongPress(e: MotionEvent) {
            if (shape == Shape.COMPACT) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                pressed = false
                removeCallbacks(holdGrow)
                releasePress()
                mediaOpen = true
                refresh()
            }
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (velocityY > -600) return false
            when (shape) {
                Shape.ALERT -> dismissAlert()
                Shape.MEDIA -> { mediaOpen = false; refresh() }
                else -> return false
            }
            return true
        }
    })

    /** 알림 카드를 탭했을 때 실행할 동작을 바깥에서 넘겨받음 (서비스가 PendingIntent 실행) */
    var pendingIntentSender: ((PendingIntent) -> Unit)? = null

    init {
        clipChildren = false
        card.background = bg
        card.outlineProvider = ViewOutlineProvider.BACKGROUND
        card.clipToOutline = true
        buildCompact()
        buildAlert()
        buildMedia()
        addView(card, FrameLayout.LayoutParams(1, 1))
    }

    // ======================= 외부 API =======================

    fun attach() {
        readCutout()
        curW = idleW().toFloat(); curH = idleH().toFloat(); curR = curH / 2f
        settle(Shape.IDLE)
        wm.addView(this, params)
    }

    fun detach() {
        anim?.cancel()
        removeCallbacks(alertTimeout)
        removeCallbacks(ticker)
        try { wm.removeView(this) } catch (_: Exception) {}
    }

    /** 알림 표시. 여러 개면 차례대로 */
    fun alert(info: IslandInfo, durationMs: Long = 4000) {
        queue.addLast(info to durationMs)
        if (alertInfo == null) nextAlert()
    }

    /** 음악 상태 갱신 (null = 재생 끝) */
    fun setMedia(m: MediaState?) {
        media = m
        if (m == null) mediaOpen = false else bindMedia(m)
        refresh()
    }

    // ======================= 상태 전환 =======================

    private fun desired(): Shape = when {
        alertInfo != null -> Shape.ALERT
        media != null && mediaOpen -> Shape.MEDIA
        media != null -> Shape.COMPACT
        else -> Shape.IDLE
    }

    private fun refresh() {
        val target = desired()
        if (target != shape) transition(target)
    }

    private fun nextAlert() {
        val n = queue.removeFirstOrNull() ?: return
        alertInfo = n.first
        bindAlert(n.first)
        removeCallbacks(alertTimeout)
        postDelayed(alertTimeout, n.second)
        if (shape == Shape.ALERT) {
            // 이미 알림 카드면 내용만 바꾸고 크기를 다시 맞춤
            transition(Shape.ALERT, force = true)
        } else {
            refresh()
        }
    }

    private fun dismissAlert() {
        removeCallbacks(alertTimeout)
        alertInfo = null
        refresh()
    }

    private fun contentFor(s: Shape): View? = when (s) {
        Shape.IDLE -> null
        Shape.COMPACT -> compactView
        Shape.MEDIA -> mediaView
        Shape.ALERT -> alertView
    }

    private data class Size(val w: Float, val h: Float, val r: Float)

    private fun sizeFor(s: Shape): Size = when (s) {
        Shape.IDLE -> Size(idleW().toFloat(), idleH().toFloat(), idleH() / 2f)
        Shape.COMPACT -> Size(compactW().toFloat(), idleH().toFloat(), idleH() / 2f)
        Shape.MEDIA -> Size(expW().toFloat(), max(measure(mediaView), idleH() * 2).toFloat(), dp(40f))
        Shape.ALERT -> Size(expW().toFloat(), max(measure(alertView), idleH() * 2).toFloat(), dp(32f))
    }

    private fun measure(v: View): Int {
        v.measure(
            View.MeasureSpec.makeMeasureSpec(expW(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return v.measuredHeight
    }

    private fun transition(to: Shape, force: Boolean = false) {
        if (to == shape && !force) return
        val target = sizeFor(to)
        val growing = target.w * target.h > curW * curH
        val incoming = contentFor(to)
        val views = listOf<View>(compactView, mediaView, alertView)
        val startAlpha = views.associateWith { it.alpha }
        val startCardAlpha = card.alpha
        val fw = curW
        val fh = curH
        val fr = curR
        shape = to

        // 창을 시작·끝 중 큰 크기(+여유)로 먼저 맞춤 → 애니메이션은 창 안에서만
        setWindow(max(fw, target.w).roundToInt() + slack * 2, max(fh, target.h).roundToInt() + slack, touchable = true)
        incoming?.pivotX = (incoming?.layoutParams?.width ?: 0) / 2f
        incoming?.pivotY = 0f

        val ms = if (growing) 650L else 420L
        anim?.cancel()
        animating = true
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = LinearInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                val t = f * ms / 1000f
                val k = if (growing) springOut(t) else criticallyDamped(t)
                curW = fw + (target.w - fw) * k
                curH = fh + (target.h - fh) * k
                curR = fr + (target.r - fr) * k.coerceIn(0f, 1f)
                setCard()

                for (v in views) {
                    val a0 = startAlpha[v] ?: 0f
                    if (v === incoming) {
                        val c = ((f - 0.35f) / 0.35f).coerceIn(0f, 1f)
                        v.alpha = a0 + (1f - a0) * c
                        v.scaleX = 0.94f + 0.06f * c
                        v.scaleY = 0.94f + 0.06f * c
                    } else {
                        v.alpha = a0 * (1f - (f / 0.25f).coerceIn(0f, 1f))
                    }
                }
                if (!idlePill) {
                    card.alpha = when {
                        to == Shape.IDLE -> startCardAlpha * (1f - ((f - 0.6f) / 0.4f).coerceIn(0f, 1f))
                        else -> max(startCardAlpha, (f / 0.12f).coerceIn(0f, 1f))
                    }
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    animating = false
                    if (cancelled) return
                    settle(to)
                    if (to != Shape.ALERT && alertInfo == null && queue.isNotEmpty()) {
                        postDelayed({ if (alertInfo == null) nextAlert() }, 120)
                    }
                }
            })
            start()
        }

        removeCallbacks(ticker)
        if (to == Shape.MEDIA) { updatePosition(); postDelayed(ticker, 500) }
    }

    /** 애니메이션이 끝난 뒤: 창을 딱 맞는 크기로 줄이고 터치 영역 정리 */
    private fun settle(s: Shape) {
        val size = sizeFor(s)
        curW = size.w; curH = size.h; curR = size.r
        for (v in listOf<View>(compactView, mediaView, alertView)) {
            val on = v === contentFor(s)
            v.alpha = if (on) 1f else 0f
            v.scaleX = 1f; v.scaleY = 1f
        }
        card.alpha = if (s == Shape.IDLE && !idlePill) 0f else 1f
        cWave.playing = media?.playing == true && s == Shape.COMPACT
        mWave.playing = media?.playing == true && s == Shape.MEDIA
        val m = if (s == Shape.IDLE) 0 else pressMargin
        setWindow(size.w.roundToInt() + m * 2, size.h.roundToInt() + m, touchable = s != Shape.IDLE, watchOutside = s == Shape.MEDIA)
    }

    private fun setWindow(w: Int, h: Int, touchable: Boolean, watchOutside: Boolean = false) {
        winW = min(screenW, w)
        winX = (hole.centerX() - winW / 2).coerceIn(0, max(0, screenW - winW))
        params.x = winX
        params.y = windowTop()
        params.width = winW
        params.height = max(1, h)
        var f = params.flags
        f = if (touchable) f and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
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
        lp.leftMargin = hole.centerX() - winX - wi / 2
        lp.topMargin = 0
        card.layoutParams = lp
        bg.cornerRadius = max(0f, min(curR, curH / 2f))
        card.invalidateOutline()
    }

    // ======================= 화면 구성 =======================

    private fun readCutout() {
        val metrics = wm.currentWindowMetrics
        screenW = metrics.bounds.width()
        val cut = metrics.windowInsets.displayCutout?.boundingRectTop
        hole = if (cut != null && !cut.isEmpty) Rect(cut)
        else Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))

        // 작은 섬: 높이 = 링 높이, 앨범아트는 그 안에 꽉 차게
        (compactView.layoutParams as FrameLayout.LayoutParams).apply { width = compactW(); height = idleH() }
        compactView.layoutParams = compactView.layoutParams
        val art = max(dpi(14), idleH() - dpi(8))
        cArt.layoutParams = LinearLayout.LayoutParams(art, art)
        cWave.layoutParams = LinearLayout.LayoutParams(dpi(22), max(dpi(10), idleH() - dpi(14)))
        compactView.setPadding(dpi(4) + ringPad, 0, dpi(10) + ringPad, 0)

        // 펼친 카드: 내용은 카메라 아래부터
        for (v in listOf(alertView, mediaView)) {
            (v.layoutParams as FrameLayout.LayoutParams).width = expW()
            v.layoutParams = v.layoutParams
        }
        alertView.setPadding(dpi(16), idleH() + dpi(6), dpi(16), dpi(16))
        mediaView.setPadding(dpi(18), idleH() + dpi(6), dpi(18), dpi(12))
    }

    private fun rounded(v: View, r: Float) {
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
        v.clipToOutline = true
    }

    private fun topCenter(w: Int, h: Int) = FrameLayout.LayoutParams(w, h).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    }

    private fun buildCompact() {
        compactView.orientation = LinearLayout.HORIZONTAL
        compactView.gravity = Gravity.CENTER_VERTICAL
        compactView.alpha = 0f
        cArt.scaleType = ImageView.ScaleType.CENTER_CROP
        rounded(cArt, dp(6f))
        compactView.addView(cArt, LinearLayout.LayoutParams(dpi(24), dpi(24)))
        compactView.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        compactView.addView(cWave, LinearLayout.LayoutParams(dpi(22), dpi(16)))
        card.addView(compactView, topCenter(dpi(200), dpi(30)))
    }

    private fun buildAlert() {
        alertView.orientation = LinearLayout.HORIZONTAL
        alertView.gravity = Gravity.TOP
        alertView.alpha = 0f

        aIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        aIcon.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        aIcon.clipToOutline = true
        alertView.addView(aIcon, LinearLayout.LayoutParams(dpi(40), dpi(40)))

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(12), 0, 0, 0) }
        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        styleTitle(aTitle)
        top.addView(aTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        aApp.setTextColor(Color.parseColor("#8E8E93"))
        aApp.textSize = 12f
        aApp.maxLines = 1
        aApp.setPadding(dpi(8), 0, 0, 0)
        top.addView(aApp)
        col.addView(top)
        aBody.setTextColor(Color.parseColor("#D1D1D6"))
        aBody.textSize = 14f
        aBody.maxLines = 2
        aBody.ellipsize = TextUtils.TruncateAt.END
        aBody.setLineSpacing(0f, 1.1f)
        aBody.setPadding(0, dpi(2), 0, 0)
        col.addView(aBody)
        alertView.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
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
        mArtist.setTextColor(Color.parseColor("#AEAEB2"))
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
            t.setTextColor(Color.parseColor("#8E8E93"))
            t.textSize = 11f
            t.typeface = Typeface.MONOSPACE
        }
        mBar.max = 1000
        mBar.progressTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        mBar.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#3AFFFFFF"))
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
                        v.animate().scaleX(1f).scaleY(1f).setDuration(320)
                            .setInterpolator(OvershootInterpolator(3f)).start()
                }
                false
            }
            b.setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                media?.controller?.transportControls?.let(action)
            }
            controls.addView(b, LinearLayout.LayoutParams(dpi(size), dpi(size)).apply { marginStart = dpi(14); marginEnd = dpi(14) })
        }
        btn(ImageButton(context), android.R.drawable.ic_media_previous, 44) { it.skipToPrevious() }
        btn(mPlay, android.R.drawable.ic_media_pause, 52) { tc -> if (media?.playing == true) tc.pause() else tc.play() }
        btn(ImageButton(context), android.R.drawable.ic_media_next, 44) { it.skipToNext() }
        mediaView.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(4) })

        card.addView(mediaView, topCenter(dpi(300), ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun styleTitle(t: TextView) {
        t.setTextColor(Color.WHITE)
        t.textSize = 15f
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
    }

    // ======================= 내용 채우기 =======================

    private fun bindAlert(info: IslandInfo) {
        aIcon.setImageDrawable(info.icon)
        aTitle.text = info.title
        aApp.text = info.trailing ?: ""
        aApp.visibility = if (info.trailing.isNullOrEmpty()) View.GONE else View.VISIBLE
        aBody.text = info.text
        aBody.visibility = if (info.text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun bindMedia(m: MediaState) {
        if (m.art != null) {
            cArt.setImageBitmap(m.art); mArt.setImageBitmap(m.art)
        } else {
            cArt.setImageDrawable(m.appIcon); mArt.setImageDrawable(m.appIcon)
        }
        mTitle.text = m.title
        mArtist.text = m.artist
        mArtist.visibility = if (m.artist.isEmpty()) View.GONE else View.VISIBLE
        cWave.color = m.accent
        mWave.color = m.accent
        cWave.playing = m.playing && shape == Shape.COMPACT
        mWave.playing = m.playing && shape == Shape.MEDIA
        mPlay.setImageResource(if (m.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
        updatePosition()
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

    private fun openPendingIntent(pi: PendingIntent?) {
        if (pi != null) pendingIntentSender?.invoke(pi)
    }

    // ======================= 누르는 느낌 =======================

    private fun pressDown() {
        pressed = true
        removeCallbacks(holdGrow)
        animatePress(0.94f, 110L) { f -> 1f - (1f - f) * (1f - f) * (1f - f) }   // 빠르게 눌림
        if (shape == Shape.COMPACT) postDelayed(holdGrow, 220)
    }

    private fun releasePress() {
        pressed = false
        removeCallbacks(holdGrow)
        animatePress(1f, 560L) { f -> springPop(f * 0.56f) }                       // 통통 튀며 복귀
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
                card.pivotY = 0f                        // 위쪽(카메라)에 붙은 채로 줄었다 커짐
                card.scaleX = sc
                card.scaleY = sc
            }
            start()
        }
    }

    private fun easeInOut(f: Float) = if (f < 0.5f) 2 * f * f else 1 - (-2 * f + 2) * (-2 * f + 2) / 2

    /** 누름에서 복귀할 때: 더 탄력 있는 스프링 (감쇠비 0.5) */
    private fun springPop(t: Float): Float {
        val zeta = 0.5
        val omega = 2 * Math.PI / 0.36
        val wd = omega * sqrt(1 - zeta * zeta)
        val e = exp(-zeta * omega * t)
        return (1 - e * (cos(wd * t) + zeta * omega / wd * sin(wd * t))).toFloat()
    }

    // ======================= 움직임 곡선 =======================

    /** 살짝 튕기는 스프링 (감쇠비 0.72, 반응 0.42초) */
    private fun springOut(t: Float): Float {
        val zeta = 0.72
        val omega = 2 * Math.PI / 0.42
        val wd = omega * sqrt(1 - zeta * zeta)
        val e = exp(-zeta * omega * t)
        return (1 - e * (cos(wd * t) + zeta * omega / wd * sin(wd * t))).toFloat()
    }

    /** 튕김 없이 빠르게 수렴 (줄어들 때) */
    private fun criticallyDamped(t: Float): Float {
        val omega = 2 * Math.PI / 0.34
        return (1 - exp(-omega * t) * (1 + omega * t)).toFloat()
    }

    // ======================= 터치 =======================

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            if (shape == Shape.MEDIA) { mediaOpen = false; refresh() }
            return true
        }
        // 버튼이 있는 펼친 음악 화면은 버튼마다 따로 반응하므로 섬 전체는 누르지 않음
        if (shape == Shape.COMPACT || shape == Shape.ALERT) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> pressDown()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (pressed) releasePress()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean =
        if (shape != Shape.IDLE) gestures.onTouchEvent(event) else false
}
