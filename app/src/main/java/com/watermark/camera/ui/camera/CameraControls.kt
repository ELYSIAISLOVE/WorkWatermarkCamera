package com.watermark.camera.ui.camera

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.watermark.camera.R
import com.watermark.camera.domain.repository.FlashMode
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.ui.common.rememberPhotoThumbnail
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.WmViewfinderColors
import com.watermark.camera.ui.design.components.WmChip
import com.watermark.camera.ui.design.components.WmIconButton
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import com.watermark.camera.util.Haptics

/** 取景区浮层底色：恒定半透明黑，跟随内容自动反色，不做主题切换。 */
private val OverlayChip = Color(0x59000000)

@Composable
fun CameraTopControls(
    hasFlash: Boolean,
    flashMode: FlashMode,
    onToggleFlash: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = WmSpace.x3, vertical = WmSpace.x1),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WmIconButton(
            icon = painterResource(R.drawable.ic_ui_photo),
            contentDescription = "打开相册",
            onClick = onOpenGallery,
            tint = WmViewfinderColors.overlayOn,
            container = OverlayChip,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
            if (hasFlash) {
                WmIconButton(
                    icon = painterResource(flashIconRes(flashMode)),
                    contentDescription = "闪光灯：${flashLabel(flashMode)}，点按切换",
                    onClick = onToggleFlash,
                    tint = WmViewfinderColors.overlayOn,
                    container = OverlayChip,
                )
            }
            WmIconButton(
                icon = painterResource(R.drawable.ic_ui_settings),
                contentDescription = "设置",
                onClick = onOpenSettings,
                tint = WmViewfinderColors.overlayOn,
                container = OverlayChip,
            )
        }
    }
}

@Composable
fun CameraStatusCapsule(
    locationText: String,
    timeBadge: String,
    modifier: Modifier = Modifier,
) {
    val colors = WmTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(WmRadius.full))
            .background(OverlayChip)
            .padding(horizontal = WmSpace.x3, vertical = WmSpace.x2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_ui_location),
            contentDescription = null,
            tint = WmViewfinderColors.overlayOnSecondary,
            modifier = Modifier.size(WmSize.iconSmall),
        )
        Text(
            text = locationText,
            style = WmTypography.labelMedium,
            color = colors.overlayOn,
            modifier = Modifier.width(180.dp),
        )
        if (timeBadge.isNotEmpty()) {
            Text(
                text = timeBadge,
                style = WmTypography.labelSmall,
                color = colors.overlayOnSecondary,
            )
        }
    }
}

/** 首次拖动提示：出现在水印下方，4 秒后自动收起，不拦截手势。 */
@Composable
fun DragHintBubble(visible: Boolean, modifier: Modifier = Modifier) {
    if (!visible) return
    val colors = WmTheme.colors
    Text(
        text = "拖动水印卡片可调整位置",
        style = WmTypography.labelMedium,
        color = colors.overlayOn,
        modifier = modifier
            .clip(RoundedCornerShape(WmRadius.full))
            .background(OverlayChip)
            .padding(horizontal = WmSpace.x3, vertical = WmSpace.x2),
    )
}

@Composable
fun ZoomChips(
    ratio: Float,
    min: Float,
    max: Float,
    onSelect: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (max <= min + 0.05f) return
    val options = remember(min, max) {
        buildList {
            add(1f)
            if (max >= 2f) add(2f)
            if (max >= 3f) add(3f)
            add(max)
        }.distinct().filter { it >= min - 0.05f && it <= max + 0.05f }
    }
    if (options.size < 2) return
    val nearest = options.minByOrNull { kotlin.math.abs(it - ratio) } ?: 1f
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
    ) {
        options.forEach { option ->
            WmChip(
                text = formatZoom(option),
                selected = option == nearest,
                onClick = { onSelect(option) },
                minHeight = WmSize.zoomChip,
                contentDescription = "变焦 ${formatZoom(option)}",
            )
        }
    }
}

@Composable
fun TemplateStrip(
    current: WatermarkTemplate,
    onSelect: (WatermarkTemplate) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
    ) {
        WatermarkTemplate.menuEntries().forEach { template ->
            WmChip(
                text = template.displayName,
                selected = template == current,
                onClick = { onSelect(template) },
            )
        }
        WmChip(
            text = "编辑水印",
            selected = false,
            onClick = onEdit,
            leading = painterResource(R.drawable.ic_ui_edit),
        )
    }
}

@Composable
fun CaptureRow(
    recentPath: String?,
    canCapture: Boolean,
    onOpenGallery: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WmTheme.colors
    val thumb = rememberPhotoThumbnail(path = recentPath, width = WmSize.thumb, height = WmSize.thumb)
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        ShutterButton(
            enabled = canCapture,
            onClick = onCapture,
            modifier = Modifier.align(Alignment.Center),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = WmSpace.x6)
                .size(WmSize.thumb)
                .clip(RoundedCornerShape(WmRadius.medium))
                .background(OverlayChip)
                .clickable(role = Role.Button, onClick = onOpenGallery)
                .semantics { contentDescription = "最近照片，打开相册" },
            contentAlignment = Alignment.Center,
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(WmSize.thumb),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_photo),
                    contentDescription = null,
                    tint = colors.overlayOnSecondary,
                    modifier = Modifier.size(WmSize.icon),
                )
            }
        }
    }
}

/** 快门：72dp 环 + 56dp 内圈，热区 88dp；按下缩到 92%，走 motion.short。 */
@Composable
fun ShutterButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = tween(WmTheme.motion.short),
        label = "shutterScale",
    )
    Box(
        modifier = modifier
            .size(WmSize.shutterTouch)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    Haptics.confirm(view)
                    onClick()
                },
            )
            .semantics {
                contentDescription = "拍摄"
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(WmSize.shutterRing)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .alpha(if (enabled) 1f else 0.4f)
                .border(3.dp, WmViewfinderColors.overlayOn, CircleShape)
                .padding(6.dp)
                .background(WmViewfinderColors.overlayOn, CircleShape),
        )
    }
}

internal fun flashIconRes(mode: FlashMode): Int = when (mode) {
    FlashMode.AUTO -> R.drawable.ic_ui_flash_auto
    FlashMode.ON, FlashMode.TORCH -> R.drawable.ic_ui_flash_on
    FlashMode.OFF -> R.drawable.ic_ui_flash_off
}

internal fun flashLabel(mode: FlashMode): String = when (mode) {
    FlashMode.AUTO -> "自动"
    FlashMode.ON -> "开启"
    FlashMode.TORCH -> "常亮"
    FlashMode.OFF -> "关闭"
}

internal fun formatZoom(ratio: Float): String {
    val rounded = kotlin.math.round(ratio * 10f) / 10f
    return if (rounded == kotlin.math.floor(rounded.toDouble()).toFloat()) {
        "${rounded.toInt()}x"
    } else {
        "${rounded}x"
    }
}
