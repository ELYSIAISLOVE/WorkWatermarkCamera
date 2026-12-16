package com.watermark.camera.ui.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmAlpha
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.util.Haptics

/**
 * 按钮族（docs/16 §3.2）。
 *
 * 统一约束：高度 ≥50dp（HIG 44pt 之上留余量）、圆角 large、点击即触感确认，
 * 文案用 labelLarge（16sp），不做按压缩放动画（高频交互不加动效）。
 */

@Composable
fun WmPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Painter? = null,
    busy: Boolean = false,
) {
    val colors = WmTheme.colors
    val view = LocalView.current
    val clickable = enabled && !busy
    Row(
        modifier = modifier
            .heightIn(min = WmSize.buttonHeight)
            .fillMaxWidth()
            .clip(RoundedCornerShape(WmRadius.large))
            .background(if (clickable) colors.primary else colors.primary.copy(alpha = WmAlpha.disabled))
            .clickable(
                enabled = clickable,
                role = Role.Button,
                onClickLabel = text,
            ) {
                Haptics.confirm(view)
                onClick()
            }
            .padding(horizontal = WmSpace.x5, vertical = WmSpace.x3)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (busy) stateDescription = "处理中"
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(WmSize.iconSmall),
                strokeWidth = 2.dp,
                color = colors.onPrimary,
            )
            Spacer(Modifier.width(WmSpace.x2))
        } else if (icon != null) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(WmSize.iconSmall),
                tint = colors.onPrimary,
            )
            Spacer(Modifier.width(WmSpace.x2))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun WmSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Painter? = null,
) {
    val colors = WmTheme.colors
    val view = LocalView.current
    Row(
        modifier = modifier
            .heightIn(min = WmSize.buttonHeight)
            .clip(RoundedCornerShape(WmRadius.large))
            .background(colors.surfaceVariant)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = text) {
                Haptics.confirm(view)
                onClick()
            }
            .padding(horizontal = WmSpace.x5, vertical = WmSpace.x3),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(WmSize.iconSmall),
                tint = if (enabled) colors.onSurface else colors.onSurfaceDisabled,
            )
            Spacer(Modifier.width(WmSpace.x2))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) colors.onSurface else colors.onSurfaceDisabled,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun WmTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = WmTheme.colors.primaryText,
) {
    val view = LocalView.current
    Box(
        modifier = modifier
            .sizeIn(minWidth = WmSize.touchTarget, minHeight = WmSize.control)
            .clip(RoundedCornerShape(WmRadius.medium))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = text) {
                Haptics.confirm(view)
                onClick()
            }
            .padding(horizontal = WmSpace.x3, vertical = WmSpace.x2),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) tint else WmTheme.colors.onSurfaceDisabled,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/**
 * 图标按钮：视觉尺寸可控（默认 44dp），点击热区恒定 ≥48dp。
 * 取景器里的白色图标靠 tint 传入 overlayOn，不要另做一套控件。
 */
@Composable
fun WmIconButton(
    icon: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = WmTheme.colors.onSurface,
    container: Color = Color.Transparent,
    enabled: Boolean = true,
    selected: Boolean = false,
    size: Dp = WmSize.control,
    haptic: Boolean = true,
) {
    val view = LocalView.current
    Box(
        modifier = modifier
            .sizeIn(minWidth = WmSize.touchTarget, minHeight = WmSize.touchTarget)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
                if (selected) stateDescription = "已开启"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (enabled) container else Color.Transparent)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = contentDescription,
                ) {
                    if (haptic) Haptics.confirm(view)
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(WmSize.icon),
                tint = if (enabled) tint else tint.copy(alpha = WmAlpha.disabled),
            )
        }
    }
}

/**
 * 取景器专用胶囊按钮（"更多""切换镜头"这类叠在预览上的控件）。
 * 深色半透明底 + 白色内容，保证任何画面下都有对比度。
 */
@Composable
fun WmOverlayCapsule(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    contentDescription: String? = null,
) {
    val colors = WmTheme.colors
    val view = LocalView.current
    Row(
        modifier = modifier
            .heightIn(min = WmSize.touchTarget)
            .clip(RoundedCornerShape(WmRadius.full))
            .background(Color(0x66000000))
            .border(1.dp, colors.overlayOutline, RoundedCornerShape(WmRadius.full))
            .clickable(role = Role.Button, onClickLabel = contentDescription ?: text) {
                Haptics.confirm(view)
                onClick()
            }
            .padding(horizontal = WmSpace.x4, vertical = WmSpace.x2)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(WmSize.iconSmall),
                tint = colors.overlayOn,
            )
            Spacer(Modifier.width(WmSpace.x1))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = colors.overlayOn,
            maxLines = 1,
        )
    }
}

/** Compact icon and visible label; the label supplies the sole accessibility description. */
@Composable
internal fun WmActionButton(
    text: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
    ) {
        WmActionLabel(icon, text)
    }
}

@Composable
internal fun WmActionLabel(@DrawableRes icon: Int, text: String) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(5.dp))
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
