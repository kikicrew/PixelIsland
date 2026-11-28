package com.my.island

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** 떨어진 작은 원 테두리에 진행률을 그리는 링 */
class RingView(ctx: Context) : View(ctx) {

    /** 0~100, -1이면 그리지 않음 */
    var progress: Int = -1
        set(v) { field = v; invalidate() }

    var color: Int = Color.WHITE
        set(v) { field = v; fg.color = v; invalidate() }

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#33FFFFFF")
    }
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val box = RectF()

    override fun onDraw(canvas: Canvas) {
        if (progress < 0) return
        val sw = width * 0.08f
        track.strokeWidth = sw
        fg.strokeWidth = sw
        box.set(sw, sw, width - sw, height - sw)
        canvas.drawArc(box, 0f, 360f, false, track)
        canvas.drawArc(box, -90f, 360f * progress / 100f, false, fg)
    }
}
