package com.my.island

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.OvershootInterpolator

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
