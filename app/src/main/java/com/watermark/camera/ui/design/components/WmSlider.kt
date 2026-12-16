package com.watermark.camera.ui.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace

/**
 * 带标题与数值的滑块（透明度、字号、拼图间距都用它）。
 *
 * 行高 ≥56dp，滑块本体热区 ≥48dp；数值用等宽感的右对齐文本，
 * 拖动过程中读屏通过 stateDescription 感知当前值（Compose Slider 自带 progress 语义）。
 */
@Composable
fun WmSliderRow(
    title: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    fineStep: Float? = null,
) {
    val colors = WmTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = WmSize.rowMin)
            .padding(vertical = WmSpace.x1),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WmSpace.x1),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) colors.onSurface else colors.onSurfaceDisabled,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (fineStep == null) 48.dp else 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val current = value.coerceIn(valueRange.start, valueRange.endInclusive)
            if (fineStep != null) {
                FineStepButton("−", "减少$title", enabled && current > valueRange.start) {
                    onValueChange((current - fineStep).coerceAtLeast(valueRange.start))
                    onValueChangeFinished?.invoke()
                }
            }
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "$title $valueText" },
                enabled = enabled,
                valueRange = valueRange,
                steps = steps,
                onValueChangeFinished = onValueChangeFinished,
                colors = SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.surfaceVariant,
                    disabledThumbColor = colors.onSurfaceDisabled,
                    disabledActiveTrackColor = colors.outline,
                    disabledInactiveTrackColor = colors.surfaceVariant,
                ),
            )
            if (fineStep != null) {
                FineStepButton("+", "增加$title", enabled && current < valueRange.endInclusive) {
                    onValueChange((current + fineStep).coerceAtMost(valueRange.endInclusive))
                    onValueChangeFinished?.invoke()
                }
            }
        }
    }
}

@Composable
private fun FineStepButton(
    symbol: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = WmSize.touchTarget)
            .semantics { contentDescription = description },
    ) { Text(symbol) }
}
