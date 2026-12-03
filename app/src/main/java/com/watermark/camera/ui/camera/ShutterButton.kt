package com.watermark.camera.ui.camera

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import com.watermark.camera.R
import com.watermark.camera.util.Motion
import com.watermark.camera.util.dimenF
import com.watermark.camera.util.dimenPx

/**
 * 拍照键（规范 §4.12 / §20.1）。
 *
 * 热区 88dp（平板 104dp）；外环直径 72dp、4dp 描边；间隙 4dp；内圆 56dp。
 * 按下内圆缩到 0.88（80ms），松手 150ms 回弹，overshoot ≤ 1.2；外环不动。
 * 手指在热区内抬起时触发拍照，滑出取消。
 */
class ShutterButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dimenF(R.dimen.shutter_ring_stroke)
    }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** 内圆缩放（仅内圆变化，外环固定）。 */
    private var innerScale = 1f
        set(value) {
            field = value
            invalidate()
        }

    /** 队列满时内圆变禁用色并阻止继续拍照。 */
    var queueFull: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private var animator: ValueAnimator? = null
    private var downInside = false

    private val touchSizePx = context.dimenPx(R.dimen.shutter_touch).toFloat()
    private val ringSizePx = context.dimenF(R.dimen.shutter_ring)
    private val innerSizePx = context.dimenF(R.dimen.shutter_inner)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = context.dimenPx(R.dimen.shutter_touch)
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val ringRadius = ringSizePx / 2f - ringPaint.strokeWidth / 2f
        val innerRadius = innerSizePx / 2f * innerScale

        val ink = ContextCompat.getColor(context, R.color.on_surface)
        val disabled = ContextCompat.getColor(context, R.color.on_surface_dis)

        ringPaint.color = if (isEnabled && !queueFull) ink else disabled
        innerPaint.color = if (isEnabled && !queueFull) ink else disabled

        canvas.drawCircle(cx, cy, ringRadius, ringPaint)
        canvas.drawCircle(cx, cy, innerRadius, innerPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || queueFull) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downInside = true
                animateInner(INNER_PRESSED, Motion.instant(context), overshoot = false)
                isPressed = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val inside = event.x >= 0 && event.x <= width && event.y >= 0 && event.y <= height
                if (!inside) downInside = false
                return true
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false
                animateInner(INNER_NORMAL, Motion.short(context), overshoot = true)
                if (downInside) performClick()
                downInside = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                downInside = false
                animateInner(INNER_NORMAL, Motion.short(context), overshoot = true)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        if (!isEnabled || queueFull) return false
        return super.performClick()
    }

    private fun animateInner(target: Float, duration: Long, overshoot: Boolean) {
        animator?.cancel()
        if (duration <= 0L) {
            innerScale = target
            return
        }
        animator = ValueAnimator.ofFloat(innerScale, target).apply {
            this.duration = duration
            interpolator = if (overshoot) OvershootInterpolator(1.1f) else DecelerateInterpolator()
            addUpdateListener { innerScale = it.animatedValue as Float }
            start()
        }
    }

    companion object {
        private const val INNER_PRESSED = 0.88f
        private const val INNER_NORMAL = 1f
    }
}