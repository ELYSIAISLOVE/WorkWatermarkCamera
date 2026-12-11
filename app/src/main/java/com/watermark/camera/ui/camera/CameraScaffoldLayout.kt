package com.watermark.camera.ui.camera

import android.content.Context
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import com.watermark.camera.R
import com.watermark.camera.util.dimenPx

/**
 * 相机页容器（规范 §4.2 / §13.3 / §13.4）。
 *
 * 竖屏 / 横屏 / 平板共用一份布局，这里只负责按可用高度分三档摆放：
 * - 标准档 H ≥ 760：顶栏 = 状态栏 + 56，取景区 4:3，模板条 56，拍照行 96 + 导航栏；
 * - 紧凑档 680 ≤ H < 760：顶栏叠在取景区上方，模板条 48，拍照行 88；
 * - 矮屏档 H < 680：模板条浮在取景区底边内侧，拍照行 88。
 * 横屏（宽 > 高）改为右侧 104dp 控制栏 + 左侧 56dp 竖向模板列。
 *
 * 取景区始终按 4:3 等比缩放，绝不裁切取景。
 */
class CameraScaffoldLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ViewGroup(context, attrs, defStyleAttr) {

    enum class Tier { STANDARD, COMPACT, SHORT }

    /** 当前档位，供页面调整变焦芯片等叠层位置。 */
    var tier: Tier = Tier.STANDARD
        private set

    /** 是否横屏/大屏横向布局。 */
    var isLandscape: Boolean = false
        private set

    /** 模板条是否浮在取景区内。 */
    var stripFloating: Boolean = false
        private set

    /** 布局结果变化时回调（档位变化、方向变化）。 */
    var onScaffoldChanged: (() -> Unit)? = null

    /** 取景区在容器内的矩形，供水印默认位置与提示气泡定位。 */
    val viewfinderBounds = Rect()

    private var btnFlash: View? = null
    private var tvAspect: View? = null
    private var statusCapsule: View? = null
    private var btnSettings: View? = null
    private var viewfinder: View? = null
    private var templateStrip: View? = null
    private var thumbContainer: View? = null
    private var btnCapture: View? = null
    private var btnSwitchCamera: View? = null
    private var overlayLayer: View? = null

    private val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** 顶栏渐变只在高度/配色变化时重建，onDraw 不分配对象（规范 §17）。 */
    private var topGradient: LinearGradient? = null
    private var topGradientHeight = 0
    private var lastSignature: String = ""

    init {
        setWillNotDraw(false)
        clipChildren = true
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        btnFlash = findViewById(R.id.btnFlash)
        tvAspect = findViewById(R.id.tvAspect)
        statusCapsule = findViewById(R.id.statusCapsule)
        btnSettings = findViewById(R.id.btnSettings)
        viewfinder = findViewById(R.id.viewfinder)
        templateStrip = findViewById(R.id.templateStrip)
        thumbContainer = findViewById(R.id.thumbContainer)
        btnCapture = findViewById(R.id.btnCapture)
        btnSwitchCamera = findViewById(R.id.btnSwitchCamera)
        overlayLayer = findViewById(R.id.overlayLayer)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)

        val left = paddingLeft
        val top = paddingTop
        val right = width - paddingRight
        val bottom = height - paddingBottom
        val cw = (right - left).coerceAtLeast(1)
        val ch = (bottom - top).coerceAtLeast(1)
        val density = resources.displayMetrics.density
        val chDp = ch / density

        val newTier = when {
            chDp >= TIER_STANDARD_MIN_DP -> Tier.STANDARD
            chDp >= TIER_COMPACT_MIN_DP -> Tier.COMPACT
            else -> Tier.SHORT
        }
        val newLandscape = cw > ch
        val signature = "$width:$height:$newTier:$newLandscape"
        val changed = signature != lastSignature
        tier = newTier
        isLandscape = newLandscape
        stripFloating = !isLandscape && newTier == Tier.SHORT

        if (isLandscape) {
            layoutLandscape(left, top, right, bottom)
        } else {
            layoutPortrait(left, top, right, bottom)
        }
        overlayLayer?.let {
            val cw = width - paddingLeft - paddingRight
            val ch = height - paddingTop - paddingBottom
            measureExact(it, cw, ch)
            it.layout(paddingLeft, paddingTop, paddingLeft + cw, paddingTop + ch)
        }

        if (changed) {
            lastSignature = signature
            post { onScaffoldChanged?.invoke() }
        }
    }

    // region 竖屏

    private fun layoutPortrait(left: Int, top: Int, right: Int, bottom: Int) {
        val cw = right - left
        val ch = bottom - top
        val margin = context.dimenPx(R.dimen.page_margin)
        val topH = context.dimenPx(R.dimen.top_bar_height)
        val stripH = if (tier == Tier.COMPACT) {
            context.dimenPx(R.dimen.template_strip_compact)
        } else {
            context.dimenPx(R.dimen.template_strip_height)
        }
        val captureH = if (tier == Tier.STANDARD) {
            context.dimenPx(R.dimen.capture_row_height)
        } else {
            context.dimenPx(R.dimen.capture_row_compact)
        }

        var vfW = (cw - margin * 2).toFloat()
        var vfH = vfW * 4f / 3f

        val topRowY: Int
        val vfY: Int
        val stripY: Int
        val captureY = bottom - captureH

        when (tier) {
            Tier.STANDARD -> {
                val available = ch - topH - stripH - captureH
                if (vfH > available) {
                    vfH = available.coerceAtLeast(1).toFloat()
                    vfW = vfH * 3f / 4f
                }
                val gap = ((ch - topH - stripH - captureH - vfH) / 2f).coerceAtLeast(0f)
                topRowY = top
                vfY = (top + topH + gap).toInt()
                stripY = (vfY + vfH + gap).toInt()
            }
            Tier.COMPACT -> {
                val available = ch - stripH - captureH
                if (vfH > available) {
                    vfH = available.coerceAtLeast(1).toFloat()
                    vfW = vfH * 3f / 4f
                }
                val gap = ((available - vfH) / 2f).coerceAtLeast(0f)
                vfY = (top + gap).toInt()
                topRowY = vfY
                stripY = (vfY + vfH).toInt()
            }
            Tier.SHORT -> {
                val available = ch - captureH
                if (vfH > available) {
                    vfH = available.coerceAtLeast(1).toFloat()
                    vfW = vfH * 3f / 4f
                }
                vfY = (top + ((available - vfH) / 2f).coerceAtLeast(0f)).toInt()
                topRowY = vfY
                stripY = (vfY + vfH).toInt() - stripH
            }
        }

        val vfX = left + (cw - vfW.toInt()) / 2
        viewfinderBounds.set(vfX, vfY, vfX + vfW.toInt(), vfY + vfH.toInt())

        layoutViewfinder(vfX, vfY, vfW.toInt(), vfH.toInt())
        layoutStrip(left, stripY, cw, stripH)
        layoutCaptureRow(left, captureY, cw, captureH, top)
        layoutTopRow(left, right, topRowY, topH)
    }

    private fun layoutTopRow(left: Int, right: Int, rowY: Int, rowH: Int) {
        val touch = context.dimenPx(R.dimen.touch_target)
        val gap = context.dimenPx(R.dimen.space_1)
        val centerY = rowY + (rowH - touch) / 2

        val flash = btnFlash
        val aspect = tvAspect
        val settingsBtn = btnSettings
        val capsule = statusCapsule

        var cursor = left + gap
        flash?.let {
            measureExact(it, touch, touch)
            it.layout(cursor, centerY, cursor + touch, centerY + touch)
            cursor += touch + gap
        }

        aspect?.let {
            // 热区一律 48dp（规范 §4.3），胶囊视觉由背景层内缩到 32dp
            val h = touch
            val w = measureAtMost(it, touch * 2, h).coerceAtLeast(touch)
            measureExact(it, w, h)
            val y = rowY + (rowH - h) / 2
            it.layout(cursor, y, cursor + w, y + h)
            cursor += w + gap
        }

        val settingsLeft = right - gap - touch
        settingsBtn?.let {
            measureExact(it, touch, touch)
            it.layout(settingsLeft, centerY, settingsLeft + touch, centerY + touch)
        }

        capsule?.let {
            val maxW = (settingsLeft - gap - cursor).coerceAtLeast(touch)
            val h = touch
            var w = measureAtMost(it, maxW, h)
            w = w.coerceAtMost(maxW)
            measureExact(it, w, h)
            val x = cursor + (maxW - w) / 2
            val y = rowY + (rowH - h) / 2
            it.layout(x, y, x + w, y + h)
        }
    }

    private fun layoutCaptureRow(left: Int, rowY: Int, rowW: Int, rowH: Int, contentTop: Int) {
        val margin = context.dimenPx(R.dimen.page_margin)
        val thumb = context.dimenPx(R.dimen.thumb_size)
        val shutter = context.dimenPx(R.dimen.shutter_touch)
        val switch = context.dimenPx(R.dimen.camera_switch_size)

        val centerY = rowY + (rowH - thumb) / 2
        thumbContainer?.let {
            measureExact(it, thumb, thumb)
            it.layout(left + margin, centerY, left + margin + thumb, centerY + thumb)
        }

        btnCapture?.let {
            measureExact(it, shutter, shutter)
            val x = left + (rowW - shutter) / 2
            val y = rowY + (rowH - shutter) / 2
            it.layout(x, y, x + shutter, y + shutter)
        }

        btnSwitchCamera?.let {
            val cy = rowY + (rowH - switch) / 2
            val x = left + rowW - margin - switch
            measureExact(it, switch, switch)
            it.layout(x, cy, x + switch, cy + switch)
        }
    }

    // endregion

    // region 横屏 / 平板横向

    private fun layoutLandscape(left: Int, top: Int, right: Int, bottom: Int) {
        val cw = right - left
        val ch = bottom - top
        val controlW = context.dimenPx(R.dimen.land_control_width)
        val stripH = context.dimenPx(R.dimen.template_strip_height)
        val areaW = (cw - controlW).coerceAtLeast(1)
        val areaH = (ch - stripH).coerceAtLeast(1)

        // 取景区在「左侧模板条 + 右侧控制栏」之间的剩余空间内按 4:3 摆放；
        // 模板条放在取景区正下方、与竖屏同一套横向芯片，避免竖向窄列把芯片压扁。
        var vfW = areaW.toFloat()
        var vfH = vfW * 3f / 4f
        if (vfH > areaH) {
            vfH = areaH.toFloat()
            vfW = vfH * 4f / 3f
        }
        val vfX = left + ((areaW - vfW.toInt()) / 2)
        val vfY = top + ((areaH - vfH.toInt()) / 2)
        viewfinderBounds.set(vfX, vfY, vfX + vfW.toInt(), vfY + vfH.toInt())

        layoutViewfinder(vfX, vfY, vfW.toInt(), vfH.toInt())
        layoutStrip(left, top + areaH, areaW, stripH)

        // 右侧控制栏：设置 / 闪光 / 比例 / 拍照键 / 缩略图与前后置
        val touch = context.dimenPx(R.dimen.touch_target)
        val gap = context.dimenPx(R.dimen.space_2)
        val colX = left + cw - controlW
        val colCenterX = colX + (controlW - touch) / 2

        var y = top + gap
        btnSettings?.let {
            measureExact(it, touch, touch)
            it.layout(colCenterX, y, colCenterX + touch, y + touch)
            y += touch + gap
        }
        btnFlash?.let {
            measureExact(it, touch, touch)
            it.layout(colCenterX, y, colCenterX + touch, y + touch)
            y += touch + gap
        }
        tvAspect?.let {
            val h = touch
            val w = measureAtMost(it, controlW, h).coerceAtLeast(touch).coerceAtMost(controlW)
            measureExact(it, w, h)
            val x = colX + (controlW - w) / 2
            it.layout(x, y, x + w, y + h)
        }

        val shutter = context.dimenPx(R.dimen.shutter_touch)
        val thumb = context.dimenPx(R.dimen.thumb_size)
        val switch = context.dimenPx(R.dimen.camera_switch_size)
        val bottomRowY = bottom - thumb - gap
        val shutterY = bottomRowY - shutter - gap

        btnCapture?.let {
            measureExact(it, shutter, shutter)
            val x = colX + (controlW - shutter) / 2
            it.layout(x, shutterY, x + shutter, shutterY + shutter)
        }

        thumbContainer?.let {
            measureExact(it, thumb, thumb)
            val x = colX + (controlW - thumb - switch) / 2
            it.layout(x, bottomRowY, x + thumb, bottomRowY + thumb)
            btnSwitchCamera?.let { button ->
                measureExact(button, switch, switch)
                val bx = x + thumb
                val by = bottomRowY + (thumb - switch) / 2
                button.layout(bx, by, bx + switch, by + switch)
            }
        }

        // 横屏没有顶栏：状态胶囊叠在取景区左上
        statusCapsule?.let {
            val margin = context.dimenPx(R.dimen.space_2)
            val maxW = (vfW.toInt() - margin * 2).coerceAtLeast(touch)
            val h = touch
            val w = measureAtMost(it, maxW, h).coerceAtMost(maxW)
            measureExact(it, w, h)
            it.layout(vfX + margin, vfY + margin, vfX + margin + w, vfY + margin + h)
        }
    }

    // endregion

    private fun layoutViewfinder(x: Int, y: Int, w: Int, h: Int) {
        viewfinder?.let {
            measureExact(it, w, h)
            it.layout(x, y, x + w, y + h)
        }
    }

    private fun layoutStrip(x: Int, y: Int, w: Int, h: Int) {
        templateStrip?.let {
            measureExact(it, w, h)
            it.layout(x, y, x + w, y + h)
        }
    }

    private fun measureExact(view: View, w: Int, h: Int): Int {
        view.measure(
            MeasureSpec.makeMeasureSpec(w.coerceAtLeast(0), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h.coerceAtLeast(0), MeasureSpec.EXACTLY)
        )
        return view.measuredWidth
    }

    private fun measureAtMost(view: View, maxW: Int, minH: Int): Int {
        view.measure(
            MeasureSpec.makeMeasureSpec(maxW.coerceAtLeast(0), MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(minH.coerceAtLeast(0), MeasureSpec.AT_MOST)
        )
        return view.measuredWidth
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        // 摆放已在 onMeasure 中完成，保证取景区尺寸与子控件位置同一次计算
    }

    // 渐变按高度缓存，只有尺寸/主题变化时才会重建一次；
    // lint 按调用点判断、识别不到缓存，这里说明后抑制（规范 §17）。
    @SuppressLint("DrawAllocation")
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // 紧凑档 / 矮屏档：顶栏叠在画面上，用背景色到透明的渐变保证可读性
        if (isLandscape || tier == Tier.STANDARD) return
        val topH = context.dimenPx(R.dimen.top_bar_height) + paddingTop
        val bg = ContextCompat.getColor(context, R.color.bg)
        val transparent = ContextCompat.getColor(context, R.color.transparent)
        val cached = topGradient
        gradientPaint.shader = if (cached != null && topGradientHeight == topH) {
            cached
        } else {
            LinearGradient(
                0f, 0f, 0f, topH.toFloat(),
                intArrayOf(bg, bg, transparent),
                floatArrayOf(0f, TOP_GRADIENT_MID_STOP, 1f),
                Shader.TileMode.CLAMP
            ).also {
                topGradient = it
                topGradientHeight = topH
            }
        }
        canvas.drawRect(0f, 0f, width.toFloat(), topH.toFloat(), gradientPaint)
        gradientPaint.shader = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        topGradient = null
        topGradientHeight = 0
    }

    companion object {
        private const val TIER_STANDARD_MIN_DP = 760f
        private const val TOP_GRADIENT_MID_STOP = 0.55f
        private const val TIER_COMPACT_MIN_DP = 680f
    }
}
