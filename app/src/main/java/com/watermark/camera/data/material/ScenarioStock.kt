package com.watermark.camera.data.material

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.roundToInt

/** Shared material and default titles for matching photo stamps and collage stationery. */
internal enum class ScenarioStock(
    val label: String, val title: String, val description: String,
    val paper: Int, val ink: Int, val accent: Int,
) {
    PROPERTY("物业", "物业巡查记录", "暖白细麻布 · 深青时间栏", 0xFFF1E8D7.toInt(), 0xFF18454C.toInt(), 0xFF28545B.toInt()),
    INSPECTION("巡检", "设备巡检记录", "浅绿方格纸 · 墨绿分隔线", 0xFFE8EFDC.toInt(), 0xFF21482E.toInt(), 0xFF3A6745.toInt()),
    ENGINEERING("工程", "工程进度记录", "蓝图网格 · 白色定位标", 0xFF235477.toInt(), 0xFFF7FBFF.toInt(), 0xFFDCECF2.toInt()),
    CHECK_IN("打卡", "到岗打卡记录", "米色工时卡 · 砖红日期签", 0xFFF5E8CF.toInt(), 0xFF613521.toInt(), 0xFF975038.toInt()),
    EVIDENCE("取证", "现场记录", "浅灰档案纸 · 钴蓝细线", 0xFFE6E8EC.toInt(), 0xFF163B76.toInt(), 0xFF26558A.toInt());

    val isDark: Boolean get() = this == ENGINEERING

    // One tiny shared texture per used stock. Only its lightweight shader is per draw.
    private val tile: Bitmap by lazy {
        val size = 48
        fun pixel(x: Int, y: Int): Int {
            val hash = (x * 374761393 + y * 668265263).let { (it xor (it ushr 13)) * 1274126177 }
            val grain = ((hash xor (hash ushr 16)) and 15) - 8
            val delta = when (this) {
                PROPERTY -> grain / 4 + (if (x % 3 == 0) -8 else 3) + (if (y % 3 == 0) -6 else 2)
                INSPECTION -> grain / 6 + if (x % 12 == 0 || y % 12 == 0) -12 else 0
                ENGINEERING -> grain / 4 + when {
                    x == 0 || y == 0 -> 22
                    x % 12 == 0 || y % 12 == 0 -> 12
                    else -> 0
                }
                CHECK_IN -> (grain * 3) / 5
                EVIDENCE -> grain
            }
            fun ch(shift: Int) = ((paper ushr shift and 255) + delta).coerceIn(0, 255)
            return (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        Bitmap.createBitmap(IntArray(size * size) { i -> pixel(i % size, i / size) },
            size, size, Bitmap.Config.ARGB_8888)
    }

    /** Draw below text and photos: a collage photo is never clipped by this stationery. */
    fun draw(
        canvas: Canvas, paint: Paint, bounds: RectF, unit: Float, radius: Float, opacity: Float,
        stampBandBottom: Float? = null, detailBoundary: Float? = null,
    ) {
        if (bounds.isEmpty || unit <= 0f) return
        val u = unit
        val x = bounds.left
        val y = bounds.top
        val right = bounds.right
        val bottom = bounds.bottom
        val alpha = (opacity.coerceIn(0f, 1f) * 255).roundToInt()
        val old = canvas.save()
        try {
            canvas.clipPath(Path().apply { addRoundRect(bounds, radius, radius, Path.Direction.CW) })
            paint.style = Paint.Style.FILL
            paint.color = paper
            paint.alpha = alpha
            paint.shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
                val scale = (u / 14.4f).coerceAtLeast(.2f)
                setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(x, y) })
            }
            canvas.drawRect(bounds, paint)
            paint.shader = null
            fun color(value: Int, strength: Float = 1f) {
                paint.color = value
                paint.alpha = (alpha * strength).roundToInt().coerceIn(0, 255)
            }
            fun rule(y1: Float, l: Float, r: Float, shade: Int = accent) {
                color(shade, .82f)
                paint.strokeWidth = (u * .042f).coerceAtLeast(.65f)
                canvas.drawLine(l, y1, r, y1, paint)
            }
            fun outline(inset: Float, shade: Int, rounded: Float) {
                if (bounds.width() <= inset * 2 || bounds.height() <= inset * 2) return
                color(shade, .78f)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = (u * .045f).coerceAtLeast(.65f)
                canvas.drawRoundRect(x + inset, y + inset, right - inset, bottom - inset, rounded, rounded, paint)
                paint.style = Paint.Style.FILL
            }
            when (this) {
                PROPERTY -> {
                    if (stampBandBottom == null) outline(u * .34f, accent, u * .37f)
                    else {
                        color(accent)
                        canvas.drawRect(x, y, right, stampBandBottom.coerceAtMost(bottom), paint)
                    }
                }
                INSPECTION -> {
                    outline(u * .23f, accent, if (stampBandBottom == null) 0f else u * .4f)
                    if (detailBoundary != null) rule(detailBoundary, x + u * .65f, right - u * .65f)
                }
                ENGINEERING -> {
                    val inset = u * .38f
                    color(accent, .9f)
                    paint.strokeWidth = (u * .046f).coerceAtLeast(.72f)
                    for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) {
                        val px = if (sx == 1) x + inset else right - inset
                        val py = if (sy == 1) y + inset else bottom - inset
                        canvas.drawLine(px - u * .15f * sx, py, px + u * .42f * sx, py, paint)
                        canvas.drawLine(px, py - u * .15f * sy, px, py + u * .42f * sy, paint)
                    }
                    if (detailBoundary != null) rule(detailBoundary, x + u * .66f, right - u * .66f)
                }
                CHECK_IN -> {
                    color(accent, .81f)
                    var px = x + u * .58f
                    while (px < right - u * .4f) {
                        if (stampBandBottom == null) canvas.drawCircle(px, y + u * .24f, u * .044f, paint)
                        canvas.drawCircle(px, bottom - u * .25f, u * .044f, paint)
                        px += u * .52f
                    }
                    if (detailBoundary != null) rule(detailBoundary, x + u * .64f, right - u * .64f)
                }
                EVIDENCE -> {
                    rule(y + u * .31f, x + u * .68f, right - u * .68f, 0xFF637080.toInt())
                    if (detailBoundary != null) rule(detailBoundary, x + u * .67f, right - u * .67f)
                }
            }
        } finally {
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.alpha = 255
            canvas.restoreToCount(old)
        }
    }
}
