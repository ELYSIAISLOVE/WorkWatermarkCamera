package com.watermark.camera.data.watermark

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.graphics.Typeface
import com.watermark.camera.data.model.TimeStyle
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.util.OrientationHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 提案三款图像优先水印（预览 + 成片同一路径）：日常、现场、轻量。
 * 几何单位始终以短边 / 1080 归一化，避免取景器与成片出现比例漂移。
 */
class WatermarkRenderer {

    companion object {
        private const val BASE_SHORT = 1080f
        internal const val MIN_RENDER_SCALE = 0.85f
        internal const val MAX_RENDER_SCALE = 2.2f
        /** 卡片最大宽度 = 取景区宽度的 62%（规范 §4.5）。 */
        private const val MAX_CARD_W_RATIO = 0.62f
        /** 与取景区边缘的安全间距：约 12dp（按 360dp 基准短边计）。 */
        private const val EDGE_RATIO = 0.0333f
        /** 默认锚点距底 = 12dp + 变焦芯片行 40dp + 8dp ≈ 60dp（规范 §4.5）。 */
        private const val BOTTOM_EDGE_RATIO = 0.1667f

        /** 预览占位提示前缀：只在 previewMode 下生成，绝不进入成片。 */
        const val PLACEHOLDER_PREFIX = "点击填写"

        /** 占位提示颜色（仅预览绘制）。 */
        val PLACEHOLDER_COLOR = 0xFF8A8F98.toInt()

        private const val FIELD_TIME = "time"
        private const val FIELD_LOCATION = "location"
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** 兼容旧调用方 / 拖拽命中 */
    data class LineSpec(
        val text: String,
        val bold: Boolean = false,
        val scale: Float = 1f,
        val colorArgb: Int? = null,
        val useTimeStyle: Boolean = false
    )

    data class CardMetrics(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        val paddingH: Float,
        val paddingV: Float,
        val fontSize: Float,
        val lineSpacing: Float,
        val radius: Float,
        val lines: List<LineSpec>
    )

    private data class Row(val label: String, val value: String, val isTime: Boolean = false)

    /** The three styles in docs/相机与水印提案.html. */
    private enum class StampStyle {
        DAILY,
        FIELD_CARD,
        LIGHT,
        INFO_STRIP,
        WORK_ORDER,
    }

    /**
     * Text-only render model shared by [measure] and [drawCard].  Keeping the
     * model independent from Canvas is what prevents preview/burn-in drift:
     * both paths calculate the same line sequence and only differ in whether
     * preview placeholders are allowed.
     */
    private data class StampContent(
        val time: String,
        val date: String?,
        val weekday: String?,
        val location: String?,
        val note: String?,
        val details: List<String>,
        val badge: String?,
    ) {
        val hasDate: Boolean get() = date != null || weekday != null
    }

    private fun stampStyle(template: WatermarkTemplate): StampStyle = when (template) {
        WatermarkTemplate.DUTY -> StampStyle.FIELD_CARD
        WatermarkTemplate.ENGINEERING -> StampStyle.LIGHT
        WatermarkTemplate.INFO_STRIP -> StampStyle.INFO_STRIP
        WatermarkTemplate.WORK_ORDER -> StampStyle.WORK_ORDER
        else -> StampStyle.DAILY
    }

    private fun stampContent(
        config: WatermarkConfig,
        locationText: String,
        timeMs: Long,
        timeBadge: String,
        previewMode: Boolean,
    ): StampContent {
        val style = stampStyle(config.template)
        val details = linkedSetOf<String>()

        // Read template-scoped fields first so old persisted configurations
        // continue to render after the three-style redesign.  The model's
        // legacy name/project/remark fields remain the fallback source.
        val fields = TemplateFormCatalog.specOf(config.template).editable
            .filter { it.key != "wm_name" && !config.isFieldHidden(it.key) }
            .mapNotNull { field ->
                TemplateFormCatalog.readField(config, config.template, field.key)
                    .trim()
                    .takeIf { it.isNotEmpty() }
        }
        details.addAll(fields)
        listOf(config.name, config.projectName, config.remark)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach(details::add)

        val note = if (style == StampStyle.FIELD_CARD) {
            // 「现场」的第三行就是提案里的短备注； use the explicit remark
            // first, then the template's first filled field for old configs.
            listOf(
                config.remark,
                TemplateFormCatalog.readField(config, config.template, "content"),
                TemplateFormCatalog.readField(config, config.template, "post"),
                config.projectName,
                config.name,
            ).asSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        } else {
            null
        }
        if (note != null) details.remove(note)

        val badge = timeBadge.trim().takeIf { it.isNotEmpty() }?.let {
            val badgeStyle = badgeStyleFor(it)
            "${badgeStyle.glyph} $it"
        }
        val showDate = config.showDate && !config.isFieldHidden(FIELD_TIME)
        val showLocation = config.showLocation && !config.isFieldHidden(FIELD_LOCATION)
        return StampContent(
            time = formatStampTime(config.timeStyle, timeMs),
            date = if (showDate) formatStampDate(config.timeStyle, timeMs) else null,
            weekday = if (showDate) formatWeekday(timeMs) else null,
            location = if (showLocation) locationText.ifBlank { "定位中…" } else null,
            note = note ?: if (style == StampStyle.FIELD_CARD && previewMode && details.isEmpty()) {
                PLACEHOLDER_PREFIX + "备注"
            } else null,
            details = details.toList(),
            badge = badge,
        )
    }

    fun draw(
        canvas: Canvas,
        areaWidth: Float,
        areaHeight: Float,
        config: WatermarkConfig,
        locationText: String,
        deviceOrientation: OrientationHelper.DeviceOrientation =
            OrientationHelper.DeviceOrientation.PORTRAIT,
        timeMs: Long = System.currentTimeMillis(),
        timeBadge: String = "",
        previewMode: Boolean = false
    ): CardMetrics? {
        // 参考「马克水印相机」：
        // 预览 + 陀螺仪开启 + 非竖持：旋转卡片，使文字相对重力正立，并贴重力朝下的边。
        // 成片路径传 PORTRAIT：图已转正，不旋转，贴图像底边。
        val gyro = config.useGyroscope
        val orient = if (gyro) deviceOrientation else OrientationHelper.DeviceOrientation.PORTRAIT
        val degrees = if (!gyro) 0f else when (orient) {
            OrientationHelper.DeviceOrientation.LANDSCAPE_LEFT -> 90f
            OrientationHelper.DeviceOrientation.LANDSCAPE_RIGHT -> -90f
            OrientationHelper.DeviceOrientation.UPSIDE_DOWN -> 180f
            else -> 0f
        }

        if (degrees == 0f) {
            val effective = applyGravityEdge(config, orient)
            val m = measure(
                areaWidth, areaHeight, effective, locationText, timeMs, timeBadge,
                previewMode = previewMode,
            )
            if (m != null) drawCard(canvas, m, effective, locationText, timeMs, timeBadge, previewMode)
            return m
        }

        // 绕中心旋转后，90° 时宽高对调；再平移使旋转坐标系的 (0,0) 落在新的左上角。
        val drawW: Float
        val drawH: Float
        val tx: Float
        val ty: Float
        if (degrees == 90f || degrees == -90f) {
            drawW = areaHeight
            drawH = areaWidth
            tx = (areaWidth - areaHeight) / 2f
            ty = (areaHeight - areaWidth) / 2f
        } else {
            drawW = areaWidth
            drawH = areaHeight
            tx = 0f
            ty = 0f
        }
        val placed = config.copy(
            position = com.watermark.camera.data.model.WatermarkPosition.BOTTOM_LEFT,
            customX = null,
            customY = null
        )
        val m = measure(
            drawW, drawH, placed, locationText, timeMs, timeBadge,
            previewMode = previewMode,
        )
        canvas.save()
        canvas.rotate(degrees, areaWidth / 2f, areaHeight / 2f)
        canvas.translate(tx, ty)
        if (m != null) drawCard(canvas, m, placed, locationText, timeMs, timeBadge, previewMode)
        canvas.restore()
        return m
    }

    /**
     * 陀螺仪「跟重力贴边」——与 OrientationHelper 注释一致：
     * - PORTRAIT: 底边
     * - LANDSCAPE_LEFT (x>0, 顺时针 90°): **右边**
     * - LANDSCAPE_RIGHT (x<0, 逆时针 90°): **左边**
     * - UPSIDE_DOWN: 顶边
     *
     * 开启陀螺仪时忽略 customX/Y（拖拽坐标），始终跟重力；
     * 关闭陀螺仪后才使用用户拖拽/角落设定。
     *
     * 成片请传 PORTRAIT：bitmap 已转正，重力底 = 图底 → BOTTOM_*。
     */
    fun applyGravityEdge(
        config: WatermarkConfig,
        orientation: OrientationHelper.DeviceOrientation
    ): WatermarkConfig {
        // 手动拖动过的位置优先（P5 所见即所得 / §4.5 手动位置不受默认锚点影响）
        if (config.customX != null && config.customY != null) return config
        if (!config.useGyroscope) return config
        // 开启陀螺仪：强制跟重力，清掉拖拽坐标，避免卡在旧位置
        val preferRight = config.position == WatermarkPosition.TOP_RIGHT ||
            config.position == WatermarkPosition.BOTTOM_RIGHT
        val pos = when (orientation) {
            OrientationHelper.DeviceOrientation.PORTRAIT,
            OrientationHelper.DeviceOrientation.UNKNOWN ->
                if (preferRight) WatermarkPosition.BOTTOM_RIGHT else WatermarkPosition.BOTTOM_LEFT
            OrientationHelper.DeviceOrientation.LANDSCAPE_LEFT ->
                // 顺时针 90°：右侧朝下 → 贴右边缘
                if (preferRight) WatermarkPosition.TOP_RIGHT else WatermarkPosition.BOTTOM_RIGHT
            OrientationHelper.DeviceOrientation.LANDSCAPE_RIGHT ->
                // 逆时针 90°：左侧朝下 → 贴左边缘
                if (preferRight) WatermarkPosition.TOP_LEFT else WatermarkPosition.BOTTOM_LEFT
            OrientationHelper.DeviceOrientation.UPSIDE_DOWN ->
                if (preferRight) WatermarkPosition.TOP_RIGHT else WatermarkPosition.TOP_LEFT
        }
        return config.copy(position = pos, customX = null, customY = null)
    }

    fun measure(
        areaWidth: Float,
        areaHeight: Float,
        config: WatermarkConfig,
        locationText: String,
        timeMs: Long = System.currentTimeMillis(),
        timeBadge: String = "",
        previewMode: Boolean = false
    ): CardMetrics? {
        if (areaWidth <= 1f || areaHeight <= 1f) return null
        val short = minOf(areaWidth, areaHeight)
        val scale = (short / BASE_SHORT).coerceIn(0.32f, 1.5f)
        val user = config.clampedFontScale().coerceIn(MIN_RENDER_SCALE, MAX_RENDER_SCALE)
        // The proposal uses one compact, image-first mark rather than a form
        // card.  Keep all dimensions in short-edge units so the preview and
        // burn-in paths remain geometrically isomorphic (M1 contract).
        // 28–30px at the 1080px reference size keeps the proposal's body text
        // legible while the 3.4em clock lands around 90px.
        val body = (22f * scale * user).coerceIn(13f, 48f)
        val content = stampContent(config, locationText, timeMs, timeBadge, previewMode)
        if (config.template == WatermarkTemplate.INFO_STRIP || config.template == WatermarkTemplate.WORK_ORDER) {
            return measureCompact(config, content, areaWidth, areaHeight, body)
        }
        val timeSize = body * 3.4f
        val secondarySize = body * 0.92f
        val locationSize = body
        val noteSize = body * 0.94f
        val detailSize = body * 0.9f
        val badgeSize = body * 0.72f
        val gap = body * 0.62f
        val lineGap = body * 0.24f
        val inset = body * 1.05f
        val style = stampStyle(config.template)

        textPaint.typeface = baseTypeface(config)
        textPaint.textSize = timeSize
        val timeW = textPaint.measureText(content.time)
        textPaint.textSize = secondarySize
        val secondaryW = maxOf(
            textPaint.measureText(content.date ?: ""),
            textPaint.measureText(content.weekday ?: ""),
        ) + (if (content.hasDate) body * 0.84f else 0f)
        textPaint.textSize = locationSize
        val locationW = content.location?.let { textPaint.measureText(it) } ?: 0f
        textPaint.textSize = noteSize
        val noteW = content.note?.let { textPaint.measureText(it) } ?: 0f
        textPaint.textSize = detailSize
        val detailW = content.details.maxOfOrNull { textPaint.measureText(it) } ?: 0f
        textPaint.textSize = badgeSize
        val badgeW = content.badge?.let { textPaint.measureText(it) } ?: 0f

        val maxW = areaWidth * MAX_CARD_W_RATIO
        val headlineW = if (style == StampStyle.LIGHT) {
            maxOf(timeW, secondaryW)
        } else {
            timeW + gap + secondaryW
        }
        val contentW = maxOf(headlineW, locationW, noteW, detailW, badgeW)
        val width = if (style == StampStyle.FIELD_CARD) {
            (contentW + inset * 2f).coerceIn(minOf(body * 14f, maxW), maxW)
        } else {
            contentW.coerceIn(minOf(body * 12f, maxW), maxW)
        }
        val drawableW = (width - if (style == StampStyle.FIELD_CARD) inset * 2f else 0f)
            .coerceAtLeast(body * 4f)
        val maxLineW = drawableW
        val locationLines = content.location?.let { wrapLines(it, maxLineW, locationSize) } ?: emptyList()
        val noteLines = content.note?.let { wrapLines(it, maxLineW, noteSize) } ?: emptyList()
        val detailLines = content.details.flatMap { wrapLines(it, maxLineW, detailSize) }
        val secondaryH = if (content.hasDate) secondarySize * 2f + lineGap else 0f
        val locationH = if (locationLines.isEmpty()) 0f else locationLines.size * (locationSize * 1.25f)
        val noteH = if (noteLines.isEmpty()) 0f else noteLines.size * (noteSize * 1.25f)
        val detailH = if (detailLines.isEmpty()) 0f else detailLines.size * (detailSize * 1.24f)
        val badgeH = if (content.badge == null) 0f else badgeSize * 1.3f
        val timeH = if (style == StampStyle.LIGHT) timeSize * 1.1f else maxOf(timeSize, secondaryH)
        var height = timeH
        if (content.location != null) height += body * 0.24f + locationH
        if (content.note != null) height += body * 0.30f + noteH
        if (detailH > 0f) height += body * 0.22f + detailH
        if (badgeH > 0f) height += body * 0.18f + badgeH
        if (style == StampStyle.FIELD_CARD) height += body * 1.45f
        else height += body * 0.24f

        val radius = if (style == StampStyle.FIELD_CARD) body * 0.48f else body * 0.18f
        val paddingH = if (style == StampStyle.FIELD_CARD) inset else body * 0.05f
        val paddingV = if (style == StampStyle.FIELD_CARD) body * 0.65f else body * 0.05f
        val (left, top) = resolveOrigin(config, areaWidth, areaHeight, width, height)
        val lines = buildList {
            add(LineSpec(content.time, bold = true, scale = timeSize / body))
            content.date?.let { add(LineSpec(it)) }
            content.weekday?.let { add(LineSpec(it)) }
            content.location?.let { add(LineSpec(it)) }
            content.note?.let { add(LineSpec(it)) }
            content.details.forEach { add(LineSpec(it)) }
            content.badge?.let { add(LineSpec(it)) }
        }
        return CardMetrics(
            left = left,
            top = top,
            width = width,
            height = height,
            paddingH = paddingH,
            paddingV = paddingV,
            fontSize = body,
            lineSpacing = lineGap,
            radius = radius,
            lines = lines,
        )
    }

    private fun estimateLabelCol(rows: List<Row>, body: Float): Float {
        textPaint.textSize = body * 0.95f
        var col = body * 3.2f
        for (r in rows) col = maxOf(col, textPaint.measureText(r.label))
        return col + body * 0.3f
    }

    /** 按宽度拆行，保证地址等长文本完整显示 */
    private fun wrapLines(text: String, maxW: Float, textSize: Float): List<String> {
        if (text.isEmpty()) return listOf("—")
        textPaint.textSize = textSize
        if (textPaint.measureText(text) <= maxW) return listOf(text)
        val lines = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            var j = i + 1
            var lastOk = i + 1
            while (j <= text.length) {
                val chunk = text.substring(i, j)
                if (textPaint.measureText(chunk) <= maxW) {
                    lastOk = j
                    j++
                } else break
            }
            if (lastOk <= i) lastOk = (i + 1).coerceAtMost(text.length)
            lines.add(text.substring(i, lastOk))
            i = lastOk
            if (lines.size >= 6) { // 最多 6 行，防止极端长串撑爆
                if (i < text.length) {
                    val last = lines.removeLast()
                    lines.add(last) // 已完整切分到 lastOk
                }
                break
            }
        }
        return lines.ifEmpty { listOf(text) }
    }

    private val compactPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    private fun measureCompact(
        config: WatermarkConfig,
        content: StampContent,
        areaWidth: Float,
        areaHeight: Float,
        body: Float,
    ): CardMetrics {
        val workOrder = config.template == WatermarkTemplate.WORK_ORDER
        val clock = if (config.isFieldHidden(FIELD_TIME)) "" else {
            listOfNotNull(content.date, content.time).joinToString(" ")
        }
        val location = content.location.orEmpty()
        val rows = buildList {
            if (workOrder) {
                val title = config.projectName.trim().ifEmpty { "工单记录" }
                add(LineSpec(title, bold = true, scale = 1.22f))
                listOf(clock, location).filter(String::isNotBlank).joinToString(" · ")
                    .takeIf(String::isNotBlank)?.let { add(LineSpec(it, scale = .94f)) }
                config.remark.trim().takeIf { it.isNotBlank() && it != title }
                    ?.let { add(LineSpec(it, scale = .90f)) }
            } else {
                // The first two entries are the two sides of the same row.
                add(LineSpec(clock, bold = true))
                add(LineSpec(location.ifBlank { config.projectName.trim() }))
            }
            content.badge?.let { add(LineSpec(it, scale = .82f)) }
        }
        val width = areaWidth * if (workOrder) .62f else .91f
        val inset = minOf(body * .7f, width * .12f)
        val lineCount = if (workOrder) rows.size else rows.size - 1
        val height = minOf(body * (1.5f * lineCount + .76f), areaHeight * .8f)
        val fontSize = minOf(body, height / (1.5f * lineCount + .76f))
        val (left, top) = resolveOrigin(config, areaWidth, areaHeight, width, height)
        return CardMetrics(left, top, width, height, inset, fontSize * .38f, fontSize,
            fontSize * .2f, fontSize * if (workOrder) .4f else .15f, rows)
    }

    private fun drawCompact(canvas: Canvas, m: CardMetrics, config: WatermarkConfig) {
        val workOrder = config.template == WatermarkTemplate.WORK_ORDER
        val rect = RectF(m.left, m.top, m.left + m.width, m.top + m.height)
        fillPaint.style = Paint.Style.FILL
        fillPaint.shader = null
        val opacity = config.clampedTransparency()
        fillPaint.color = withAlpha(config.template.backgroundColor, opacity)
        canvas.drawRoundRect(rect, m.radius, m.radius, fillPaint)
        val x = m.left + m.paddingH
        val right = m.left + m.width - m.paddingH
        val usable = (right - x).coerceAtLeast(0f)
        val advance = m.fontSize * 1.5f
        val y = m.top + m.paddingV + m.fontSize * 1.17f
        fun draw(line: LineSpec, position: Float, baseline: Float, width: Float, align: Paint.Align) {
            compactPaint.color = Color.WHITE
            compactPaint.alpha = (255f * opacity).toInt()
            compactPaint.typeface = Typeface.create(baseTypeface(config), if (line.bold) Typeface.BOLD else Typeface.NORMAL)
            compactPaint.textSize = m.fontSize * line.scale
            compactPaint.textAlign = align
            val short = TextUtils.ellipsize(line.text.replace(Regex("[\\r\\n]+"), " "), compactPaint,
                width.coerceAtLeast(0f), TextUtils.TruncateAt.END)
            canvas.drawText(short.toString(), position, baseline, compactPaint)
        }
        if (workOrder) {
            m.lines.forEachIndexed { i, line -> draw(line, x, y + i * advance, usable, Paint.Align.LEFT) }
        } else {
            val clock = m.lines[0]
            val place = m.lines[1]
            val gap = if (clock.text.isNotBlank() && place.text.isNotBlank()) m.paddingH else 0f
            val clockWidth = if (place.text.isBlank()) usable else (usable - gap) * .46f
            draw(clock, x, y, clockWidth, Paint.Align.LEFT)
            val placeWidth = if (clock.text.isBlank()) usable else usable - clockWidth - gap
            draw(place, right, y, placeWidth, Paint.Align.RIGHT)
            m.lines.drop(2).forEachIndexed { i, line -> draw(line, right, y + (i + 1) * advance, usable, Paint.Align.RIGHT) }
        }
    }

    private fun drawCard(
        canvas: Canvas,
        m: CardMetrics,
        config: WatermarkConfig,
        locationText: String,
        timeMs: Long,
        timeBadge: String = "",
        previewMode: Boolean = false
    ) {
        if (config.template == WatermarkTemplate.INFO_STRIP || config.template == WatermarkTemplate.WORK_ORDER) {
            drawCompact(canvas, m, config)
            return
        }
        val content = stampContent(config, locationText, timeMs, timeBadge, previewMode)
        val style = stampStyle(config.template)
        val body = m.fontSize
        val timeSize = body * if (style == StampStyle.LIGHT) 2.8f else 3.4f
        val secondarySize = body * 0.92f
        val locationSize = body
        val noteSize = body * 0.94f
        val detailSize = body * 0.9f
        val badgeSize = body * 0.72f
        val contentLeft = m.left + if (style == StampStyle.FIELD_CARD) m.paddingH else 0f
        val contentRight = m.left + m.width - if (style == StampStyle.FIELD_CARD) m.paddingH else 0f
        val maxTextW = (contentRight - contentLeft).coerceAtLeast(body * 4f)
        var y = m.top + if (style == StampStyle.FIELD_CARD) m.paddingV else 0f

        // 现场样式是提案中唯一的底板：深色、半透明、短圆角，并带一根
        // 细而圆的黄色竖条。这里不借用旧 CardSkinCatalog，避免把旧卡片
        // 的斜切表头带入新定案。
        if (style == StampStyle.FIELD_CARD) {
            val rect = RectF(m.left, m.top, m.left + m.width, m.top + m.height)
            fillPaint.style = Paint.Style.FILL
            fillPaint.shader = null
            fillPaint.color = withAlpha(0xFF08141D.toInt(), config.transparency * 0.76f)
            canvas.drawRoundRect(rect, m.radius, m.radius, fillPaint)
            fillPaint.color = 0xFFFFDA79.toInt()
            val barW = body * 0.13f
            val barRect = RectF(
                m.left,
                m.top + body * 0.12f,
                m.left + barW,
                m.top + m.height - body * 0.12f,
            )
            canvas.drawRoundRect(barRect, barW, barW, fillPaint)
        }

        textPaint.typeface = Typeface.create(baseTypeface(config), Typeface.BOLD)
        textPaint.textSize = timeSize
        textPaint.color = 0xFFFFFFFF.toInt()
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.setShadowLayer(body * 0.16f, 0f, body * 0.05f, 0xA614252C.toInt())

        if (style == StampStyle.LIGHT) {
            canvas.drawText(content.time, contentLeft, y + timeSize, textPaint)
            y += timeSize * 1.08f
            content.date?.let {
                textPaint.typeface = baseTypeface(config)
                textPaint.textSize = secondarySize
                canvas.drawText(it, contentLeft, y + secondarySize, textPaint)
                y += secondarySize + m.lineSpacing
            }
            content.weekday?.let {
                textPaint.textSize = secondarySize
                canvas.drawText(it, contentLeft + body, y + secondarySize, textPaint)
                y += secondarySize * 1.15f
            }
        } else {
            val timeBaseline = y + timeSize
            canvas.drawText(content.time, contentLeft, timeBaseline, textPaint)
            val secondaryX = contentLeft + textPaint.measureText(content.time) + body * 0.62f
            val barX = secondaryX - body * 0.68f
            if (content.hasDate) {
                fillPaint.color = 0xFFFFDA79.toInt()
                fillPaint.style = Paint.Style.FILL
                canvas.drawRoundRect(
                    RectF(barX, y + body * 0.22f, barX + body * 0.16f, y + secondarySize * 1.78f),
                    body * 0.08f,
                    body * 0.08f,
                    fillPaint,
                )
            }
            textPaint.typeface = baseTypeface(config)
            textPaint.textSize = secondarySize
            content.date?.let {
                canvas.drawText(it, secondaryX, y + secondarySize, textPaint)
                content.weekday?.let { weekday ->
                    canvas.drawText(weekday, secondaryX, y + secondarySize * 2.05f, textPaint)
                }
            }
            y += maxOf(timeSize, if (content.hasDate) secondarySize * 2.05f else secondarySize) + body * 0.18f
        }

        textPaint.typeface = baseTypeface(config)
        textPaint.textSize = locationSize
        content.location?.let { location ->
            y += body * 0.24f
            val lines = wrapLines(location, maxTextW, locationSize)
            lines.forEach { line ->
                canvas.drawText(line, contentLeft, y + locationSize, textPaint)
                y += locationSize * 1.25f
            }
        }

        content.note?.let { note ->
            y += body * 0.30f
            if (style == StampStyle.FIELD_CARD) {
                fillPaint.style = Paint.Style.STROKE
                fillPaint.strokeWidth = maxOf(1f, body * 0.045f)
                fillPaint.color = 0x99FFFFFF.toInt()
                canvas.drawLine(contentLeft, y, contentRight, y, fillPaint)
                fillPaint.style = Paint.Style.FILL
                y += body * 0.35f
            }
            textPaint.textSize = noteSize
            val placeholder = note.startsWith(PLACEHOLDER_PREFIX)
            textPaint.color = if (placeholder) PLACEHOLDER_COLOR else 0xFFFFFFFF.toInt()
            wrapLines(note, maxTextW, noteSize).forEach { line ->
                canvas.drawText(line, contentLeft, y + noteSize, textPaint)
                if (placeholder && previewMode) {
                    drawDashedLine(
                        canvas,
                        contentLeft,
                        y + noteSize + noteSize * 0.22f,
                        contentLeft + textPaint.measureText(line),
                    )
                }
                y += noteSize * 1.25f
            }
        }

        if (content.details.isNotEmpty()) {
            y += body * 0.22f
            textPaint.textSize = detailSize
            textPaint.color = 0xE6FFFFFF.toInt()
            content.details.flatMap { wrapLines(it, maxTextW, detailSize) }.forEach { line ->
                canvas.drawText(line, contentLeft, y + detailSize, textPaint)
                y += detailSize * 1.24f
            }
        }

        content.badge?.let { badge ->
            y += body * 0.18f
            val badgeStyle = badgeStyleFor(timeBadge)
            textPaint.textSize = badgeSize
            textPaint.color = badgeStyle.color
            textPaint.typeface = baseTypeface(config)
            canvas.drawText(badge, contentLeft, y + badgeSize, textPaint)
            y += badgeSize * 1.3f
        }
        textPaint.clearShadowLayer()
        textPaint.textAlign = Paint.Align.LEFT
    }

    /** 时间来源徽标的三态样式：可信时间=绿勾、离线推算=琥珀时钟、设备时间=红色警示。 */
    private data class BadgeStyle(val color: Int, val glyph: String)

    private fun badgeStyleFor(timeBadge: String): BadgeStyle = when {
        timeBadge.contains("可信时间") -> BadgeStyle(0xFF4ADE80.toInt(), "✓")
        timeBadge.contains("离线推算") -> BadgeStyle(0xFFFBBF24.toInt(), "◴")
        timeBadge.contains("设备时间") -> BadgeStyle(0xFFF87171.toInt(), "⚠")
        else -> BadgeStyle(0xCCFFFFFF.toInt(), "·")
    }

    private fun drawLogo(canvas: Canvas, t: WatermarkTemplate, cx: Float, cy: Float, r: Float) {
        iconPaint.style = Paint.Style.FILL
        iconPaint.color = 0x33FFFFFF
        canvas.drawCircle(cx, cy, r, iconPaint)
        iconPaint.color = 0xFFFFFFFF.toInt()
        iconPaint.strokeWidth = maxOf(1.4f, r * 0.11f)
        iconPaint.strokeCap = Paint.Cap.ROUND
        iconPaint.strokeJoin = Paint.Join.ROUND
        val p = Path()
        when (t) {
            WatermarkTemplate.PROPERTY_INSPECTION -> {
                p.moveTo(cx, cy - r * 0.7f)
                p.lineTo(cx + r * 0.55f, cy - r * 0.35f)
                p.lineTo(cx + r * 0.45f, cy + r * 0.25f)
                p.quadTo(cx, cy + r * 0.75f, cx - r * 0.45f, cy + r * 0.25f)
                p.lineTo(cx - r * 0.55f, cy - r * 0.35f)
                p.close()
                canvas.drawPath(p, iconPaint)
            }
            WatermarkTemplate.DUTY -> {
                canvas.drawCircle(cx, cy - r * 0.28f, r * 0.28f, iconPaint)
                p.addOval(RectF(cx - r * 0.45f, cy + r * 0.05f, cx + r * 0.45f, cy + r * 0.7f), Path.Direction.CW)
                canvas.drawPath(p, iconPaint)
            }
            WatermarkTemplate.ENGINEERING -> {
                canvas.drawArc(RectF(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.25f), 180f, 180f, true, iconPaint)
                canvas.drawRect(cx - r * 0.65f, cy + r * 0.05f, cx + r * 0.65f, cy + r * 0.28f, iconPaint)
            }
            WatermarkTemplate.ATTENDANCE -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawRoundRect(RectF(cx - r * 0.5f, cy - r * 0.4f, cx + r * 0.5f, cy + r * 0.5f), r * 0.1f, r * 0.1f, iconPaint)
                canvas.drawLine(cx - r * 0.5f, cy - r * 0.1f, cx + r * 0.5f, cy - r * 0.1f, iconPaint)
                iconPaint.style = Paint.Style.FILL
                canvas.drawCircle(cx - r * 0.18f, cy + r * 0.18f, r * 0.08f, iconPaint)
                canvas.drawCircle(cx + r * 0.18f, cy + r * 0.18f, r * 0.08f, iconPaint)
            }
            WatermarkTemplate.EVIDENCE -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawRoundRect(RectF(cx - r * 0.55f, cy - r * 0.35f, cx + r * 0.55f, cy + r * 0.4f), r * 0.12f, r * 0.12f, iconPaint)
                canvas.drawCircle(cx, cy + r * 0.02f, r * 0.22f, iconPaint)
                iconPaint.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy + r * 0.02f, r * 0.1f, iconPaint)
            }
            else -> {
                val s = r * 0.28f
                val g = r * 0.12f
                canvas.drawRoundRect(RectF(cx - s - g, cy - s - g, cx - g, cy - g), s * 0.2f, s * 0.2f, iconPaint)
                canvas.drawRoundRect(RectF(cx + g, cy - s - g, cx + s + g, cy - g), s * 0.2f, s * 0.2f, iconPaint)
                canvas.drawRoundRect(RectF(cx - s - g, cy + g, cx - g, cy + s + g), s * 0.2f, s * 0.2f, iconPaint)
                canvas.drawRoundRect(RectF(cx + g, cy + g, cx + s + g, cy + s + g), s * 0.2f, s * 0.2f, iconPaint)
            }
        }
    }

    private fun buildRows(
        config: WatermarkConfig,
        locationText: String,
        timeMs: Long,
        previewMode: Boolean = false
    ): List<Row> {
        val tmpl = config.template
        val rows = mutableListOf<Row>()
        // 日期行可关（编辑面板「显示日期」开关）
        if (config.showDate) {
            rows.add(Row("日期: ", formatDateOnly(config.timeStyle, timeMs), isTime = false))
        }
        if (config.showLocation) {
            rows.add(Row("地点: ", locationText.ifBlank { "定位中…" }))
        }
        for (f in TemplateFormCatalog.specOf(tmpl).editable) {
            if (f.key == "wm_name") continue
            // 用户隐藏的字段不画，但值仍保留在配置里
            if (config.isFieldHidden(f.key)) continue
            val v = TemplateFormCatalog.readField(config, tmpl, f.key)
            val shown = when {
                v.isNotBlank() -> v
                previewMode -> PLACEHOLDER_PREFIX + f.label
                else -> "—"
            }
            rows.add(Row("${f.label}: ", shown))
        }
        return rows
    }

    /** 预览用虚线占位下划线。 */
    private fun drawDashedLine(canvas: Canvas, startX: Float, y: Float, endX: Float) {
        val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PLACEHOLDER_COLOR
            strokeWidth = maxOf(1f, textPaint.textSize * 0.06f)
            style = Paint.Style.STROKE
            pathEffect = android.graphics.DashPathEffect(
                floatArrayOf(textPaint.textSize * 0.25f, textPaint.textSize * 0.2f), 0f
            )
        }
        canvas.drawLine(startX, y, endX, y, dash)
    }

    /**
     * 正文/标题字体的基础 Typeface，由用户选择的字体族决定。
     */
    private fun baseTypeface(config: WatermarkConfig): Typeface =
        when (config.resolvedFontFamily()) {
            com.watermark.camera.data.model.WatermarkFont.MONO -> Typeface.MONOSPACE
            com.watermark.camera.data.model.WatermarkFont.SERIF -> Typeface.SERIF
            com.watermark.camera.data.model.WatermarkFont.SYSTEM -> Typeface.DEFAULT
        }

    private fun formatTime(style: TimeStyle, timeMs: Long): String {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(timeMs))
        val hm = when (style) {
            TimeStyle.FLIP_CALENDAR -> SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(timeMs))
            TimeStyle.RETRO_SLASH -> toHanDigits(SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(timeMs)))
            else -> SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(timeMs))
        }
        return if (style == TimeStyle.RETRO_SLASH) {
            toHanDigits(d.replace("-", "")) + " " + hm
        } else "$d $hm"
    }

    private fun formatTimeOnly(style: TimeStyle, timeMs: Long): String {
        return when (style) {
            TimeStyle.FLIP_CALENDAR -> SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(timeMs))
            TimeStyle.RETRO_SLASH -> toHanDigits(SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(timeMs)))
            else -> SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(timeMs))
        }
    }

    /** Proposal clock: hour and minute only; the source badge carries trust state. */
    private fun formatStampTime(style: TimeStyle, timeMs: Long): String {
        val value = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(timeMs))
        return if (style == TimeStyle.RETRO_SLASH) toHanDigits(value) else value
    }

    /** Proposal date uses dots (2026.12.14), unlike the legacy row formatter. */
    private fun formatStampDate(style: TimeStyle, timeMs: Long): String {
        val value = SimpleDateFormat("yyyy.MM.dd", Locale.CHINA).format(Date(timeMs))
        return if (style == TimeStyle.RETRO_SLASH) toHanDigits(value) else value
    }

    private fun formatWeekday(timeMs: Long): String =
        SimpleDateFormat("EEEE", Locale.CHINA).format(Date(timeMs))

    private fun formatDateOnly(style: TimeStyle, timeMs: Long): String {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(timeMs))
        return if (style == TimeStyle.RETRO_SLASH) toHanDigits(d) else d
    }

    private fun toHanDigits(s: String): String {
        val map = charArrayOf('〇', '一', '二', '三', '四', '五', '六', '七', '八', '九')
        val sb = StringBuilder()
        for (c in s) {
            when (c) {
                in '0'..'9' -> sb.append(map[c - '0'])
                ':' -> sb.append('：')
                '-' -> sb.append('－')
                '/' -> sb.append('／')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun typefaceFor(style: TimeStyle): Typeface = when (style) {
        TimeStyle.DIGITAL_TUBE -> Typeface.MONOSPACE
        TimeStyle.FLIP_CALENDAR -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        TimeStyle.RETRO_SLASH -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        else -> Typeface.DEFAULT_BOLD
    }

    /** 顶部栏右侧大号时间（数字样式） */
    private fun drawHeaderTime(
        canvas: Canvas,
        style: TimeStyle,
        timeMs: Long,
        right: Float,
        cy: Float,
        fontSize: Float
    ) {
        val timeStr = formatTimeOnly(style, timeMs)
        val tp = textPaint
        tp.textAlign = Paint.Align.RIGHT
        when (style) {
            TimeStyle.DIGITAL_TUBE -> {
                tp.typeface = Typeface.MONOSPACE
                tp.color = 0xFF00E676.toInt()
                tp.textSize = fontSize * 1.35f
                canvas.drawText(timeStr, right, cy + fontSize * 0.35f, tp)
            }
            TimeStyle.FLIP_CALENDAR -> {
                // 翻页块
                val digitH = fontSize * 1.15f
                val digitW = fontSize * 0.72f
                val gap = fontSize * 0.08f
                var x = right
                for (i in timeStr.length - 1 downTo 0) {
                    val ch = timeStr[i].toString()
                    if (ch == ":") {
                        tp.color = 0xFFFFFFFF.toInt()
                        tp.textSize = fontSize * 0.9f
                        tp.typeface = Typeface.DEFAULT_BOLD
                        canvas.drawText(":", x, cy + fontSize * 0.2f, tp)
                        x -= fontSize * 0.35f
                        continue
                    }
                    val left = x - digitW
                    fillPaint.color = 0xFF1A1A1A.toInt()
                    canvas.drawRoundRect(RectF(left, cy - digitH * 0.55f, x, cy + digitH * 0.45f), 6f, 6f, fillPaint)
                    fillPaint.color = 0xFF333333.toInt()
                    canvas.drawRect(left, cy - 1f, x, cy + 1f, fillPaint)
                    tp.color = 0xFFFFFFFF.toInt()
                    tp.textSize = fontSize * 0.85f
                    tp.typeface = Typeface.DEFAULT_BOLD
                    tp.textAlign = Paint.Align.CENTER
                    canvas.drawText(ch, (left + x) / 2f, cy + fontSize * 0.28f, tp)
                    tp.textAlign = Paint.Align.RIGHT
                    x = left - gap
                }
            }
            TimeStyle.RETRO_SLASH -> {
                tp.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                tp.color = 0xFFFFFFFF.toInt()
                tp.textSize = fontSize * 1.05f
                canvas.drawText(timeStr, right, cy + fontSize * 0.35f, tp)
            }
            else -> {
                tp.typeface = Typeface.DEFAULT_BOLD
                tp.color = 0xFFFFFFFF.toInt()
                tp.textSize = fontSize * 1.45f
                canvas.drawText(timeStr, right, cy + fontSize * 0.35f, tp)
            }
        }
        tp.textAlign = Paint.Align.LEFT
    }


    private fun withAlpha(color: Int, a01: Float): Int {
        val a = (a01.coerceIn(0.25f, 1f) * 255).toInt().coerceIn(50, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }

    private fun resolveOrigin(
        config: WatermarkConfig,
        areaWidth: Float,
        areaHeight: Float,
        cardWidth: Float,
        cardHeight: Float
    ): Pair<Float, Float> {
        val short = minOf(areaWidth, areaHeight)
        val edge = short * EDGE_RATIO
        val bottomEdge = short * BOTTOM_EDGE_RATIO
        val maxL = (areaWidth - cardWidth - edge * 2f).coerceAtLeast(0f)
        val maxT = (areaHeight - cardHeight - edge).coerceAtLeast(0f)
        val cx = config.customX
        val cy = config.customY
        if (cx != null && cy != null) {
            // 手动位置：四边 12dp 安全距，归一化坐标与预览完全一致
            val dragMaxT = (areaHeight - cardHeight - edge * 2f).coerceAtLeast(0f)
            return (edge + cx.coerceIn(0f, 1f) * maxL) to (edge + cy.coerceIn(0f, 1f) * dragMaxT)
        }
        return when (config.position) {
            WatermarkPosition.TOP_LEFT -> edge to edge
            WatermarkPosition.TOP_RIGHT -> (edge + maxL) to edge
            WatermarkPosition.BOTTOM_RIGHT -> (edge + maxL) to (edge + maxT)
            WatermarkPosition.CENTER -> (edge + maxL / 2f) to (edge + maxT / 2f)
            // 默认锚点：左下，距底 = 60dp（给变焦芯片让位）
            else -> edge to (areaHeight - cardHeight - bottomEdge).coerceAtLeast(edge)
        }
    }

}
