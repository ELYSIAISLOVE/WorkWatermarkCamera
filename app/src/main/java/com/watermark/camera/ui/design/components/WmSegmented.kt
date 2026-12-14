package com.watermark.camera.ui.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace

/**
 * 分段控件（HIG Segmented Control）。
 *
 * 段数 2–4；整体圆角 full；选中段用白底/主色文字，容器用 surfaceVariant。
 * 段高 ≥44dp，整段可点，语义上声明 selected。
 */
@Composable
fun WmSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = WmTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = WmSize.control)
            .clip(RoundedCornerShape(WmRadius.full))
            .background(colors.surfaceVariant)
            .padding(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WmSize.control)
                    .clip(RoundedCornerShape(WmRadius.full))
                    .then(
                        if (isSelected) {
                            Modifier
                                .background(colors.surfaceRaised)
                                .border(1.dp, colors.outline, RoundedCornerShape(WmRadius.full))
                        } else {
                            Modifier
                        }
                    )
                    .clickable(enabled = enabled, role = Role.Tab) { onSelect(index) }
                    .semantics(mergeDescendants = true) { selected = isSelected }
                    .padding(horizontal = WmSpace.x2),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        !enabled -> colors.onSurfaceDisabled
                        isSelected -> colors.primaryText
                        else -> colors.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
