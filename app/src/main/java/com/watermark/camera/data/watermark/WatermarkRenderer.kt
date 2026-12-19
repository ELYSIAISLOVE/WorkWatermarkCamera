package com.watermark.camera.data.watermark

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextUtils
import com.watermark.camera.data.material.StationeryMaterial
import com.watermark.camera.data.material.ScenarioStock
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.util.OrientationHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/** Measure once in short-edge units. Preview and capture rasterize the same text layout. */
class WatermarkRenderer(context: Context) {
    companion object {
        internal const val MIN_RENDER_SCALE = 0.85f
        internal const val MAX_RENDER_SCALE = 2.2f
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val SECONDARY = 0xFFE6F0F1.toInt()
        @Volatile private var bundled: Typeface? = null
        private fun watermarkFont(context: Context): Typeface = bundled ?: synchronized(WatermarkRenderer::class.java) {
            bundled ?: Typeface.createFromAsset(context.assets, "fonts/watermark_sans_sc.otf").also { bundled = it }
        }
        private val PROJECT_KEYS = setOf("project", "item", "post", "jobId")


    }

    private enum class Role { CLOCK, DATE, LOCATION, NOTE, DETAIL, BADGE, TITLE }

    data class LineSpec(
        val text: String,
        val bold: Boolean = false,
        val scale: Float = 1f,
        val colorArgb: Int? = null,
        val useTimeStyle: Boolean = false,
        /** Baseline in canonical short-edge units for preview/save diagnostics. */
        val baseline: Float = 0f,
    )

    data class CardMetrics(
        val left: Float, val top: Float, val width: Float, val height: Float,
        val paddingH: Float, val paddingV: Float, val fontSize: Float,
        val lineSpacing: Float, val radius: Float, val lines: List<LineSpec>,
    ) {
        internal val bounds get() = WatermarkGeometry.Bounds(left, top, width, height)
    }

    private data class TextRun(
        val text: String, val x: Float, val baseline: Float, val size: Float,
        val role: Role, val bold: Boolean, val color: Int,
    )

    private data class Layout(
        val metrics: CardMetrics,
        val runs: List<TextRun>,
        val template: WatermarkTemplate,
        val topBand: Float,
        val mainBottom: Float,
        val divider: Float?,
        val pill: RectF?,
    )

    private data class Content(
        val time: String,
        val dateAndWeekday: String?,
        val location: String?,
        val note: String?,
        val details: List<String>,
        val project: String?,
        val badge: Pair<String, Int>?,
    )

    private data class LayoutKey(val width: Float, val height: Float, val config: WatermarkConfig,
        val location: String, val minute: Long, val badge: String)

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true; fontFeatureSettings = "tnum" }
    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paperPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = StationeryMaterial.warmPaper(stamp = true, scale = 1.35f)
        }
    }
    private val pinPath = Path()
    private val normalFont = watermarkFont(context)
    private val boldFont = Typeface.create(normalFont, Typeface.BOLD)
    private var lastKey: LayoutKey? = null
    private var lastLayout: Layout? = null

    private fun content(config: WatermarkConfig, location: String, timeMs: Long, badge: String): Content {
        val templateFields = TemplateFormCatalog.specOf(config.template).editable
        val fields = templateFields.filterNot { it.key == "wm_name" || config.isFieldHidden(it.key) }
        val details = linkedSetOf<String>()
        fields.map { TemplateFormCatalog.readField(config, config.template, it.key).trim() }
            .filterTo(details) { it.isNotEmpty() }
        if (!config.isFieldHidden("person")) config.name.trim().takeIf { it.isNotEmpty() }?.let(details::add)
        if (templateFields.none { it.key in PROJECT_KEYS } &&
            !config.isFieldHidden("project")
        ) config.projectName.trim().takeIf { it.isNotEmpty() }?.let(details::add)

        val note = if (config.isFieldHidden("remark")) null else
            TemplateFormCatalog.readField(config, config.template, "remark").trim().takeIf { it.isNotEmpty() }
        val project = listOfNotNull(
            TemplateFormCatalog.readField(config, config.template, "wm_name").trim()
                .takeUnless { config.isFieldHidden("wm_name") },
            config.projectName.trim().takeUnless {
                config.isFieldHidden("project") || config.template.scenarioStock != null
            },
            TemplateFormCatalog.readField(config, config.template, "content").trim()
                .takeUnless { config.isFieldHidden("content") || config.template.scenarioStock != null },
        ).firstOrNull { it.isNotBlank() }
        details.remove(note)
        details.remove(project)
        val date = Date(timeMs)
        fun formatted(pattern: String) = SimpleDateFormat(pattern, Locale.CHINA).format(date)
        val clock = formatted("HH:mm")
        val dateAndWeekday = if (config.showDate && !config.isFieldHidden("time")) {
            formatted("yyyy.MM.dd") + "  " + formatted("EEEE").replace("星期", "周")
        } else null
        val locationLine = if (config.showLocation && !config.isFieldHidden("location")) {
            location.trim().ifBlank { "未获取位置" }
        } else null
        val badgeText = badge.trim().takeIf { it.isNotEmpty() }?.let {
            when {
                it.contains("可信时间") -> it to 0xFF86E8AD.toInt()
                it.contains("离线推算") -> it to 0xFFFFD478.toInt()
                it.contains("设备时间") -> it to 0xFFFFAAAA.toInt()
                else -> "· $it" to SECONDARY
            }
        }
        return Content(clock, dateAndWeekday, locationLine, note, details.toList(), project, badgeText)
    }

    internal fun orientationPlane(
        width: Float, height: Float,
        config: WatermarkConfig, orientation: OrientationHelper.DeviceOrientation,
    ): WatermarkGeometry.Plane {
        val degrees = if (!config.useGyroscope) 0 else when (orientation) {
            OrientationHelper.DeviceOrientation.LANDSCAPE_LEFT -> 90
            OrientationHelper.DeviceOrientation.LANDSCAPE_RIGHT -> 270
            OrientationHelper.DeviceOrientation.UPSIDE_DOWN -> 180
            else -> 0
        }
        return WatermarkGeometry.Plane(width, height, degrees)
    }

    fun measure(
        areaWidth: Float, areaHeight: Float, config: WatermarkConfig, locationText: String,
        timeMs: Long = System.currentTimeMillis(), timeBadge: String = "",
        @Suppress("UNUSED_PARAMETER") previewMode: Boolean = false,
    ): CardMetrics? {
        val scale = scaleFor(areaWidth, areaHeight) ?: return null
        return cachedLayout(areaWidth, areaHeight, scale, config, locationText, timeMs, timeBadge).metrics.scaled(scale)
    }

    fun draw(
        canvas: Canvas, areaWidth: Float, areaHeight: Float, config: WatermarkConfig, locationText: String,
        deviceOrientation: OrientationHelper.DeviceOrientation = OrientationHelper.DeviceOrientation.PORTRAIT,
        timeMs: Long = System.currentTimeMillis(), timeBadge: String = "",
        @Suppress("UNUSED_PARAMETER") previewMode: Boolean = false,
    ): CardMetrics? {
        val plane = orientationPlane(areaWidth, areaHeight, config, deviceOrientation)
        val scale = scaleFor(plane.logicalWidth, plane.logicalHeight) ?: return null
        val layout = cachedLayout(plane.logicalWidth, plane.logicalHeight, scale, config, locationText, timeMs, timeBadge)
        val checkpoint = canvas.save()
        try {
            when (plane.degrees) {
                90 -> canvas.translate(areaWidth, 0f)
                180 -> canvas.translate(areaWidth, areaHeight)
                270 -> canvas.translate(0f, areaHeight)
            }
            if (plane.degrees != 0) canvas.rotate(plane.degrees.toFloat())
            canvas.scale(scale, scale)
            drawLayout(canvas, layout, config)
        } finally {
            canvas.restoreToCount(checkpoint)
        }
        return layout.metrics.scaled(scale)
    }

    private fun scaleFor(width: Float, height: Float): Float? =
        minOf(width, height).takeIf { it.isFinite() && it > 1f }?.div(WatermarkGeometry.REFERENCE_SHORT)

    private fun cachedLayout(
        width: Float, height: Float, scale: Float,
        config: WatermarkConfig, location: String, timeMs: Long, timeBadge: String,
    ): Layout {
        // Round only the layout plane ratio, not the physical output anchor. Typical preview dimensions
        // are rounded to whole pixels whereas JPEG is exact 4:3; both should pick the same wrap branch.
        fun canonicalDimension(value: Float): Float {
            val exactFourThree = WatermarkGeometry.REFERENCE_SHORT * 4f / 3f
            return if (abs(value - exactFourThree) <= 14f) exactFourThree else round(value / 4f) * 4f
        }
        val w = canonicalDimension(width / scale)
        val h = canonicalDimension(height / scale)
        val key = LayoutKey(w, h, config.copy(
            position = WatermarkPosition.BOTTOM_LEFT, customX = null, customY = null,
        ), location, timeMs / 60_000L, timeBadge)
        val base = if (key == lastKey) lastLayout else null
        val layout = base ?: run {
            val value = content(config, location, timeMs, timeBadge)
            val initialBody = 22f * config.clampedFontScale().coerceIn(MIN_RENDER_SCALE, MAX_RENDER_SCALE)
            val first = buildLayout(w, config, value, initialBody)
            val maxH = WatermarkGeometry.ranges(w, h, 0f, 0f).y
            val sized = if (first.metrics.height > maxH && maxH > 0f) {
                buildLayout(w, config, value, initialBody * (maxH * .97f / first.metrics.height))
            } else first
            lastKey = key
            lastLayout = sized
            sized
        }
        val m = layout.metrics
        val origin = WatermarkGeometry.origin(width / scale, height / scale, m.width, m.height,
            config.position, config.customX, config.customY)
        return layout.copy(metrics = m.copy(left = origin.x, top = origin.y))
    }

    private fun buildLayout(width: Float, config: WatermarkConfig, c: Content, body: Float): Layout {
        val t = config.template.activeDesign()
        val stock = t.scenarioStock
        val light = stock?.isDark == false ||
            t in listOf(WatermarkTemplate.A3_PAPER, WatermarkTemplate.A4_DOCUMENT, WatermarkTemplate.B4_WHITE_PIN)
        val paper = t == WatermarkTemplate.A3_PAPER
        val document = t == WatermarkTemplate.A4_DOCUMENT
        val tab = t == WatermarkTemplate.B1_DATE_TAB
        val locator = t == WatermarkTemplate.A6_LOCATION
        val gradient = t == WatermarkTemplate.A2_GRADIENT
        val whitePin = t == WatermarkTemplate.B4_WHITE_PIN
        val yellow = t == WatermarkTemplate.B2_INDUSTRIAL
        val digital = t == WatermarkTemplate.B5_DIGITAL
        val fade = t == WatermarkTemplate.B3_FADE
        val fg = t.textColor
        val dim = if (light || digital || stock != null) fg else SECONDARY
        val title = c.project ?: stock?.title ?: if (tab) "现场记录" else if (paper || document || yellow) "工作记录" else null
        val pad = body * .72f
        val padY = body * .39f
        val gap = body * .76f
        val iconW = if (whitePin || locator || gradient || document) body * 1.12f else 0f
        val left = pad + (if (paper) body * .94f else if (whitePin || gradient) iconW else 0f)
        val clockBase = body * when {
            digital || tab || yellow || whitePin -> 2.64f
            locator || paper || document -> 1.22f
            t == WatermarkTemplate.A5_MINIMAL -> 2.12f
            else -> 2.32f
        }
        fun clockWidth(size: Float) = if (digital) size * 2.55f else textWidth(c.time, size, true)
        val dateW = textWidth(c.dateAndWeekday.orEmpty(), body)
        val locW = textWidth(c.location.orEmpty(), body)
        val titleW = textWidth(title.orEmpty(), body * 1.11f, true)
        val rightNeed = if (gradient || whitePin || yellow || tab)
            maxOf(if (tab) 0f else dateW + if (gradient && dateW > 0) iconW else 0f, if (gradient) (locW + if (locW > 0) iconW else 0f) else titleW)
            else dateW + if (fade && titleW > 0) titleW + gap else 0f
        val natural = when {
            locator -> locW.coerceAtMost(body * 11f) + if (locW > 0) iconW + gap else 0f
            else -> 0f
        } + clockWidth(clockBase) + (if (rightNeed > 0) gap * 2f + rightNeed else 0f) + if (document && dateW > 0) iconW * 2f else 0f
        val secondary = maxOf(
            (c.details + listOfNotNull(c.location, c.note, title)).maxOfOrNull { textWidth(it, body) } ?: 0f,
            if (digital && titleW > 0) dateW + titleW + gap else 0f,
        )
        val cardW = maxOf(natural, secondary, titleW, dateW, body * 6f).plus(left + pad)
            .coerceAtMost(width * .69f)
        val end = cardW - pad
        val usable = end - left
        val clockSize = minOf(clockBase, clockBase * (usable / clockWidth(clockBase)).coerceAtMost(1f))
        val clockW = clockWidth(clockSize)
        val clockX = if (locator && c.location != null) {
            val place = (usable - clockW - (if (dateW > 0) dateW + gap * 2f else gap) - iconW).coerceAtLeast(0f)
            if (place >= body * 2.3f) left + iconW + minOf(place, locW) + gap else left
        } else left
        val runs = mutableListOf<TextRun>()
        var y = padY
        var topBand = 0f
        var divider: Float? = null
        var pill: RectF? = null
        fun at(text: String, x: Float, center: Float, size: Float, role: Role, bold: Boolean, color: Int) {
            configureText(size, bold)
            // Glyph body, not font-wide leading, governs optical centering.
            val baseline = center + size * if (role == Role.CLOCK && digital) .37f else .34f
            runs += TextRun(text, x, baseline, size, role, bold, color)
        }
        fun row(text: String?, x: Float, size: Float, role: Role, color: Int = dim,
                bold: Boolean = false, maxLines: Int = 2, available: Float = end - x) {
            if (text.isNullOrBlank()) return
            wrap(text, available, size, bold, maxLines).forEach {
                val height = size * 1.34f
                at(it, x, y + height / 2, size, role, bold, color)
                y += height
            }
        }
        fun date(x: Float, center: Float, available: Float, color: Int = dim) {
            c.dateAndWeekday?.let {
                val dateColor = if (stock == ScenarioStock.PROPERTY || stock == ScenarioStock.CHECK_IN) WHITE else color
                val dateWidth = if (stock == ScenarioStock.CHECK_IN) (available - body * .20f).coerceAtLeast(body) else available
                at(it, x, center, sizeToFit(it, body, dateWidth.coerceAtLeast(body), false), Role.DATE, false, dateColor)
            }
        }
        if (paper || document || tab) {
            if (tab && c.dateAndWeekday != null) {
                date(left, y + body * .67f, usable, WHITE)
                y += body * 1.55f
            } else if (!tab) {
                row(title, left + if (document) body * .27f else 0f, body * 1.11f, Role.TITLE,
                    if (document) WHITE else fg, bold = true, maxLines = 1)
                y += body * .25f
            }
            topBand = y
            y += body * .18f
        }
        val mainH = maxOf(clockSize * 1.15f, body * if (gradient || yellow || whitePin) 2.62f else 1.48f)
        val mid = y + mainH / 2f
        val clockFirst = !(paper || document)
        val canDateLead = !clockFirst && dateW > 0f && dateW + clockW + gap * 2f + iconW * 2f <= usable + .02f
        val x = if (canDateLead) end - clockW else clockX
        var inlineLocation = false
        var inlineTitle = paper || document
        val clockFg = when {
            yellow || locator -> 0xFF15302C.toInt()
            stock == ScenarioStock.PROPERTY -> WHITE
            else -> fg
        }
        if (locator) pill = RectF(x - pad * .50f, mid - clockSize * .62f,
            x + clockW + pad * .50f, mid + clockSize * .62f)
        at(c.time, x, mid, clockSize, Role.CLOCK, true, clockFg)
        val col = x + clockW + gap * 2f
        val spare = end - col
        val side = spare >= body * 3.9f
        val dateAtSide = !digital && !tab && side
        val inlineDate = canDateLead || dateAtSide
        if (canDateLead) {
            date(left + if (document) iconW else 0f, mid,
                x - left - gap - if (document) iconW * 2f else 0f)
            if (document) divider = x - gap - iconW
        }
        if (dateAtSide) date(col + if (gradient) iconW else 0f,
            mid + if (whitePin) -body * .53f else if (yellow) body * .52f else if (gradient && c.location != null) -body * .61f else 0f,
            spare - if (gradient) iconW else 0f)
        if (fade && dateAtSide && !title.isNullOrBlank() && dateW + titleW + gap <= spare + .02f) {
            at(title, col + dateW + gap, mid, body, Role.TITLE, false, fg)
            inlineTitle = true
        }
        if (gradient && side && c.location != null && spare > iconW + body * 2f &&
            locW + iconW <= spare) {
            at(c.location, col + iconW, mid + body * .62f, body, Role.LOCATION, false, fg)
            inlineLocation = true
        } else if (locator && clockX > left && c.location != null) {
            val measured = clockX - gap - left - iconW
            at(c.location, left + iconW, mid, sizeToFit(c.location, body, measured, false), Role.LOCATION, false, fg)
            inlineLocation = true
        }
        if ((tab || yellow || whitePin) && side && !title.isNullOrBlank()) {
            val size = sizeToFit(title, body * 1.08f, spare, true)
            at(title, col, mid + if (tab) 0f else if (whitePin) body * .62f else -body * .62f, size, Role.TITLE, true, fg)
            inlineTitle = true
        }
        if (side && (inlineDate || inlineTitle)) divider = col - gap
        y += mainH
        val mainBottom = y
        if (!inlineDate && !tab && c.dateAndWeekday != null) {
            y += body * .13f
            val dateMid = y + body * .66f
            date(left, dateMid, usable)
            if (digital && !title.isNullOrBlank() && dateW + titleW + gap <= usable + .02f) {
                at(title, left + dateW + gap, dateMid, body, Role.TITLE, false, fg)
                inlineTitle = true
            }
            y += body * 1.36f
        }
        if (stock != null) y += body * .16f
        if (!inlineTitle) row(title, left, body, Role.TITLE, fg, bold = true, maxLines = 2)
        if (!inlineLocation) row(c.location, left + if (locator || gradient) iconW else 0f,
            body, Role.LOCATION, fg, maxLines = 3)
        c.details.filter { it != title }.take(3).forEach { row(it, left, body * .91f, Role.DETAIL, maxLines = 2) }
        row(c.note, left, body * .91f, Role.NOTE, maxLines = 3)
        c.badge?.let {
            row(it.first, left, body * .71f, Role.BADGE, if (light || digital || yellow) fg else it.second, maxLines = 2)
        }
        val radius = body * when {
            locator -> 1.29f
            gradient -> .94f
            else -> .58f
        }
        return Layout(CardMetrics(0f, 0f, cardW, y + padY, pad, padY, body, body * .08f, radius,
            runs.map { LineSpec(it.text, it.bold, it.size / body, it.color, it.role == Role.CLOCK, it.baseline) }),
            runs, t, topBand, mainBottom, divider, pill)
    }

    private fun drawLayout(canvas: Canvas, layout: Layout, config: WatermarkConfig) {
        val m = layout.metrics
        val t = layout.template
        val stock = t.scenarioStock
        val b = m.fontSize
        val opacity = config.clampedTransparency()
        val cp = canvas.save()
        canvas.translate(m.left, m.top)
        val rect = RectF(0f, 0f, m.width, m.height)
        val clock = layout.runs.first { it.role == Role.CLOCK }
        val paper = t == WatermarkTemplate.A3_PAPER
        val doc = t == WatermarkTemplate.A4_DOCUMENT
        val whitePin = t == WatermarkTemplate.B4_WHITE_PIN
        val light = paper || doc || whitePin || stock?.isDark == false
        val darkBlue = 0xFF234FA7.toInt()
        fun round(x: Float, y: Float, right: Float, bottom: Float, color: Int, r: Float = m.radius, a: Float = opacity) {
            shape.color = alpha(color, a)
            canvas.drawRoundRect(x, y, right, bottom, r, r, shape)
        }
        fun line(x: Float, y: Float, endX: Float, endY: Float, color: Int, thickness: Float = .05f) {
            shape.color = color; shape.strokeWidth = b * thickness
            canvas.drawLine(x, y, endX, endY, shape)
        }
        fun band(bottom: Float, right: Float, color: Int, slant: Float) {
            val path = Path().apply {
                moveTo(0f, 0f); lineTo(right - slant, 0f); lineTo(right, bottom)
                lineTo(0f, bottom); close()
            }
            shape.color = alpha(color, opacity)
            canvas.drawPath(path, shape)
        }
        fun gradient(start: Int, end: Int, factor: Float, vertical: Boolean = false, fillAlpha: Float = opacity) {
            shape.shader = LinearGradient(0f, 0f, if (vertical) 0f else m.width,
                if (vertical) m.height else 0f, start, end, Shader.TileMode.CLAMP)
            shape.color = alpha(WHITE, fillAlpha * factor)
            canvas.drawRoundRect(rect, m.radius, m.radius, shape)
            shape.shader = null
        }

        try {
            shape.style = Paint.Style.FILL
            if (t != WatermarkTemplate.A5_MINIMAL && t != WatermarkTemplate.B5_DIGITAL) {
                val clip = Path().apply { addRoundRect(rect, m.radius, m.radius, Path.Direction.CW) }
                val layer = canvas.save()
                canvas.clipPath(clip)
                val dateRun = layout.runs.firstOrNull { it.role == Role.DATE }
                if (stock != null) {
                    val boundary = maxOf(layout.mainBottom,
                        dateRun?.let { it.baseline + it.size * .26f } ?: 0f) + b * .09f
                    stock.draw(canvas, shape, rect, b, m.radius, .74f + opacity * .26f,
                        stampBandBottom = if (stock == ScenarioStock.PROPERTY) boundary else null,
                        detailBoundary = if (stock != ScenarioStock.PROPERTY) boundary else null)
                    if (stock == ScenarioStock.CHECK_IN && dateRun != null) {
                        round(dateRun.x - b * .16f, dateRun.baseline - dateRun.size * .93f,
                            (dateRun.x + textWidth(dateRun.text, dateRun.size) + b * .18f).coerceAtMost(m.width - b * .19f),
                            dateRun.baseline + dateRun.size * .21f, stock.accent, r = b * .22f,
                            a = .87f + opacity * .13f)
                    }
                } else when (t) {
                    WatermarkTemplate.A2_GRADIENT -> gradient(0xFF243C8F.toInt(), 0xFF127B68.toInt(), .99f)
                    WatermarkTemplate.B3_FADE -> gradient(0xFFC12962.toInt(), 0x0C28152A, .99f)
                    WatermarkTemplate.A3_PAPER -> {
                        paperPaint.alpha = alpha(WHITE, .72f + .28f * opacity) ushr 24
                        canvas.drawRoundRect(rect, m.radius, m.radius, paperPaint)
                        StationeryMaterial.drawPaperEdges(canvas, shape, rect, paperPaint.alpha)
                    }
                    WatermarkTemplate.A4_DOCUMENT -> {
                        shape.shader = StationeryMaterial.bluePaper(m.width, m.height)
                        shape.color = alpha(WHITE, .72f + .28f * opacity)
                        canvas.drawRoundRect(rect, m.radius, m.radius, shape)
                        shape.shader = null
                    }
                    WatermarkTemplate.B1_DATE_TAB -> {
                        val top = layout.topBand.takeIf { it > b * .8f } ?: 0f
                        round(0f, top, m.width, m.height, t.backgroundColor, a = opacity * .99f)
                        if (top > 0f) band(top + b * .14f, m.width * .71f, 0xFFF15D20.toInt(), b * .93f)
                    }
                    else -> round(0f, 0f, m.width, m.height, t.backgroundColor,
                        a = if (light) .72f + .28f * opacity else opacity)
                }
                if (paper) {
                    shape.shader = LinearGradient(0f, 0f, b * 1.12f, 0f,
                        0xFFEDC58E.toInt(), 0xFFE5B676.toInt(), Shader.TileMode.CLAMP)
                    shape.color = alpha(WHITE, .88f)
                    canvas.drawRect(0f, 0f, b * 1.12f, m.height, shape)
                    shape.shader = null
                    // Keep the contact shadow local to the binding, before all lettering.
                    shape.color = -1
                    shape.shader = LinearGradient(b * 1.08f, 0f, b * 1.38f, 0f,
                        0x5464442A, 0x0064442A, Shader.TileMode.CLAMP)
                    canvas.drawRect(b * 1.08f, 0f, b * 1.38f, m.height, shape)
                    shape.shader = null
                    line(b * 1.065f, b * .08f, b * 1.065f, m.height - b * .08f, 0x6FFFE7BC, .047f)
                    for (i in 0..2) {
                        val cx = b * .57f
                        val cy = m.height * (.24f + .26f * i)
                        val rx = b * .18f
                        val ry = b * .162f
                        shape.color = 0x3D9A673D
                        canvas.drawOval(cx - rx, cy - ry + b * .038f, cx + rx, cy + ry + b * .050f, shape)
                        shape.color = 0xD5FFF0D1.toInt()
                        canvas.drawOval(cx - rx * .96f, cy - ry * .89f, cx + rx * .96f, cy + ry * 1.13f, shape)
                        shape.color = -1
                        shape.shader = LinearGradient(cx, cy - ry, cx, cy + ry,
                            0xFF554539.toInt(), 0xFF9F8A73.toInt(), Shader.TileMode.CLAMP)
                        canvas.drawOval(cx - rx * .83f, cy - ry * .88f, cx + rx * .83f, cy + ry * .70f, shape)
                        shape.shader = null
                    }
                    line(m.paddingH + b * .94f, layout.topBand, m.width - m.paddingH, layout.topBand, 0x97716654.toInt())
                }
                if (doc) {
                    val right = m.width * .59f
                    val y = layout.topBand
                    band(y, right, StationeryMaterial.blueInk, b * 1.14f)
                    // Two weights stay distinguishable at thumbnail scale; the thinner ink line
                    // is inside the existing header gap and never changes the text baseline.
                    line(0f, y - b * .04f, right, y - b * .04f, alpha(StationeryMaterial.blueInk, opacity), .075f)
                    line(0f, y + b * .115f, right + b * .12f, y + b * .115f, alpha(StationeryMaterial.blueInk, opacity * .86f), .037f)
                }
                if (t == WatermarkTemplate.B2_INDUSTRIAL) {
                    val cut = minOf(m.width - b * .1f, clock.x + textWidth(clock.text, clock.size, true) + b * 1.25f)
                    band(layout.mainBottom + m.paddingV, cut - b * .82f, 0xFFFFC525.toInt(), -b * .82f)
                }
                canvas.restoreToCount(layer)
            } else {
                gradient(0x00141719, 0xB8181514.toInt(),
                    if (t == WatermarkTemplate.A5_MINIMAL) .35f else .48f, vertical = true)
            }
            if (doc || whitePin) {
                shape.style = Paint.Style.STROKE
                shape.strokeWidth = b * .09f
                shape.color = if (doc) darkBlue else 0xFF142540.toInt()
                val f = shape.strokeWidth / 2
                canvas.drawRoundRect(f, f, m.width - f, m.height - f, m.radius, m.radius, shape)
                shape.style = Paint.Style.FILL
            }
            layout.pill?.let { round(it.left, it.top, it.right, it.bottom, 0xFFDBE9C8.toInt(), b * .63f, .96f) }
            if (t == WatermarkTemplate.A2_GRADIENT) drawClockSymbol(canvas, m.paddingH + b * .42f,
                clock.baseline - clock.size * .34f, b * .36f)
            if (t == WatermarkTemplate.A2_GRADIENT && layout.divider != null) {
                layout.runs.firstOrNull { it.role == Role.DATE }?.let {
                    drawCalendarSymbol(canvas, it.x - b * .63f, it.baseline - it.size * .33f, b * .32f)
                }
            }
            if (doc && layout.divider != null) {
                layout.runs.firstOrNull { it.role == Role.DATE }?.let {
                    val dateCenter = it.baseline - it.size * .34f
                    drawCalendarSymbol(canvas, it.x - b * .63f, dateCenter, b * .32f, darkBlue)
                    drawClockSymbol(canvas, clock.x - b * .63f, dateCenter, b * .34f, darkBlue)
                }
            }
            if (whitePin) drawPin(canvas, m.paddingH + b * .39f,
                clock.baseline - clock.size * .39f, b * .43f, 0xFF229DDE.toInt())
            if (t in listOf(WatermarkTemplate.A2_GRADIENT, WatermarkTemplate.A6_LOCATION)) {
                layout.runs.firstOrNull { it.role == Role.LOCATION }?.let {
                    drawPin(canvas, it.x - b * .62f, it.baseline - it.size * .33f, b * .28f, 0xFFD9F2E0.toInt())
                }
            }
            if (t == WatermarkTemplate.A5_MINIMAL || t == WatermarkTemplate.B5_DIGITAL) {
                val y = if (t == WatermarkTemplate.B5_DIGITAL) layout.mainBottom + b * .01f else m.height - m.paddingV * .59f
                line(m.paddingH, y, m.width - m.paddingH, y, t.textColor)
            }
            if (stock == null && t != WatermarkTemplate.B2_INDUSTRIAL && t != WatermarkTemplate.B3_FADE) {
                layout.divider?.let {
                    val top = if (layout.topBand > 0f) layout.topBand + b * .28f else m.paddingV + b * .19f
                    val bottom = layout.mainBottom - b * .18f
                    if (bottom > top) line(it, top, it, bottom, if (light) 0x88142540.toInt() else 0xAAFFFFFF.toInt())
                }
            }
            for (run in layout.runs) {
                if (t == WatermarkTemplate.B5_DIGITAL && run.role == Role.CLOCK) {
                    drawSegments(canvas, run)
                } else {
                    configureText(run.size, run.bold)
                    ink.color = run.color
                    if (stock == null && !light && run.color != 0xFF15302C.toInt()) {
                        ink.setShadowLayer(b * .115f, 0f, b * .035f, 0xD7071118.toInt())
                    }
                    canvas.drawText(run.text, run.x, run.baseline, ink)
                    ink.clearShadowLayer()
                }
            }
        } finally {
            shape.shader = null; shape.style = Paint.Style.FILL
            ink.clearShadowLayer()
            canvas.restoreToCount(cp)
        }
    }

    private fun drawClockSymbol(canvas: Canvas, x: Float, y: Float, r: Float, color: Int = WHITE) {
        shape.color = color; shape.style = Paint.Style.STROKE; shape.strokeWidth = r * .17f
        canvas.drawCircle(x, y, r, shape)
        canvas.drawLine(x, y - r * .58f, x, y, shape)
        canvas.drawLine(x, y, x + r * .42f, y + r * .24f, shape)
        shape.style = Paint.Style.FILL
    }

    private fun drawCalendarSymbol(canvas: Canvas, x: Float, y: Float, r: Float, color: Int = WHITE) {
        shape.color = color; shape.style = Paint.Style.STROKE; shape.strokeWidth = r * .17f
        canvas.drawRoundRect(x-r, y-r*.77f, x+r, y+r*.82f, r*.11f, r*.11f, shape)
        canvas.drawLine(x-r, y-r*.24f, x+r, y-r*.24f, shape)
        canvas.drawLine(x-r*.49f, y-r*1.08f, x-r*.49f, y-r*.45f, shape)
        canvas.drawLine(x+r*.49f, y-r*1.08f, x+r*.49f, y-r*.45f, shape)
        shape.style = Paint.Style.FILL
    }

    private fun drawSegments(canvas: Canvas, run: TextRun) {
        val masks = intArrayOf(0x3f, 0x06, 0x5b, 0x4f, 0x66, 0x6d, 0x7d, 0x07, 0x7f, 0x6f)
        val pos = arrayOf(
            floatArrayOf(.13f, .055f, .44f, .055f), floatArrayOf(.46f, .095f, .425f, .342f),
            floatArrayOf(.42f, .449f, .385f, .695f), floatArrayOf(.055f, .74f, .37f, .74f),
            floatArrayOf(.065f, .695f, .096f, .449f), floatArrayOf(.11f, .342f, .14f, .095f),
            floatArrayOf(.105f, .395f, .405f, .395f),
        )
        val unit = run.size
        val top = run.baseline - unit * .76f
        var x = run.x
        shape.color = run.color; shape.strokeWidth = unit * .073f; shape.strokeCap = Paint.Cap.ROUND
        run.text.forEach { c ->
            if (c == ':') {
                canvas.drawCircle(x + unit * .105f, top + unit * .29f, unit * .046f, shape)
                canvas.drawCircle(x + unit * .105f, top + unit * .52f, unit * .046f, shape)
                x += unit * .23f
            } else if (c in '0'..'9') {
                val mask = masks[c - '0']
                pos.forEachIndexed { i, p ->
                    if (mask and (1 shl i) != 0)
                        canvas.drawLine(x + p[0] * unit, top + p[1] * unit,
                            x + p[2] * unit, top + p[3] * unit, shape)
                }
                x += unit * .58f
            }
        }
        shape.strokeCap = Paint.Cap.BUTT
    }

    private fun drawPin(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        shape.color = color
        pinPath.rewind()
        pinPath.fillType = Path.FillType.EVEN_ODD
        pinPath.moveTo(x, y + radius * 1.48f)
        pinPath.cubicTo(x - radius * .55f, y + radius * .8f, x - radius, y + radius * .45f, x - radius, y)
        pinPath.cubicTo(x - radius, y - radius * 1.35f, x + radius, y - radius * 1.35f, x + radius, y)
        pinPath.cubicTo(x + radius, y + radius * .45f, x + radius * .55f, y + radius * .8f, x, y + radius * 1.48f)
        pinPath.close()
        pinPath.addCircle(x, y, radius * .30f, Path.Direction.CCW)
        canvas.drawPath(pinPath, shape)
    }

    private fun configureText(size: Float, bold: Boolean) {
        ink.typeface = if (bold) boldFont else normalFont
        ink.textSize = size
        ink.textAlign = Paint.Align.LEFT
    }

    private fun textWidth(text: String, size: Float, bold: Boolean = false): Float {
        if (text.isEmpty()) return 0f
        configureText(size, bold)
        return text.lineSequence().maxOf { ink.measureText(it) }
    }

    private fun sizeToFit(
        text: String, desired: Float, available: Float, bold: Boolean,
    ): Float {
        val width = textWidth(text, desired, bold)
        return if (width > available) desired * (available / width * .985f) else desired
    }

    private fun wrap(
        text: String, available: Float, size: Float, bold: Boolean,
        maxLines: Int,
    ): List<String> {
        if (available <= 1f) return emptyList()
        configureText(size, bold)
        val lines = mutableListOf<String>()
        val paragraphs = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.iterator()
        // Explicit newlines are honored; breakText uses the same fallback glyphs as Canvas.
        while (paragraphs.hasNext()) {
            var rest = paragraphs.next()
            while (rest.isNotEmpty()) {
                var split = ink.breakText(rest, true, available, null).coerceAtMost(rest.length)
                if (lines.size == maxLines - 1 && (split < rest.length || paragraphs.hasNext())) {
                    // Leave room for the marker rather than reducing the clock size to fit a pasted essay.
                    val textPaint = android.text.TextPaint(ink)
                    val width = (available - ink.measureText("…")).coerceAtLeast(0f)
                    val allowed = textPaint.breakText(rest, true, width, null)
                    val safe = if (allowed > 0 && Character.isHighSurrogate(rest[allowed - 1])) allowed - 1 else allowed
                    lines.add(rest.substring(0, safe).trimEnd() + "…")
                    return lines
                }
                if (split == rest.length) {
                    lines.add(rest)
                    break
                }
                if (split > 0 && Character.isHighSurrogate(rest[split - 1])) split--
                if (split <= 0) {
                    // An extremely narrow column cannot fit even one glyph.
                    val p = android.text.TextPaint(ink)
                    lines.add(TextUtils.ellipsize(rest, p, available, TextUtils.TruncateAt.END).toString())
                    break
                }
                val word = rest.lastIndexOf(' ', split - 1)
                if (word >= split * 0.66f) split = word
                lines.add(rest.substring(0, split).trimEnd())
                rest = rest.substring(split).trimStart()
            }
        }
        return lines
    }

    private fun alpha(color: Int, opacity: Float) =
        (round(opacity.coerceIn(0f, 1f) * 255f).toInt() shl 24) or (color and 0xFFFFFF)

    private fun CardMetrics.scaled(s: Float) = copy(
        left = left * s, top = top * s, width = width * s, height = height * s, paddingH = paddingH * s,
        paddingV = paddingV * s, fontSize = fontSize * s, lineSpacing = lineSpacing * s, radius = radius * s,
    )
}
