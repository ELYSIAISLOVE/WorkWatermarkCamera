package com.watermark.camera.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.watermark.camera.R
import com.watermark.camera.util.color
import com.watermark.camera.util.dimenF
import kotlin.math.exp
import kotlin.math.ln

/**
 * 音量条式变焦楔形控件：竖直方向，底端窄（小倍）顶端宽（大倍）。
 * 按住拖动改变 zoom；对外回调线性 ratio。
 *
 * R-04：颜色与尺寸全部走 tokens（colors.xml / dimens.xml），本类不含 dp/色值字面量；
 * 绘制期不新建对象（渐变、算式字符串均缓存），符合规范 §17 的绘制开销要求。
 */
class ZoomWedgeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** 当前倍率（绝对） */
    var zoomRatio: Float = 1f
        set(value) {
            field = value.coerceIn(minZoom, maxZoom)
            invalidate()
        }

    var minZoom: Float = 1f
        set(value) {
            field = value.coerceAtLeast(MIN_ZOOM_FLOOR)
            invalidate()
        }

    var maxZoom: Float = 10f
        set(value) {
            field = value.coerceAtLeast(minZoom + MIN_ZOOM_SPAN)
            invalidate()
        }

    /** 拖动/变化回调 */
    var onZoomChanged: ((Float) -> Unit)? = null

    private val padPx = context.dimenF(R.dimen.zoom_wedge_pad)
    private val thumbGapPx = context.dimenF(R.dimen.zoom_wedge_thumb_gap)
    private val thumbDotPx = context.dimenF(R.dimen.zoom_wedge_thumb_dot)
    private val textSizePx = context.dimenF(R.dimen.zoom_wedge_text)
    private val textBaselinePx = context.dimenF(R.dimen.zoom_wedge_text_baseline)

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.color(R.color.zoom_wedge_track)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dimenF(R.dimen.zoom_wedge_stroke)
        color = context.color(R.color.zoom_wedge_stroke)
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.color(R.color.zoom_wedge_thumb)
        strokeWidth = context.dimenF(R.dimen.zoom_wedge_thumb_stroke)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.color(R.color.zoom_wedge_thumb)
        textAlign = Paint.Align.CENTER
        textSize = textSizePx
        isFakeBoldText = true
    }

    private val wedgePath = Path()

    /** 渐变只在高度变化时重建（onDraw 里不分配对象）。 */
    private var fillGradient: LinearGradient? = null
    private var fillGradientHeight = 0f

    /** 倍率文字缓存：倍率没变就不重新格式化。 */
    private var labelZoom = Float.NaN
    private var label = ""

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 2f || h < 2f) return

        // 楔形：顶部宽、底部窄（像音量格子倒过来：上=放大）
        val topHalf = w * TOP_HALF_RATIO
        val botHalf = w * BOTTOM_HALF_RATIO
        val pad = padPx
        wedgePath.reset()
        wedgePath.moveTo(w / 2f - botHalf, h - pad)
        wedgePath.lineTo(w / 2f + botHalf, h - pad)
        wedgePath.lineTo(w / 2f + topHalf, pad)
        wedgePath.lineTo(w / 2f - topHalf, pad)
        wedgePath.close()

        canvas.drawPath(wedgePath, trackPaint)

        // 填充到当前 zoom 高度（从底向上）
        val t = zoomToT(zoomRatio)
        val yThumb = h - pad - t * (h - 2f * pad)
        fillPaint.shader = gradientFor(h)
        canvas.save()
        canvas.clipPath(wedgePath)
        canvas.drawRect(0f, yThumb, w, h, fillPaint)
        fillPaint.shader = null
        canvas.restore()

        canvas.drawPath(wedgePath, strokePaint)

        // 拇指横线
        val half = botHalf + t * (topHalf - botHalf)
        canvas.drawLine(
            w / 2f - half - thumbGapPx, yThumb,
            w / 2f + half + thumbGapPx, yThumb, thumbPaint
        )
        canvas.drawCircle(w / 2f, yThumb, thumbDotPx, thumbPaint)

        // 倍率文字
        canvas.drawText(labelFor(zoomRatio), w / 2f, pad + textBaselinePx, textPaint)
    }

    private fun gradientFor(h: Float): LinearGradient {
        val cached = fillGradient
        if (cached != null && fillGradientHeight == h) return cached
        val created = LinearGradient(
            0f, h, 0f, 0f,
            intArrayOf(
                context.color(R.color.zoom_wedge_fill_low),
                context.color(R.color.zoom_wedge_fill_mid),
                context.color(R.color.zoom_wedge_fill_high)
            ),
            floatArrayOf(0f, FILL_MID_STOP, 1f),
            Shader.TileMode.CLAMP
        )
        fillGradient = created
        fillGradientHeight = h
        return created
    }

    private fun labelFor(zoom: Float): String {
        if (zoom != labelZoom) {
            labelZoom = zoom
            label = String.format("%.1fx", zoom)
        }
        return label
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fillGradient = null
        fillGradientHeight = 0f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val h = height.toFloat()
                val t = ((h - padPx - event.y) / (h - 2f * padPx)).coerceIn(0f, 1f)
                val z = tToZoom(t)
                zoomRatio = z
                onZoomChanged?.invoke(z)
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** 无障碍：TalkBack 的“点击”动作走标准 performClick 通道（规范 A-07）。 */
    override fun performClick(): Boolean = super.performClick()

    /** 0..1 → zoom，对数映射更符合变焦手感 */
    private fun tToZoom(t: Float): Float {
        val a = ln(minZoom.toDouble())
        val b = ln(maxZoom.toDouble())
        return exp(a + t.coerceIn(0f, 1f) * (b - a)).toFloat()
    }

    private fun zoomToT(z: Float): Float {
        val a = ln(minZoom.toDouble())
        val b = ln(maxZoom.toDouble())
        if (b <= a) return 0f
        return ((ln(z.toDouble().coerceIn(minZoom.toDouble(), maxZoom.toDouble())) - a) / (b - a))
            .toFloat()
            .coerceIn(0f, 1f)
    }

    private companion object {
        /** 几何比例（非 dp/sp，属形状参数）。 */
        const val TOP_HALF_RATIO = 0.48f
        const val BOTTOM_HALF_RATIO = 0.16f
        const val FILL_MID_STOP = 0.55f

        /** 倍率范围下限与最小跨度，避免退化成 0 区间。 */
        const val MIN_ZOOM_FLOOR = 0.5f
        const val MIN_ZOOM_SPAN = 0.1f
    }
}
