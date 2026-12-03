package com.watermark.camera.ui.collage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.watermark.camera.R
import com.watermark.camera.data.collage.CollageTemplate
import kotlin.math.min

/**
 * 拼图实时预览（规范 §8.2）：按模板绘制选中的照片，间距与圆角实时生效。
 * 仅用于界面预览，最终成片仍由 CollageEngine 生成。
 */
class CollagePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var bitmaps: List<Bitmap?> = emptyList()
    private var template: CollageTemplate = CollageTemplate.Grid4
    private var spacingPx: Int = 0
    private var cornerRadiusPx: Float = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }

    /** 复用同一批 Rect，避免 onDraw 期间分配对象（规范 §17）。 */
    private val contentRect = RectF()
    private val cellRect = RectF()
    private val clipPath = Path()
    private val srcRect = Rect()
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface_variant)
    }

    /** 源图按顺序；null 表示该格为空。 */
    fun setBitmaps(list: List<Bitmap?>) {
        bitmaps = list
        invalidate()
    }

    fun setStyle(template: CollageTemplate, spacingPx: Int, cornerRadiusPx: Float) {
        this.template = template
        this.spacingPx = spacingPx.coerceAtLeast(0)
        this.cornerRadiusPx = cornerRadiusPx.coerceAtLeast(0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.drawRect(0f, 0f, w, h, backgroundPaint)
        if (bitmaps.isEmpty()) return

        val gap = spacingPx.toFloat()
        val padding = gap / 2f
        val content = contentRect.apply { set(padding, padding, w - padding, h - padding) }
        when (template) {
            CollageTemplate.Grid2 -> drawGrid(canvas, content, 1, 2, gap)
            CollageTemplate.Grid4 -> drawGrid(canvas, content, 2, 2, gap)
            CollageTemplate.Grid9 -> drawGrid(canvas, content, 3, 3, gap)
            CollageTemplate.VerticalLong -> drawVertical(canvas, content, gap)
        }
    }

    private fun drawGrid(canvas: Canvas, area: RectF, rows: Int, cols: Int, gap: Float) {
        val cellW = (area.width() - gap * (cols - 1)) / cols
        val cellH = (area.height() - gap * (rows - 1)) / rows
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val index = r * cols + c
                val left = area.left + c * (cellW + gap)
                val top = area.top + r * (cellH + gap)
                drawCell(
                    canvas,
                    bitmaps.getOrNull(index),
                    cellRect.apply { set(left, top, left + cellW, top + cellH) }
                )
            }
        }
    }

    private fun drawVertical(canvas: Canvas, area: RectF, gap: Float) {
        val count = bitmaps.size.coerceAtLeast(1)
        val baseH = (area.width() * 3f / 4f)
        val total = baseH * count + gap * (count - 1)
        val scale = min(1f, area.height() / total)
        val cellH = baseH * scale
        var top = area.top
        for (i in 0 until count) {
            drawCell(
                canvas,
                bitmaps.getOrNull(i),
                cellRect.apply { set(area.left, top, area.right, top + cellH) }
            )
            top += cellH + gap * scale
        }
    }

    private fun drawCell(canvas: Canvas, bitmap: Bitmap?, rect: RectF) {
        if (rect.width() <= 0f || rect.height() <= 0f) return
        canvas.save()
        if (cornerRadiusPx > 0f) {
            clipPath.reset()
            clipPath.addRoundRect(rect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
            canvas.clipPath(clipPath)
        }
        if (bitmap == null) {
            canvas.drawRect(rect, backgroundPaint)
        } else {
            centerCrop(bitmap, rect)
            canvas.drawBitmap(bitmap, srcRect, rect, paint)
        }
        canvas.restore()
    }

    /** 把 bitmap 的居中裁剪源矩形写入复用字段 [srcRect]。 */
    private fun centerCrop(bitmap: Bitmap, dst: RectF) {
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val scale = maxOf(dst.width() / bw, dst.height() / bh)
        val w = bw * scale
        val h = bh * scale
        val left = (w - dst.width()) / 2f / scale
        val top = (h - dst.height()) / 2f / scale
        srcRect.set(
            left.toInt().coerceIn(0, (bw - 1).toInt()),
            top.toInt().coerceIn(0, (bh - 1).toInt()),
            (left + dst.width() / scale).toInt().coerceIn(1, bw.toInt()),
            (top + dst.height() / scale).toInt().coerceIn(1, bh.toInt())
        )
    }
}
