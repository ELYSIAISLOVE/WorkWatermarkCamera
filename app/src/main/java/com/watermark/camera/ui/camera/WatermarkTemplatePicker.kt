package com.watermark.camera.ui.camera

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.watermark.WatermarkRenderer
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import java.util.Calendar
import java.util.GregorianCalendar

@Composable
internal fun WatermarkTemplatePicker(
    current: WatermarkTemplate,
    onSelect: (WatermarkTemplate) -> Unit,
) {
    val templates = remember { WatermarkTemplate.menuEntries() }
    val colors = watermarkSheetPalette()
    val largeText = LocalDensity.current.fontScale >= 1.3f
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val readableWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val cardCount = when {
            readableWidth < 185.dp -> 1
            readableWidth < 290.dp -> 2
            else -> 3
        }
        val cardWidth = (maxWidth - WmSpace.x2 * (cardCount - 1).toFloat()) / cardCount.toFloat()
        val selected = current.activeDesign()
        val scroll = rememberLazyListState(initialFirstVisibleItemIndex =
            templates.indexOf(selected).coerceIn(0, templates.size - cardCount))
        val motion = WmTheme.motion
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val selectedIndex = templates.indexOf(selected).coerceAtLeast(0)
        // Animate in content coordinates. The actual scroll offset is applied in draw,
        // so a swipe never causes the selection outline to chase the moving cards.
        val outlineIndex by animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = motion.spec(motion.short),
            label = "watermarkSelectedCard",
        )
        Box {
            LazyRow(state = scroll, horizontalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                items(templates, key = { it.name }) { template ->
                    TemplateCard(template, template == selected, { onSelect(template) }, Modifier.width(cardWidth), largeText)
                }
            }
            Canvas(Modifier.matchParentSize()) {
                val slot = cardWidth.roundToPx() + WmSpace.x2.roundToPx()
                val stroke = 2.dp.toPx()
                // Round with the same pixel rule as LazyRow. Half-stroke inset avoids clipping.
                val width = cardWidth.roundToPx()
                val leading = (outlineIndex - scroll.firstVisibleItemIndex) * slot - scroll.firstVisibleItemScrollOffset
                val left = if (rtl) size.width - leading - width else leading
                val outlineWidth = width - stroke
                if (outlineWidth > 0 && size.height > stroke && left > -slot && left < size.width) {
                    clipRect {
                        drawRoundRect(
                            color = colors.accentControl,
                            topLeft = Offset(left + stroke / 2f, stroke / 2f),
                            size = Size(outlineWidth, size.height - stroke),
                            cornerRadius = CornerRadius(WmRadius.medium.toPx()),
                            style = Stroke(stroke),
                        )
                    }
                }
            }
        }
    }
    Text(
        text = "共 ${templates.size} 款 · 左右滑动查看更多，实际效果请看取景框",
        style = WmTypography.labelMedium,
        color = colors.muted,
        modifier = Modifier.padding(top = WmSpace.x2),
    )
}

@Composable
private fun TemplateCard(
    template: WatermarkTemplate,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    largeText: Boolean,
) {
    val colors = watermarkSheetPalette()
    val shape = RoundedCornerShape(WmRadius.medium)
    val motion = WmTheme.motion
    val fill by animateColorAsState(
        targetValue = if (selected) colors.selected else colors.surface,
        animationSpec = motion.spec(motion.short),
        label = "watermarkCardFill",
    )
    Column(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, colors.outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(WmSpace.x2),
        verticalArrangement = Arrangement.spacedBy(WmSpace.x1),
    ) {
        TemplateThumbnail(template)
        Text(
            text = template.displayName,
            style = WmTypography.labelMedium,
            color = colors.text,
            minLines = if (largeText) 2 else 1,
            maxLines = if (largeText) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (selected) "✓ 已选用" else template.description,
            style = WmTypography.labelMedium,
            color = if (selected) colors.accentText else colors.muted,
            minLines = if (largeText) 2 else 1,
            maxLines = if (largeText) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TemplateThumbnail(template: WatermarkTemplate) {
    val context = LocalContext.current.applicationContext
    val renderer = remember(context) { WatermarkRenderer(context) }
    // All tiles use the same fictional data; never show live location or stored notes here.
    val sample = remember(template) {
        WatermarkConfig(
            template = template,
            customTitle = when (template) {
                WatermarkTemplate.B1_DATE_TAB, WatermarkTemplate.B3_FADE, WatermarkTemplate.B5_DIGITAL -> "现场记录"
                WatermarkTemplate.A3_PAPER, WatermarkTemplate.A4_DOCUMENT, WatermarkTemplate.B2_INDUSTRIAL,
                WatermarkTemplate.B4_WHITE_PIN -> "设备巡检"
                else -> ""
            },
            showLocation = template.scenarioStock != null || template in listOf(WatermarkTemplate.A2_GRADIENT, WatermarkTemplate.A6_LOCATION),
            transparency = 1f,
            useGyroscope = false,
        )
    }
    val timeMs = remember { GregorianCalendar(2026, Calendar.DECEMBER, 17, 8, 42).timeInMillis }
    val metrics = remember(renderer, sample, timeMs) {
        renderer.measure(SAMPLE_WIDTH, SAMPLE_HEIGHT, sample, SAMPLE_LOCATION, timeMs)
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(WmRadius.small)),
    ) {
        drawRect(Brush.linearGradient(listOf(Color(0xFF3A454C), Color(0xFF1B252C))))
        val bounds = metrics ?: return@Canvas
        val inset = WmSpace.x1.toPx()
        val scale = minOf(
            (size.width - inset * 2) / bounds.width.coerceAtLeast(1f),
            (size.height - inset * 2) / bounds.height.coerceAtLeast(1f),
        )
        if (scale <= 0f) return@Canvas
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val save = native.save()
            try {
                native.translate((size.width - bounds.width * scale) / 2, (size.height - bounds.height * scale) / 2)
                native.scale(scale, scale)
                native.translate(-bounds.left, -bounds.top)
                renderer.draw(native, SAMPLE_WIDTH, SAMPLE_HEIGHT, sample, SAMPLE_LOCATION, timeMs = timeMs)
            } finally {
                native.restoreToCount(save)
            }
        }
    }
}

private const val SAMPLE_WIDTH = 960f
private const val SAMPLE_HEIGHT = 720f
private const val SAMPLE_LOCATION = "东莞 · 大朗"
