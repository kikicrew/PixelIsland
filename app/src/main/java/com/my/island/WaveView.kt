package com.my.island

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/** 음악 재생 중 움직이는 막대 파형 (아이폰 작은 섬 오른쪽) */
class WaveView(ctx: Context) : View(ctx) {

    var color: Int = Color.WHITE
        set(v) { field = v; paint.color = v; invalidate() }

    var playing = false
        set(v) { field = v; invalidate() }

    private val bars = 5
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val step = w / bars
        paint.strokeWidth = step * 0.55f
        val t = SystemClock.uptimeMillis() / 1000.0
        for (i in 0 until bars) {
            val amp = if (playing) 0.3f + 0.7f * abs(sin(t * (2.6 + i * 0.55) + i * 1.7)).toFloat() else 0.22f
            val bh = (h - paint.strokeWidth) * amp
            val x = step * i + step / 2
            canvas.drawLine(x, h / 2 - bh / 2, x, h / 2 + bh / 2, paint)
        }
        // 초당 약 15번만 다시 그림 (눈으로는 차이 없음). 화면이 꺼져 있으면 멈춤
        val screenOn = display?.state != android.view.Display.STATE_OFF
        if (playing && screenOn && isShown && alpha > 0f) postInvalidateDelayed(66)
    }
}
