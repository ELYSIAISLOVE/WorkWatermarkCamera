package com.watermark.camera.ui.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace

/** 卡片：分组内容的唯一容器，圆角 large + 1dp 描边，不投影（HIG 偏好轻描边）。 */
@Composable
fun WmCard(
    modifier: Modifier = Modifier,
    padding: androidx.compose.foundation.layout.PaddingValues =
        androidx.compose.foundation.layout.PaddingValues(WmSpace.x4),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = WmTheme.colors
    val base = modifier
        .clip(RoundedCornerShape(WmRadius.large))
        .background(colors.surfaceRaised)
    val clickable = if (onClick != null) {
        base.clickable(role = Role.Button, onClick = onClick)
    } else {
        base
    }
    Column(
        modifier = clickable.padding(padding),
        content = content,
    )
}

/** 分组标题：小号字 + 次级色，读屏按 heading 跳读。 */
@Composable
fun WmSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    val colors = WmTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = WmSpace.x1, vertical = WmSpace.x2)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/**
 * 列表行：最小高度 56dp，左侧图标 + 标题/副标题 + 右侧值/箭头。
 * 整行可点，读屏合并为一个节点（B-16）。
 */
@Composable
fun WmListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    leading: Painter? = null,
    leadingTint: androidx.compose.ui.graphics.Color = WmTheme.colors.onSurfaceVariant,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = WmTheme.colors
    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = WmSize.rowMin)
        .then(
            if (onClick != null && enabled) {
                Modifier.clickable(role = Role.Button, onClick = onClick)
            } else {
                Modifier
            }
        )
        .padding(horizontal = WmSpace.x4, vertical = WmSpace.x3)
        .semantics(mergeDescendants = true) { }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(
                painter = leading,
                contentDescription = null,
                modifier = Modifier.size(WmSize.icon),
                tint = if (enabled) leadingTint else colors.onSurfaceDisabled,
            )
            Spacer(Modifier.width(WmSpace.x3))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) colors.onSurface else colors.onSurfaceDisabled,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (value != null) {
            Spacer(Modifier.width(WmSpace.x2))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(WmSpace.x2))
            trailing()
        }
    }
}

/** 行间分隔线：左缩进与文字对齐（图标存在时 56dp）。 */
@Composable
fun WmDivider(
    modifier: Modifier = Modifier,
    startIndent: androidx.compose.ui.unit.Dp = WmSpace.x4,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startIndent)
            .height(WmSpace.divider)
            .background(WmTheme.colors.outline),
    )
}

/** 空状态：96dp 图标 + 标题 + 说明 + 可选行动按钮。 */
@Composable
fun WmEmptyState(
    icon: Painter,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = WmTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(WmSpace.x8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            modifier = Modifier.size(WmSize.emptyIcon),
            tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(WmSpace.x4))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(WmSpace.x2))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(WmSpace.x5))
            WmSecondaryButton(
                text = actionLabel,
                onClick = onAction,
                modifier = Modifier.fillMaxWidth(0.6f),
            )
        }
    }
}
