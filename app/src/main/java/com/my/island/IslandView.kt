package com.my.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.max
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class IslandView(ctx: Context, private val wm: WindowManager) : FrameLayout(ctx) {

    enum class Mode { HIDDEN, COMPACT, EXPANDED }

    var onTap: (() -> Unit)? = null
    var onHold: (() -> Unit)? = null

    var mode = Mode.HIDDEN
        private set
    private var current: IslandInfo? = null

    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private fun dpi(v: Int) = (v * density).roundToInt()

    private val bg = GradientDrawable().apply { setColor(Color.BLACK) }
    private val hole: Rect
    private val screenW: Int
    private val pillH: Int
    private val params: WindowManager.LayoutParams

    private var curW = 0f
    private var curH = 0f
    private var curR = 0f
    private var anim: ValueAnimator? = null

    // 작은(compact) 상태: [아이콘] ··· (카메라) ··· [텍스트]
    private val compactRow = LinearLayout(ctx)
    private val cIcon = ImageView(ctx)
    private val cText = TextView(ctx)

    // 펼친(expanded) 상태
    private val expandedBox = LinearLayout(ctx)
    private val eIcon = ImageView(ctx)
    private val eTitle = TextView(ctx)
    private val eText = TextView(ctx)
    private val progressBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal)
    private val controls = LinearLayout(ctx)
    private val btnPrev = ImageButton(ctx)
    private val btnPlay = ImageButton(ctx)
    private val btnNext = ImageButton(ctx)

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onTap?.invoke(); return true
        }
        override fun onLongPress(e: MotionEvent) {
            onHold?.invoke()
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (velocityY < -800 && mode == Mode.EXPANDED) { go(Mode.COMPACT); return true }
            return false
        }
    })

    private val ovalOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setOval(0, 0, view.width, view.height)
        }
    }

    init {
        // 카메라 구멍 위치 계산
        val metrics = wm.currentWindowMetrics
        screenW = metrics.bounds.width()
        val cut = metrics.windowInsets.displayCutout?.boundingRectTop
        hole = if (cut != null && !cut.isEmpty) Rect(cut)
        else Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))
        pillH = max(hole.height() + dpi(10), dpi(32))

        params = WindowManager.LayoutParams(
            hole.width(), hole.height(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "PixelIsland"
        }

        background = bg
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
        visibility = View.INVISIBLE

        buildCompact()
        buildExpanded()

        curW = hole.width().toFloat()
        curH = hole.height().toFloat()
        curR = curH / 2f
    }

    private fun roundOutline(r: Float) = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, r)
        }
    }

    private fun buildCompact() {
        compactRow.orientation = LinearLayout.HORIZONTAL
        compactRow.gravity = Gravity.CENTER_VERTICAL
        compactRow.setPadding(dpi(6), 0, dpi(14), 0)

        val s = pillH - dpi(10)
        cIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        cIcon.outlineProvider = ovalOutline
        cIcon.clipToOutline = true
        compactRow.addView(cIcon, LinearLayout.LayoutParams(s, s))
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
        expandedBox.setPadding(dpi(18), pillH + dpi(2), dpi(18), dpi(14))

        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        eIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        eIcon.outlineProvider = roundOutline(dp(12f))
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
        progressBar.progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#34C759"))
        progressBar.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#33FFFFFF"))
        val plp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpi(6))
        plp.topMargin = dpi(12)
        expandedBox.addView(progressBar, plp)

        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER
        controls.setPadding(0, dpi(8), 0, 0)
        setupButton(btnPrev, android.R.drawable.ic_media_previous) {
            current?.media?.transportControls?.skipToPrevious()
        }
        setupButton(btnPlay, android.R.drawable.ic_media_pause) {
            val info = current ?: return@setupButton
            val tc = info.media?.transportControls ?: return@setupButton
            if (info.isPlaying) tc.pause() else tc.play()
        }
        setupButton(btnNext, android.R.drawable.ic_media_next) {
            current?.media?.transportControls?.skipToNext()
        }
        expandedBox.addView(controls)

        expandedBox.alpha = 0f
        expandedBox.visibility = View.GONE
        addView(
            expandedBox,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun setupButton(b: ImageButton, icon: Int, click: () -> Unit) {
        b.setImageResource(icon)
        b.background = null
        b.setColorFilter(Color.WHITE)
        b.scaleType = ImageView.ScaleType.FIT_CENTER
        b.setPadding(dpi(8), dpi(8), dpi(8), dpi(8))
        b.setOnClickListener { click() }
        val lp = LinearLayout.LayoutParams(dpi(48), dpi(48))
        lp.marginStart = dpi(12)
        lp.marginEnd = dpi(12)
        controls.addView(b, lp)
    }

    // ---------- 외부 API ----------

    fun attach() {
        applyLayout()
        wm.addView(this, params)
    }

    fun detach() {
        anim?.cancel()
        try { wm.removeView(this) } catch (_: Exception) {}
    }

    /** expand: true=펼침, false=작게, null=현재 상태 유지 */
    fun show(info: IslandInfo, expand: Boolean?) {
        current = info
        bind(info)
        val target = when {
            expand == true -> Mode.EXPANDED
            expand == false -> Mode.COMPACT
            mode == Mode.HIDDEN -> Mode.COMPACT
            else -> mode
        }
        go(target)
    }

    fun hide() {
        current = null
        go(Mode.HIDDEN)
    }

    fun toggle() {
        if (current == null) return
        go(if (mode == Mode.EXPANDED) Mode.COMPACT else Mode.EXPANDED)
    }

    fun currentInfo(): IslandInfo? = current

    // ---------- 내부 ----------

    private fun bind(info: IslandInfo) {
        cIcon.setImageDrawable(info.icon)
        eIcon.setImageDrawable(info.icon)
        cText.text = info.trailing ?: if (info.media != null) "♪" else info.title
        progressBar.visibility = if (info.progress >= 0) View.VISIBLE else View.GONE
        if (info.progress >= 0) progressBar.progress = info.progress
        eTitle.text = info.title
        eText.text = info.text
        eText.visibility = if (info.text.isEmpty()) View.GONE else View.VISIBLE
        controls.visibility = if (info.media != null) View.VISIBLE else View.GONE
        btnPlay.setImageResource(
            if (info.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
    }

    private fun go(target: Mode) {
        mode = target
        val tw: Float
        val th: Float
        val tr: Float
        when (target) {
            Mode.HIDDEN -> {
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

        if (target != Mode.HIDDEN) visibility = View.VISIBLE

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
            if (mode == Mode.HIDDEN) { visibility = View.INVISIBLE; applyLayout() }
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
        // 카메라 구멍을 중심으로, 커질 때는 아래로 자람
        params.y = if (h <= pillH) max(0, hole.centerY() - h / 2) else max(0, hole.centerY() - pillH / 2)
        bg.cornerRadius = max(0f, minOf(curR, h / 2f))
        invalidateOutline()
        // 숨김 상태에서는 터치를 아래 앱으로 그대로 통과
        params.flags = if (mode == Mode.HIDDEN && visibility != View.VISIBLE)
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (isAttachedToWindow) {
            try { wm.updateViewLayout(this, params) } catch (_: Exception) {}
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = gestures.onTouchEvent(event)
}
