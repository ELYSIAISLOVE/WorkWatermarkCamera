package com.watermark.camera.ui.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.util.Haptics
import androidx.compose.ui.platform.LocalView

/**
 * 筛选/选择胶囊（模板条、网格列数、字体风格都用它）。
 * 选中态用主色填充 + 主色文字，未选中用 surfaceVariant，靠明暗对比而非阴影区分。
 */
@Composable
fun WmChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: Painter? = null,
    enabled: Boolean = true,
    minHeight: Dp = WmSize.templateChip,
    contentDescription: String? = null,
) {
    val colors = WmTheme.colors
    val view = LocalView.current
    val bg = when {
        !enabled -> colors.surfaceVariant.copy(alpha = 0.5f)
        selected -> colors.primaryContainer
        else -> colors.surfaceVariant
    }
    val fg = when {
        !enabled -> colors.onSurfaceDisabled
        selected -> colors.primaryText
        else -> colors.onSurface
    }
    Row(
        modifier = modifier
            .heightIn(min = maxOf(minHeight, WmSize.control))
            .clip(RoundedCornerShape(WmRadius.full))
            .background(bg)
            .then(
                if (selected) Modifier.border(1.dp, colors.primary, RoundedCornerShape(WmRadius.full))
                else Modifier
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription ?: text,
            ) {
                Haptics.confirm(view)
                onClick()
            }
            .padding(horizontal = WmSpace.x4, vertical = WmSpace.x2)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leading != null) {
            Icon(
                painter = leading,
                contentDescription = null,
                modifier = Modifier.size(WmSize.iconBadge),
                tint = fg,
            )
            Spacer(Modifier.width(WmSpace.x1))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 只读状态胶囊（"可信时间""已定位"），不可点击。 */
@Composable
fun WmStatusPill(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = WmTheme.colors.onSurfaceVariant,
    background: Color = WmTheme.colors.surfaceVariant,
    leading: Painter? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .heightIn(min = WmSize.controlMin)
            .clip(RoundedCornerShape(WmRadius.full))
            .background(background)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier
            )
            .padding(horizontal = WmSpace.x3, vertical = WmSpace.x1)
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(
                painter = leading,
                contentDescription = null,
                modifier = Modifier.size(WmSize.iconBadge),
                tint = tint,
            )
            Spacer(Modifier.width(WmSpace.x1))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}
