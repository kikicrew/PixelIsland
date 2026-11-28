package com.my.island

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/** 충전 표시: 배터리 모양에 초록색이 차오름 */
class BatteryView(ctx: Context) : View(ctx) {
    private var level = 0f            // 0~1, 그려지는 값
    private var anim: ValueAnimator? = null
    var color: Int = Color.parseColor("#34C759")

    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#8E8E93")
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    /** 0에서 target%까지 차오르는 애니메이션 */
    fun fillTo(percent: Int) {
        anim?.cancel()
        level = 0f
        anim = ValueAnimator.ofFloat(0f, (percent.coerceIn(0, 100)) / 100f).apply {
            duration = 900
            startDelay = 200
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { level = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val sw = h * 0.1f
        outline.strokeWidth = sw
        val nub = w * 0.08f
        val r = h * 0.28f
        box.set(sw / 2, sw / 2, w - nub - sw, h - sw / 2)
        canvas.drawRoundRect(box, r, r, outline)
        // 배터리 꼭지
        fill.color = outline.color
        canvas.drawRoundRect(w - nub - sw / 2, h * 0.32f, w, h * 0.68f, nub / 2, nub / 2, fill)
        // 차오르는 부분
        val inset = sw * 1.6f
        val inner = RectF(box.left + inset, box.top + inset, box.right - inset, box.bottom - inset)
        inner.right = inner.left + inner.width() * level
        fill.color = color
        if (inner.width() > 0) canvas.drawRoundRect(inner, r * 0.6f, r * 0.6f, fill)
    }
}

/** 잠금 해제 표시: 자물쇠 고리가 들리며 열림 */
class LockView(ctx: Context) : View(ctx) {
    private var open = 0f             // 0 = 잠김, 1 = 열림
    private var anim: ValueAnimator? = null
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val shackle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    fun playOpen() {
        anim?.cancel()
        open = 0f
        invalidate()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            startDelay = 260
            interpolator = OvershootInterpolator(2.2f)
            addUpdateListener { open = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val s = minOf(w, h)
        val cx = w / 2
        val bodyW = s * 0.62f
        val bodyH = s * 0.46f
        val bodyTop = h / 2 - s * 0.02f
        canvas.drawRoundRect(cx - bodyW / 2, bodyTop, cx + bodyW / 2, bodyTop + bodyH, s * 0.1f, s * 0.1f, body)

        // 고리: 열리면 위로 살짝 들리고 오른쪽 다리가 빠지며 왼쪽 다리를 축으로 돎
        shackle.strokeWidth = s * 0.1f
        val sw = bodyW * 0.62f
        val left = cx - sw / 2
        val right = cx + sw / 2
        val lift = s * 0.1f * open
        val top = bodyTop - s * 0.34f - lift
        canvas.save()
        canvas.rotate(-28f * open, left, bodyTop - lift)
        path.reset()
        path.moveTo(left, bodyTop - lift)
        path.lineTo(left, top + sw / 2)
        path.arcTo(left, top, right, top + sw, 180f, 180f, false)
        path.lineTo(right, bodyTop - lift - s * 0.06f * open)
        canvas.drawPath(path, shackle)
        canvas.restore()
    }
}
