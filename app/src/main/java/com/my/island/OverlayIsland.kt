package com.my.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.WindowManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.max
import kotlin.math.roundToInt

/** 섬에 표시할 내용 */
data class IslandInfo(
    val key: String,
    val icon: Drawable?,
    val title: String,
    val text: String = "",
    val trailing: String? = null,   // 작은 섬 오른쪽 짧은 글자
    val progress: Int = -1,         // 0~100, -1이면 진행바 없음
    val onTap: (() -> Unit)? = null,
)

/**
 * 모든 앱 위에 카메라 구멍 주변으로 그리는 다이나믹 아일랜드 (다른 앱 위에 표시 권한 필요).
 * 조작: 탭 = 알림 열기, 위로 밀기 = 넘기기, 길게 누르기 = 펼치기
 */
@SuppressLint("ViewConstructor")
class OverlayIsland(private val activity: Context, private val wm: WindowManager) : FrameLayout(activity) {

    enum class Mode { HIDDEN, COMPACT, EXPANDED }

    var mode = Mode.HIDDEN
        private set

    /** 카메라 구멍 바깥쪽 여백(px). 평소 섬 = 카메라 + 이 여백 */
    var ringPad = 0
        set(v) {
            field = v
            readCutout()
            go(mode)
        }

    /** 알림이 없을 때도 아이폰처럼 작은 검은 섬을 띄워 둘지 */
    var idlePill = false
        set(v) { field = v; if (mode == Mode.HIDDEN) go(Mode.HIDDEN) }
    private var current: IslandInfo? = null

    // 평소에 머무를 내용(Live Activity 등)과, 잠깐 펼쳐질 알림 대기열
    private var base: IslandInfo? = null
    private val alertQueue = ArrayDeque<Pair<IslandInfo, Long>>()
    private var alerting = false
    private val nextAlertRunnable = Runnable { nextAlert() }

    private val density = activity.resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private fun dpi(v: Int) = (v * density).roundToInt()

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

    private var screenW = activity.resources.displayMetrics.widthPixels
    private var hole = Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))
    private var pillH = dpi(34)

    private var curW = 0f
    private var curH = 0f
    private var curR = 0f
    private var anim: ValueAnimator? = null

    private val compactRow = LinearLayout(activity)
    private val cIcon = ImageView(activity)
    private val cText = TextView(activity)

    private val expandedBox = LinearLayout(activity)
    private val eIcon = ImageView(activity)
    private val eTitle = TextView(activity)
    private val eText = TextView(activity)
    private val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)

    private val ovalOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setOval(0, 0, view.width, view.height)
        }
    }

    private val gestures = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val tap = current?.onTap
            if (alerting) {
                removeCallbacks(nextAlertRunnable)
                tap?.invoke()
                nextAlert()
            } else if (mode == Mode.EXPANDED || tap == null) toggle() else tap()
            return true
        }
        override fun onLongPress(e: MotionEvent) {
            if (mode == Mode.COMPACT) go(Mode.EXPANDED)
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (velocityY < -800 && alerting) { removeCallbacks(nextAlertRunnable); nextAlert(); return true }
            if (velocityY < -800 && mode == Mode.EXPANDED) { go(Mode.COMPACT); return true }
            return false
        }
    })

    init {
        background = bg
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
                visibility = View.INVISIBLE
        buildCompact()
        buildExpanded()
    }

    // ---------- 외부 API ----------

    fun attach() {
        readCutout()
        curW = hole.width().toFloat(); curH = hole.height().toFloat(); curR = curH / 2f
        applyLayout()
        wm.addView(this, params)
    }

    fun detach() {
        anim?.cancel()
        removeCallbacks(nextAlertRunnable)
        try { wm.removeView(this) } catch (_: Exception) {}
    }

    /** 평소 표시 내용 (배달·타이머 같은 Live Activity). expand: true=펼침, false=작게, null=현재 유지 */
    fun show(info: IslandInfo, expand: Boolean? = null) {
        base = info
        if (alerting) return            // 알림이 끝나면 이 내용으로 돌아옴
        current = info
        bind(info)
        go(
            when {
                expand == true -> Mode.EXPANDED
                expand == false -> Mode.COMPACT
                mode == Mode.HIDDEN -> Mode.COMPACT
                else -> mode
            }
        )
    }

    fun hide() {
        base = null
        if (alerting) return
        current = null
        go(Mode.HIDDEN)
    }

    /** 알림: 섬이 펼쳐졌다가 durationMs 뒤 원래 상태로. 여러 개면 차례대로 */
    fun alert(info: IslandInfo, durationMs: Long = 4000) {
        alertQueue.addLast(info to durationMs)
        if (!alerting) nextAlert()
    }

    private fun nextAlert() {
        val next = alertQueue.removeFirstOrNull()
        if (next == null) {
            alerting = false
            val b = base
            if (b != null) { current = b; bind(b); go(Mode.COMPACT) } else { current = null; go(Mode.HIDDEN) }
            return
        }
        alerting = true
        current = next.first
        bind(next.first)
        go(Mode.EXPANDED)
        postDelayed(nextAlertRunnable, next.second)
    }

    fun toggle() {
        if (current == null) return
        go(if (mode == Mode.EXPANDED) Mode.COMPACT else Mode.EXPANDED)
    }

    // ---------- 내부 ----------

    private fun readCutout() {
        val metrics = wm.currentWindowMetrics
        screenW = metrics.bounds.width()
        val cut = metrics.windowInsets.displayCutout?.boundingRectTop
        hole = if (cut != null && !cut.isEmpty) Rect(cut)
        else Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))
        // 알림이 뜰 때의 섬 높이 = 카메라 + 여백 (아이콘이 들어갈 최소 높이는 확보)
        pillH = max(hole.height() + ringPad * 2, dpi(24))
        compactRow.layoutParams = (compactRow.layoutParams as FrameLayout.LayoutParams).also { it.height = pillH }
        val s = pillH - dpi(10)
        cIcon.layoutParams = LinearLayout.LayoutParams(s, s)
        expandedBox.setPadding(dpi(18), pillH + dpi(2), dpi(18), dpi(16))
    }

    private fun buildCompact() {
        compactRow.orientation = LinearLayout.HORIZONTAL
        compactRow.gravity = Gravity.CENTER_VERTICAL
        compactRow.setPadding(dpi(6), 0, dpi(14), 0)
        cIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        cIcon.outlineProvider = ovalOutline
        cIcon.clipToOutline = true
        compactRow.addView(cIcon, LinearLayout.LayoutParams(dpi(24), dpi(24)))
        compactRow.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        cText.setTextColor(Color.WHITE)
        cText.textSize = 12f
        cText.maxLines = 1
        cText.ellipsize = TextUtils.TruncateAt.END
        cText.maxWidth = dpi(70)
        compactRow.addView(
            cText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        compactRow.alpha = 0f
        addView(compactRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, pillH))
    }

    private fun buildExpanded() {
        expandedBox.orientation = LinearLayout.VERTICAL
        expandedBox.setPadding(dpi(18), pillH + dpi(2), dpi(18), dpi(16))

        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        eIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        eIcon.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(12f))
            }
        }
        eIcon.clipToOutline = true
        row.addView(eIcon, LinearLayout.LayoutParams(dpi(52), dpi(52)))

        val col = LinearLayout(context)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dpi(12), 0, 0, 0)
        eTitle.setTextColor(Color.WHITE)
        eTitle.textSize = 15f
        eTitle.setTypeface(eTitle.typeface, Typeface.BOLD)
        eTitle.maxLines = 1
        eTitle.ellipsize = TextUtils.TruncateAt.END
        eText.setTextColor(Color.parseColor("#B3FFFFFF"))
        eText.textSize = 13f
        eText.maxLines = 2
        eText.ellipsize = TextUtils.TruncateAt.END
        col.addView(eTitle)
        col.addView(eText)
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        expandedBox.addView(row)

        progressBar.max = 100
        progressBar.progressTintList = ColorStateList.valueOf(Color.parseColor("#34C759"))
        progressBar.progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#33FFFFFF"))
        val plp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(6))
        plp.topMargin = dpi(12)
        expandedBox.addView(progressBar, plp)

        expandedBox.alpha = 0f
        expandedBox.visibility = View.GONE
        addView(
            expandedBox,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun bind(info: IslandInfo) {
        cIcon.setImageDrawable(info.icon)
        eIcon.setImageDrawable(info.icon)
        cText.text = info.trailing ?: info.title
        eTitle.text = info.title
        eText.text = info.text
        eText.visibility = if (info.text.isEmpty()) View.GONE else View.VISIBLE
        progressBar.visibility = if (info.progress >= 0) View.VISIBLE else View.GONE
        if (info.progress >= 0) progressBar.progress = info.progress
    }

    private fun go(target: Mode) {
        mode = target
        val tw: Float
        val th: Float
        val tr: Float
        when (target) {
            Mode.HIDDEN -> if (idlePill) {
                // 평소: 카메라 구멍을 감싸는 작은 원
                tw = (hole.width() + ringPad * 2).toFloat()
                th = (hole.height() + ringPad * 2).toFloat()
                tr = th / 2f
            } else {
                tw = hole.width().toFloat(); th = hole.height().toFloat(); tr = th / 2f
            }
            Mode.COMPACT -> {
                tw = dp(210f); th = pillH.toFloat(); tr = th / 2f
            }
            Mode.EXPANDED -> {
                val ew = minOf(screenW - dpi(20), dpi(420))
                expandedBox.visibility = View.VISIBLE
                expandedBox.measure(
                    View.MeasureSpec.makeMeasureSpec(ew, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                tw = ew.toFloat()
                th = max(expandedBox.measuredHeight, pillH * 2).toFloat()
                tr = dp(34f)
            }
        }

        if (target != Mode.HIDDEN || idlePill) visibility = View.VISIBLE

        compactRow.animate().cancel()
        expandedBox.animate().cancel()
        compactRow.animate()
            .alpha(if (target == Mode.COMPACT) 1f else 0f)
            .setStartDelay(if (target == Mode.COMPACT) 150L else 0L)
            .setDuration(180).start()
        expandedBox.animate()
            .alpha(if (target == Mode.EXPANDED) 1f else 0f)
            .setStartDelay(if (target == Mode.EXPANDED) 150L else 0L)
            .setDuration(180).start()

        animateTo(tw, th, tr) {
            if (mode == Mode.HIDDEN && !idlePill) { visibility = View.INVISIBLE; applyLayout() }
            if (mode != Mode.EXPANDED) expandedBox.visibility = View.GONE
        }
    }

    private fun animateTo(w: Float, h: Float, r: Float, after: () -> Unit) {
        anim?.cancel()
        val sw = curW
        val sh = curH
        val sr = curR
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = OvershootInterpolator(1.1f)
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                curW = sw + (w - sw) * t
                curH = sh + (h - sh) * t
                curR = sr + (r - sr) * t
                applyLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = after()
            })
            start()
        }
    }

    private fun applyLayout() {
        val w = max(1, curW.roundToInt())
        val h = max(1, curH.roundToInt())
        params.width = w
        params.height = h
        params.x = (hole.centerX() - w / 2).coerceIn(0, max(0, screenW - w))
        params.y = if (h <= pillH) max(0, hole.centerY() - h / 2) else max(0, hole.centerY() - pillH / 2)
        // 숨겨져 있을 때는 터치를 아래 앱으로 그대로 통과
        params.flags = if (mode == Mode.HIDDEN)
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        bg.cornerRadius = max(0f, minOf(curR, h / 2f))
        invalidateOutline()
        if (isAttachedToWindow) {
            try { wm.updateViewLayout(this, params) } catch (_: Exception) {}
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean =
        if (mode == Mode.HIDDEN) false else gestures.onTouchEvent(event)
}
