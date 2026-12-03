package com.watermark.camera.ui.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.watermark.camera.R
import com.watermark.camera.util.dimenF
import com.watermark.camera.util.dimenPx
import java.util.Locale

/**
 * 曝光滑杆（规范 §4.7）：竖条，长 120dp，顶部太阳图标，拖动时实时更新 EV 数值。
 * 对焦框出现时显示，对焦框消失时同时消失。
 */
class ExposureBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onExposureChanged: ((Float) -> Unit)? = null

    /** EV 范围 -2.0 ~ +2.0。 */
    var evValue: Float = 0f
        set(value) {
            field = value.coerceIn(MIN_EV, MAX_EV)
            invalidate()
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.overlay_on_50)
        strokeWidth = context.dimenF(R.dimen.focus_stroke)
        strokeCap = Paint.Cap.ROUND
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.overlay_on)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.overlay_on)
        style = Paint.Style.STROKE
        strokeWidth = context.dimenF(R.dimen.focus_stroke)
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.overlay_on)
        textAlign = Paint.Align.CENTER
        textSize = context.dimenF(R.dimen.overlay_label_text)
    }

    private val padding = context.dimenF(R.dimen.space_2)
    private val iconRadius = context.dimenF(R.dimen.space_2)
    private val thumbRadius = context.dimenF(R.dimen.space_1)

    private var labelEv = Float.NaN
    private var label = ""

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            context.dimenPx(R.dimen.exposure_slider_width),
            context.dimenPx(R.dimen.exposure_slider_length)
        )
    }

    private fun trackTop(): Float = padding + iconRadius * 2f + padding
    private fun trackBottom(): Float = height - textPaint.textSize - padding * 2f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f

        // 太阳图标
        val sunCy = padding + iconRadius
        canvas.drawCircle(cx, sunCy, iconRadius * 0.55f, iconPaint)
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val r1 = iconRadius * 0.95f
            val r2 = iconRadius * 1.35f
            canvas.drawLine(
                cx + (Math.cos(angle) * r1).toFloat(),
                sunCy + (Math.sin(angle) * r1).toFloat(),
                cx + (Math.cos(angle) * r2).toFloat(),
                sunCy + (Math.sin(angle) * r2).toFloat(),
                iconPaint
            )
        }

        val top = trackTop()
        val bottom = trackBottom()
        canvas.drawLine(cx, top, cx, bottom, trackPaint)

        val ratio = (MAX_EV - evValue) / (MAX_EV - MIN_EV)
        val thumbY = top + (bottom - top) * ratio
        canvas.drawCircle(cx, thumbY, thumbRadius, thumbPaint)

        canvas.drawText(labelFor(evValue), cx, height - padding, textPaint)
    }

    /** 绘制期不新建字符串：EV 未变则复用上次结果（规范 §17）。 */
    private fun labelFor(ev: Float): String {
        if (ev != labelEv) {
            labelEv = ev
            label = String.format(Locale.US, "EV %+.1f", ev)
        }
        return label
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val top = trackTop()
                val bottom = trackBottom()
                val ratio = ((event.y - top) / (bottom - top)).coerceIn(0f, 1f)
                evValue = MAX_EV - ratio * (MAX_EV - MIN_EV)
                onExposureChanged?.invoke(evValue)
                return true
            }
            MotionEvent.ACTION_UP -> {
                // 无障碍：TalkBack 的点击动作走标准通道（规范 A-07）
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> return true
        }
        return super.onTouchEvent(event)
    }

    companion object {
        private const val MIN_EV = -2f
        private const val MAX_EV = 2f
    }
}
