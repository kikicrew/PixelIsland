package com.my.island

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build

/**
 * 구글 픽셀(Material You) 느낌을 내기 위한 글꼴·색.
 * - 글꼴: 픽셀 시스템 화면과 같은 Google Sans (없는 기기에서는 기본 글꼴)
 * - 색: 배경화면에서 뽑은 시스템 색(Android 12+). 바탕화면을 바꾸면 섬 색도 따라 바뀜
 */
object PixelStyle {

    private val base: Typeface by lazy {
        val gs = Typeface.create("google-sans-text", Typeface.NORMAL)
        if (gs == Typeface.DEFAULT) Typeface.create("sans-serif", Typeface.NORMAL) else gs
    }
    private val display: Typeface by lazy {
        val gs = Typeface.create("google-sans", Typeface.NORMAL)
        if (gs == Typeface.DEFAULT) Typeface.create("sans-serif", Typeface.NORMAL) else gs
    }

    /** 본문용 (weight 400 보통, 500 중간) */
    fun text(weight: Int = 400): Typeface = Typeface.create(base, weight, false)

    /** 큰 숫자·제목용 */
    fun display(weight: Int = 400): Typeface = Typeface.create(display, weight, false)

    private fun sys(ctx: Context, id: Int, fallback: String): Int =
        if (Build.VERSION.SDK_INT >= 31) ctx.getColor(id) else Color.parseColor(fallback)

    /** 주 강조색 (검은 섬 위에서 잘 보이는 밝은 톤) */
    fun accent(ctx: Context) = sys(ctx, android.R.color.system_accent1_200, "#A8C7FA")
    fun accent2(ctx: Context) = sys(ctx, android.R.color.system_accent2_200, "#BFC6DC")
    fun accent3(ctx: Context) = sys(ctx, android.R.color.system_accent3_200, "#DEBCDF")

    /** 진한 강조색 (재생 버튼 안 아이콘 등) */
    fun onAccent(ctx: Context) = sys(ctx, android.R.color.system_accent1_800, "#062E6F")

    /** 보조 글자색 */
    fun subtle(ctx: Context) = sys(ctx, android.R.color.system_neutral2_300, "#C4C6D0")
    fun faint(ctx: Context) = sys(ctx, android.R.color.system_neutral2_400, "#8E9099")

    /** 버튼 배경 (어두운 톤) */
    fun tonal(ctx: Context) = sys(ctx, android.R.color.system_neutral2_800, "#2E3036")

    // Material 3 고정 색
    val GREEN = Color.parseColor("#6DD58C")     // 충전·통화
    val ERROR = Color.parseColor("#F2B8B5")     // 배터리 부족
}
