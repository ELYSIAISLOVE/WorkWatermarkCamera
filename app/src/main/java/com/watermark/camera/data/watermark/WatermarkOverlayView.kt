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
            if (field == value) return
            val previous = field
            field = value
            if (previous.template.activeDesign() != value.template.activeDesign() && lastMetrics != null) {
                animateDesign()
            }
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

    private val renderer = WatermarkRenderer(context)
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
    private var designAnimator: ValueAnimator? = null
    private var designAlpha = 255

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val snapRadiusPx = context.dimenF(R.dimen.snap_radius)
    private val dragScale = context.percentRes(R.integer.card_drag_scale_percent)

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dimenF(R.dimen.divider)
        color = ContextCompat.getColor(context, R.color.overlay_on_50)
    }

    /** 拖动时的描边矩形，复用避免 onDraw 分配（规范 §17）。 */
    private val outlineRect = RectF()

    private fun currentPlane(): WatermarkGeometry.Plane = renderer.orientationPlane(
        width.toFloat(), height.toFloat(), watermarkConfig, deviceOrientation,
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val plane = currentPlane()
        val orient = deviceOrientation
        // Resolve hit geometry in the same upright plane used by the burn-in renderer.
        val metrics = renderer.measure(
            areaWidth = plane.logicalWidth,
            areaHeight = plane.logicalHeight,
            config = watermarkConfig,
            locationText = locationText,
            timeMs = timeMs,
            timeBadge = timeBadge,
        )
        lastMetrics = metrics
        val screen = metrics?.let { plane.screenBounds(it.bounds) }
        // Preview-only handoff. Only this card's rectangle gets a temporary layer;
        // the camera surface and export renderer don't animate or allocate a full frame.
        if (screen != null) {
            val checkpoint = canvas.save()
            if (pressScale != 1f) {
                canvas.scale(pressScale, pressScale, screen.centerX, screen.centerY)
            }
            if (designAlpha < 255) {
                val extra = 4f * resources.displayMetrics.density
                canvas.saveLayerAlpha(screen.left - extra, screen.top - extra,
                    screen.left + screen.width + extra, screen.top + screen.height + extra, designAlpha)
            }
            renderer.draw(canvas, width.toFloat(), height.toFloat(), watermarkConfig, locationText,
                orient, timeMs, timeBadge, previewMode = true)
            canvas.restoreToCount(checkpoint)
        } else {
            renderer.draw(canvas, width.toFloat(), height.toFloat(), watermarkConfig, locationText,
                orient, timeMs, timeBadge, previewMode = true)
        }

        if (dragging && screen != null) {
            val halfW = screen.width / 2f * pressScale
            val halfH = screen.height / 2f * pressScale
            outlineRect.set(screen.centerX - halfW, screen.centerY - halfH,
                screen.centerX + halfW, screen.centerY + halfH)
            val radius = metrics.radius * pressScale
            canvas.drawRoundRect(outlineRect, radius, radius, outlinePaint)
        }
    }

    // 吸附只处理触感和位置，不再在取景区绘制九个定位点。
    private fun snapPositions(edge: Float, travel: WatermarkGeometry.Point): List<Pair<Float, Float>> {
        val xs = floatArrayOf(edge, edge + travel.x / 2f, edge + travel.x)
        val ys = floatArrayOf(edge, edge + travel.y / 2f, edge + travel.y)
        val list = ArrayList<Pair<Float, Float>>(9)
        for (x in xs) for (y in ys) list.add(x to y)
        return list
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val m = lastMetrics ?: return false
        val plane = currentPlane()
        val point = plane.screenToLogical(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!m.bounds.contains(point.x, point.y)) return false
                dragging = true
                moved = false
                snappedIndex = -1
                downX = event.x
                downY = event.y
                grabDx = point.x - m.left
                grabDy = point.y - m.top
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

                val edge = WatermarkGeometry.edge(plane.logicalWidth, plane.logicalHeight)
                val travel = WatermarkGeometry.ranges(plane.logicalWidth, plane.logicalHeight, m.width, m.height)
                var left = (point.x - grabDx).coerceIn(edge, edge + travel.x)
                var top = (point.y - grabDy).coerceIn(edge, edge + travel.y)

                // Snap against the same coordinates that compose the photo (no separate dp margin).
                val positions = snapPositions(edge, travel)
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

                val nx = ((left - edge) / travel.x.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val ny = ((top - edge) / travel.y.coerceAtLeast(1f)).coerceIn(0f, 1f)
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

    private fun animateDesign() {
        val durationMs = Motion.duration(context, R.integer.motion_short)
        if (durationMs <= 0L || !isAttachedToWindow || dragging) {
            designAnimator?.cancel()
            designAlpha = 255
            return
        }
        val start = if (designAnimator?.isRunning == true) designAlpha else 207
        designAnimator?.cancel()
        designAnimator = ValueAnimator.ofInt(start, 255).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                designAlpha = it.animatedValue as Int
                invalidate()
            }
            start()
        }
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
        designAnimator?.cancel()
        designAlpha = 255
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
