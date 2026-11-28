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
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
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

/**
 * 카메라 구멍을 감싸는 다이나믹 아일랜드 (다른 앱 위에 표시 권한 필요)
 *
 *  평소: 카메라를 감싸는 작은 검은 링 (idlePill=false면 안 보임)
 *  알림: 링에서 스프링처럼 늘어나 카드로 펼쳐짐 → 몇 초 뒤 다시 링으로
 *  조작: 탭 = 알림 열기, 위로 밀기 = 닫기
 *
 * 창 크기는 펼치기 직전에 한 번만 바꾸고, 애니메이션은 창 안에서만 돌려서 끊김이 없게 했습니다.
 */
@SuppressLint("ViewConstructor")
class OverlayIsland(ctx: Context, private val wm: WindowManager) : FrameLayout(ctx) {

    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private fun dpi(v: Int) = (v * density).roundToInt()

    /** 카메라 바깥 여백(px) */
    var ringPad = dpi(3)
        set(v) {
            field = v
            readCutout()
            if (!expanded && !animating) layoutIdle()
        }

    /** 알림이 없을 때도 링을 보여줄지 */
    var idlePill = true
        set(v) {
            field = v
            if (!expanded && !animating) layoutIdle()
        }

    // ---------- 모양 ----------
    private val slack = dpi(10)                    // 스프링이 살짝 넘칠 공간
    private val expandedRadius = dp(32f)
    private var screenW = ctx.resources.displayMetrics.widthPixels
    private var hole = Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))
    private fun idleW() = hole.width() + ringPad * 2
    private fun idleH() = hole.height() + ringPad * 2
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
    private val content = LinearLayout(ctx)
    private val icon = ImageView(ctx)
    private val titleView = TextView(ctx)
    private val appView = TextView(ctx)
    private val bodyView = TextView(ctx)

    // ---------- 상태 ----------
    private var expanded = false
    private var animating = false
    private var progress = 0f                     // 0 = 링, 1 = 카드
    private var anim: ValueAnimator? = null
    private var current: IslandInfo? = null
    private val queue = ArrayDeque<Pair<IslandInfo, Long>>()
    private val collapseRunnable = Runnable { collapse() }

    private var winX = 0
    private var expW = 0
    private var expH = 0

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (expanded) {
                val tap = current?.onTap
                tap?.invoke()
                collapse()
            }
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (velocityY < -600 && expanded) { collapse(); return true }
            return false
        }
    })

    init {
        clipChildren = false
        card.background = bg
        card.outlineProvider = ViewOutlineProvider.BACKGROUND
        card.clipToOutline = true
        buildContent()
        card.addView(content, FrameLayout.LayoutParams(dpi(300), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        })
        addView(card, FrameLayout.LayoutParams(1, 1))
    }

    private fun buildContent() {
        content.orientation = LinearLayout.HORIZONTAL
        content.gravity = Gravity.TOP
        content.alpha = 0f

        icon.scaleType = ImageView.ScaleType.CENTER_CROP
        icon.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        icon.clipToOutline = true
        content.addView(icon, LinearLayout.LayoutParams(dpi(40), dpi(40)))

        val col = LinearLayout(context)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dpi(12), 0, 0, 0)

        val top = LinearLayout(context)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        titleView.setTextColor(Color.WHITE)
        titleView.textSize = 15f
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        titleView.maxLines = 1
        titleView.ellipsize = TextUtils.TruncateAt.END
        top.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        appView.setTextColor(Color.parseColor("#8E8E93"))
        appView.textSize = 12f
        appView.maxLines = 1
        appView.setPadding(dpi(8), 0, 0, 0)
        top.addView(appView)
        col.addView(top)

        bodyView.setTextColor(Color.parseColor("#D1D1D6"))
        bodyView.textSize = 14f
        bodyView.maxLines = 2
        bodyView.ellipsize = TextUtils.TruncateAt.END
        bodyView.setLineSpacing(0f, 1.1f)
        bodyView.setPadding(0, dpi(2), 0, 0)
        col.addView(bodyView)

        content.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    // ---------- 외부 API ----------

    fun attach() {
        readCutout()
        layoutIdle()
        wm.addView(this, params)
    }

    fun detach() {
        anim?.cancel()
        removeCallbacks(collapseRunnable)
        try { wm.removeView(this) } catch (_: Exception) {}
    }

    /** 알림 표시. 여러 개면 차례대로 */
    fun alert(info: IslandInfo, durationMs: Long = 4000) {
        queue.addLast(info to durationMs)
        if (!expanded && !animating) next()
    }

    // ---------- 내부 ----------

    private fun readCutout() {
        val metrics = wm.currentWindowMetrics
        screenW = metrics.bounds.width()
        val cut = metrics.windowInsets.displayCutout?.boundingRectTop
        hole = if (cut != null && !cut.isEmpty) Rect(cut)
        else Rect(screenW / 2 - dpi(12), dpi(10), screenW / 2 + dpi(12), dpi(34))
        // 카드 내용은 카메라 아래부터
        content.setPadding(dpi(16), idleH() + dpi(6), dpi(16), dpi(16))
    }

    private fun next() {
        val n = queue.removeFirstOrNull() ?: return
        current = n.first
        bind(n.first)
        expand()
        removeCallbacks(collapseRunnable)
        postDelayed(collapseRunnable, n.second)
    }

    private fun bind(info: IslandInfo) {
        icon.setImageDrawable(info.icon)
        titleView.text = info.title
        appView.text = info.trailing ?: ""
        appView.visibility = if (info.trailing.isNullOrEmpty()) View.GONE else View.VISIBLE
        bodyView.text = info.text
        bodyView.visibility = if (info.text.isEmpty()) View.GONE else View.VISIBLE
    }

    /** 평소 상태: 창 = 링 크기, 터치 통과 */
    private fun layoutIdle() {
        expanded = false
        progress = 0f
        winX = hole.centerX() - idleW() / 2
        params.x = winX
        params.y = windowTop()
        params.width = idleW()
        params.height = idleH()
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        setCard(idleW().toFloat(), idleH().toFloat(), idleH() / 2f)
        card.alpha = if (idlePill) 1f else 0f
        content.alpha = 0f
        updateWindow()
    }

    private fun expand() {
        expanded = true
        expW = min(screenW - dpi(20), dpi(440))
        (content.layoutParams as FrameLayout.LayoutParams).width = expW
        content.layoutParams = content.layoutParams
        content.measure(
            View.MeasureSpec.makeMeasureSpec(expW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        expH = max(content.measuredHeight, idleH() * 2)

        // 창을 최종 크기(+여유)로 한 번만 키움. 카드는 아직 링 크기 그대로라 화면엔 변화 없음
        val winW = min(screenW, expW + slack * 2)
        winX = (hole.centerX() - winW / 2).coerceIn(0, max(0, screenW - winW))
        params.x = winX
        params.width = winW
        params.height = expH + slack
        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        applyProgress(progress)
        updateWindow()

        content.pivotX = expW / 2f
        content.pivotY = 0f
        animateTo(1f, 650L, ::springOut)
    }

    private fun collapse() {
        removeCallbacks(collapseRunnable)
        if (!expanded) return
        expanded = false
        animateTo(0f, 420L, ::criticallyDamped) {
            layoutIdle()
            if (queue.isNotEmpty()) postDelayed({ next() }, 120)
        }
    }

    /** p: 0 = 링, 1 = 카드 (스프링 때문에 1을 살짝 넘을 수 있음) */
    private fun applyProgress(p: Float) {
        progress = p
        val iw = idleW().toFloat()
        val ih = idleH().toFloat()
        val w = iw + (expW - iw) * p
        val h = ih + (expH - ih) * p
        val r = ih / 2f + (expandedRadius - ih / 2f) * p.coerceIn(0f, 1f)
        setCard(w, h, r)

        // 내용은 카드가 충분히 커진 뒤에 살짝 확대되며 나타남
        val c = ((p - 0.45f) / 0.4f).coerceIn(0f, 1f)
        content.alpha = c
        content.scaleX = 0.94f + 0.06f * c
        content.scaleY = 0.94f + 0.06f * c

        if (!idlePill) card.alpha = (p / 0.12f).coerceIn(0f, 1f)
    }

    private fun setCard(w: Float, h: Float, r: Float) {
        val lp = card.layoutParams as FrameLayout.LayoutParams
        val wi = max(1, w.roundToInt())
        lp.width = wi
        lp.height = max(1, h.roundToInt())
        lp.leftMargin = hole.centerX() - winX - wi / 2
        lp.topMargin = 0
        card.layoutParams = lp
        bg.cornerRadius = max(0f, min(r, h / 2f))
        card.invalidateOutline()
    }

    private fun animateTo(target: Float, ms: Long, curve: (Float) -> Float, end: (() -> Unit)? = null) {
        anim?.cancel()
        val from = progress
        animating = true
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = (it.animatedValue as Float) * ms / 1000f
                applyProgress(from + (target - from) * curve(t))
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    animating = false
                    if (!cancelled) {
                        applyProgress(target)
                        end?.invoke()
                    }
                }
            })
            start()
        }
    }

    /** 살짝 튕기는 스프링 (감쇠비 0.72, 반응 0.42초) */
    private fun springOut(t: Float): Float {
        val zeta = 0.72
        val omega = 2 * Math.PI / 0.42
        val wd = omega * sqrt(1 - zeta * zeta)
        val e = exp(-zeta * omega * t)
        return (1 - e * (cos(wd * t) + zeta * omega / wd * sin(wd * t))).toFloat()
    }

    /** 튕김 없이 빠르게 수렴 (접힐 때) */
    private fun criticallyDamped(t: Float): Float {
        val omega = 2 * Math.PI / 0.34
        return (1 - exp(-omega * t) * (1 + omega * t)).toFloat()
    }

    private fun updateWindow() {
        if (isAttachedToWindow) {
            try { wm.updateViewLayout(this, params) } catch (_: Exception) {}
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean =
        if (expanded) gestures.onTouchEvent(event) else false
}
