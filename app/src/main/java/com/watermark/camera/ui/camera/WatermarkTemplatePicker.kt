package com.watermark.camera.ui.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.watermark.camera.data.model.TimeStyle
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.watermark.WatermarkRenderer
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import java.util.Calendar
import java.util.GregorianCalendar

@Composable
internal fun WatermarkTemplatePicker(
    current: WatermarkTemplate,
    timeStyle: TimeStyle,
    onSelect: (WatermarkTemplate) -> Unit,
) {
    val templates = remember { WatermarkTemplate.menuEntries() }
    val colors = WatermarkSheetPalette
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val compactLayout = maxWidth < 230.dp || LocalDensity.current.fontScale >= 1.3f
        if (compactLayout) {
            Column(verticalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                templates.forEach { template ->
                    TemplateCard(
                        template, timeStyle, template == current, { onSelect(template) },
                        Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            // Keep the approved three-card strip. Extra templates don't push controls down.
            val cardWidth = (maxWidth - WmSpace.x2 * 2f) / 3f
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
            ) {
                templates.forEach { template ->
                    TemplateCard(template, timeStyle, template == current, { onSelect(template) },
                        Modifier.width(cardWidth))
                }
            }
        }
    }
    Text(
        text = if (current !in templates) "正在使用：${current.displayName}（旧版） · 缩略图为示例"
            else "左右滑动看更多 · 实际效果请看取景框",
        style = WmTypography.labelMedium,
        color = colors.muted,
        modifier = Modifier.padding(top = WmSpace.x2),
    )
}

@Composable
private fun TemplateCard(
    template: WatermarkTemplate,
    timeStyle: TimeStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = WatermarkSheetPalette
    val shape = RoundedCornerShape(WmRadius.medium)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.selected else colors.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.accent else colors.outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(WmSpace.x2),
        verticalArrangement = Arrangement.spacedBy(WmSpace.x1),
    ) {
        TemplateThumbnail(template, timeStyle)
        Text(
            text = template.displayName,
            style = WmTypography.labelMedium,
            color = colors.text,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (selected) "已选用" else when (template) {
                WatermarkTemplate.PROPERTY_INSPECTION -> "突出时间"
                WatermarkTemplate.DUTY -> "深色底卡"
                WatermarkTemplate.ENGINEERING -> "突出日期"
                else -> template.description
            },
            style = WmTypography.labelMedium,
            color = if (selected) colors.accent else colors.muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TemplateThumbnail(template: WatermarkTemplate, timeStyle: TimeStyle) {
    val renderer = remember { WatermarkRenderer() }
    // All tiles use the same fictional data; never show live location or stored notes here.
    val sample = remember(template, timeStyle) {
        WatermarkConfig(
            template = template,
            timeStyle = timeStyle,
            projectName = "巡检记录",
            remark = "例行检查",
            transparency = 1f,
            useGyroscope = false,
        )
    }
    val timeMs = remember { GregorianCalendar(2026, Calendar.JUNE, 18, 9, 41).timeInMillis }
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
private const val SAMPLE_LOCATION = "示例地点"
