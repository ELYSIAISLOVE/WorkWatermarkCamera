package com.watermark.camera.data.watermark

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.watermark.camera.R
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.util.Haptics
import com.watermark.camera.util.Motion
import com.watermark.camera.util.OrientationHelper
import com.watermark.camera.util.dimenF
import com.watermark.camera.util.dimenPx
import com.watermark.camera.util.percentRes
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 实时水印卡片（规范 §4.5）。
 *
 * 与成片共用 [WatermarkRenderer]：位置、比例、字号所见即所得。
 * 拖动：按住轻微放大 1.03、边缘白 40% 描边；九宫格 9 个吸附点，进入 16dp 内吸附并触感；
 * 松手回弹；单击打开水印面板。拖动位置以归一化坐标保存。
 */
class WatermarkOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var watermarkConfig: WatermarkConfig = WatermarkConfig()
        set(value) {
            field = value
            invalidate()
        }

    var locationText: String = ""
        set(value) {
            field = value
            invalidate()
        }

    var deviceOrientation: OrientationHelper.DeviceOrientation =
        OrientationHelper.DeviceOrientation.PORTRAIT
        set(value) {
            field = value
            invalidate()
        }

    /** 时间来源徽标：可信时间 / 离线推算 / 设备时间。 */
    var timeBadge: String = ""
        set(value) {
            field = value
            invalidate()
        }

    /** 与成片一致的时间（可信时间在按下快门时冻结）。 */
    var timeMs: Long = System.currentTimeMillis()
        set(value) {
            field = value
            invalidate()
        }

    var onDragPosition: ((nx: Float, ny: Float, slot: WatermarkPosition) -> Unit)? = null
    var onPositionChanged: ((WatermarkPosition) -> Unit)? = null
    var onCardClick: (() -> Unit)? = null

    private val renderer = WatermarkRenderer()
    private var lastMetrics: WatermarkRenderer.CardMetrics? = null
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (isAttachedToWindow && visibility == VISIBLE_STATE) invalidate()
            handler.postDelayed(this, context.resources.getInteger(R.integer.watermark_tick).toLong())
        }
    }

    private var dragging = false
    private var moved = false
    private var grabDx = 0f
    private var grabDy = 0f
    private var downX = 0f
    private var downY = 0f
    private var snappedIndex = -1
    private var pressScale = 1f
    private var scaleAnimator: ValueAnimator? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val edgePx = context.dimenF(R.dimen.watermark_edge_margin)
    private val snapRadiusPx = context.dimenF(R.dimen.snap_radius)
    private val dragScale = context.percentRes(R.integer.card_drag_scale_percent)

    private val dotRadius = context.dimenF(R.dimen.snap_dot) / 2f
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.overlay_on_50)
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dimenF(R.dimen.divider)
        color = ContextCompat.getColor(context, R.color.overlay_on_50)
    }

    /** 拖动时的描边矩形，复用避免 onDraw 分配（规范 §17）。 */
    private val outlineRect = RectF()

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val orient = if (watermarkConfig.useGyroscope) deviceOrientation
        else OrientationHelper.DeviceOrientation.PORTRAIT
        // Measure the same gravity-resolved configuration that Renderer.draw
        // will use.  This keeps the hit rectangle and snap outline aligned
        // when a persisted right/top anchor is remapped for the current
        // orientation.
        val effectiveConfig = renderer.applyGravityEdge(watermarkConfig, orient)

        // 先量出卡片位置，再围绕卡片中心做拖动放大，避免整块画面跳动
        val metrics = renderer.measure(
            areaWidth = width.toFloat(),
            areaHeight = height.toFloat(),
            config = effectiveConfig,
            locationText = locationText,
            timeMs = timeMs,
            timeBadge = timeBadge,
            previewMode = true
        )
        lastMetrics = metrics

        if (metrics != null && pressScale != 1f) {
            val cx = metrics.left + metrics.width / 2f
            val cy = metrics.top + metrics.height / 2f
            canvas.save()
            canvas.scale(pressScale, pressScale, cx, cy)
            renderer.draw(
                canvas, width.toFloat(), height.toFloat(), watermarkConfig, locationText,
                orient, timeMs, timeBadge, previewMode = true
            )
            canvas.restore()
        } else {
            renderer.draw(
                canvas, width.toFloat(), height.toFloat(), watermarkConfig, locationText,
                orient, timeMs, timeBadge, previewMode = true
            )
        }

        if (dragging && metrics != null) {
            drawSnapGuides(canvas, metrics)
            val cx = metrics.left + metrics.width / 2f
            val cy = metrics.top + metrics.height / 2f
            val halfW = metrics.width / 2f * pressScale
            val halfH = metrics.height / 2f * pressScale
            outlineRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            canvas.drawRoundRect(outlineRect, metrics.radius, metrics.radius, outlinePaint)
        }
    }

    /** 拖动中显示 3×3 共 9 个吸附点（规范 §4.5）。 */
    private fun drawSnapGuides(canvas: Canvas, metrics: WatermarkRenderer.CardMetrics) {
        val positions = snapPositions(width.toFloat(), height.toFloat(), metrics.width, metrics.height)
        for (p in positions) {
            canvas.drawCircle(p.first, p.second, dotRadius, dotPaint)
        }
    }

    private fun snapPositions(w: Float, h: Float, cardW: Float, cardH: Float): List<Pair<Float, Float>> {
        val xs = floatArrayOf(edgePx, (w - cardW) / 2f, w - cardW - edgePx)
        val ys = floatArrayOf(edgePx, (h - cardH) / 2f, h - cardH - edgePx)
        val list = ArrayList<Pair<Float, Float>>(9)
        for (x in xs) for (y in ys) list.add(x to y)
        return list
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val m = lastMetrics ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val inside = event.x >= m.left && event.x <= m.left + m.width &&
                    event.y >= m.top && event.y <= m.top + m.height
                if (!inside) return false
                dragging = true
                moved = false
                snappedIndex = -1
                downX = event.x
                downY = event.y
                grabDx = event.x - m.left
                grabDy = event.y - m.top
                parent?.requestDisallowInterceptTouchEvent(true)
                animateScale(dragScale, Motion.duration(context, R.integer.motion_focus_pulse))
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                if (!moved && (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)) {
                    moved = true
                }
                if (!moved) return true

                val cardW = m.width
                val cardH = m.height
                val maxLeft = (width - cardW - edgePx).coerceAtLeast(edgePx)
                val maxTop = (height - cardH - edgePx).coerceAtLeast(edgePx)
                var left = (event.x - grabDx).coerceIn(edgePx, maxLeft)
                var top = (event.y - grabDy).coerceIn(edgePx, maxTop)

                // 吸附：进入吸附点 16dp 范围内吸附，只在进入时触发一次触感
                val positions = snapPositions(width.toFloat(), height.toFloat(), cardW, cardH)
                var bestIndex = -1
                var bestDist = Float.MAX_VALUE
                for ((i, p) in positions.withIndex()) {
                    val d = hypot(left - p.first, top - p.second)
                    if (d < bestDist) {
                        bestDist = d
                        bestIndex = i
                    }
                }
                if (bestDist <= snapRadiusPx) {
                    left = positions[bestIndex].first
                    top = positions[bestIndex].second
                    if (snappedIndex != bestIndex) {
                        snappedIndex = bestIndex
                        Haptics.clockTick(this)
                    }
                } else {
                    snappedIndex = -1
                }

                val rangeX = (width - cardW - edgePx * 2f).coerceAtLeast(1f)
                val rangeY = (height - cardH - edgePx * 2f).coerceAtLeast(1f)
                val nx = ((left - edgePx) / rangeX).coerceIn(0f, 1f)
                val ny = ((top - edgePx) / rangeY).coerceIn(0f, 1f)
                val slot = slotFor(nx, ny)
                watermarkConfig = watermarkConfig.copy(customX = nx, customY = ny, position = slot)
                onDragPosition?.invoke(nx, ny, slot)
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!dragging) return false
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                animateScale(1f, Motion.duration(context, R.integer.motion_short))
                if (!moved) {
                    performClick()
                } else {
                    onPositionChanged?.invoke(watermarkConfig.position)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                animateScale(1f, Motion.duration(context, R.integer.motion_short))
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        val handled = super.performClick()
        onCardClick?.invoke()
        return handled
    }

    private fun slotFor(nx: Float, ny: Float): WatermarkPosition = when {
        ny < 0.34f && nx < 0.34f -> WatermarkPosition.TOP_LEFT
        ny < 0.34f && nx > 0.66f -> WatermarkPosition.TOP_RIGHT
        ny > 0.66f && nx < 0.34f -> WatermarkPosition.BOTTOM_LEFT
        ny > 0.66f && nx > 0.66f -> WatermarkPosition.BOTTOM_RIGHT
        else -> WatermarkPosition.CENTER
    }

    private fun animateScale(target: Float, duration: Long) {
        scaleAnimator?.cancel()
        if (duration <= 0L) {
            pressScale = target
            invalidate()
            return
        }
        scaleAnimator = ValueAnimator.ofFloat(pressScale, target).apply {
            this.duration = duration
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                pressScale = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        scaleAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    fun captureSnapshot(): WatermarkSnapshot = WatermarkSnapshot(
        config = watermarkConfig,
        locationText = locationText,
        deviceOrientation = deviceOrientation,
        capturedAtMs = timeMs,
        timeBadge = timeBadge
    )

    fun updateLocation(location: String?) {
        locationText = location ?: ""
    }

    private companion object {
        const val VISIBLE_STATE = 0
    }
}
