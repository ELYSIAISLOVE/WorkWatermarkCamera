package com.watermark.camera.ui.camera

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.watermark.camera.R
import com.watermark.camera.domain.repository.FlashMode
import com.watermark.camera.ui.common.PhotoLocator
import com.watermark.camera.ui.common.rememberPhotoThumbnail
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.WmViewfinderColors
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import com.watermark.camera.util.Haptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.watermark.camera.ui.guide.GuideStep
import com.watermark.camera.ui.guide.guideTarget

private val OverlayChip = Color(0x99000000)

@Composable
fun CameraTopControls(
    vertical: Boolean,
    hasFlash: Boolean,
    flashMode: FlashMode,
    onToggleFlash: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    projectName: String? = null,
    onOpenProjects: (() -> Unit)? = null,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val span = if (vertical) maxHeight else maxWidth
        val compact = span < 224.dp
        if (onOpenProjects != null) {
            val projectLabel = projectName ?: "项目"
            CameraAction(R.drawable.ic_ui_project, projectLabel,
                if (projectName == null) "选择工作项目" else "当前项目：$projectName，点按切换",
                onOpenProjects, Modifier.align(Alignment.Center).widthIn(max = when {
                    compact -> 48.dp
                    vertical -> 68.dp
                    else -> 108.dp
                }), compact)
        }
        if (hasFlash) {
            CameraAction(
                R.drawable.ic_camera_flash, flashLabel(flashMode), "闪光灯，点按切换",
                onToggleFlash, Modifier.align(when {
                    !vertical -> Alignment.CenterStart
                    else -> Alignment.BottomCenter
                }), compact,
            )
        }
        CameraAction(
            R.drawable.ic_ui_settings, "设置", "设置", onOpenSettings,
            Modifier.align(when {
                !vertical -> Alignment.CenterEnd
                else -> Alignment.TopCenter
            }), compact,
        )
    }
}

@Composable
private fun CameraAction(
    icon: Int, label: String?, description: String, onClick: () -> Unit, modifier: Modifier,
    compact: Boolean = false,
) {
    val ink = WmTheme.colors.onSurface
    val target = if (compact) 48.dp else 56.dp
    Column(
        modifier = modifier.sizeIn(minWidth = target, minHeight = target)
            .clip(RoundedCornerShape(WmRadius.medium))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(26.dp), tint = ink)
        if (label != null && !compact) {
            Text(label, style = WmTypography.labelSmall, color = ink,
                modifier = Modifier.cameraLabelTurn(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun CameraStatusCapsule(
    locationText: String,
    timeBadge: String,
    onLocationClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = WmSize.touchTarget)
            .clip(RoundedCornerShape(WmRadius.full))
            .background(OverlayChip)
            .clickable(role = Role.Button, onClickLabel = "选择水印地点", onClick = onLocationClick)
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
            color = WmViewfinderColors.overlayOn,
            modifier = Modifier.weight(1f, fill = false).cameraLabelTurn(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (timeBadge.isNotEmpty()) {
            Text(
                text = timeBadge,
                style = WmTypography.labelSmall,
                color = WmViewfinderColors.overlayOn,
                modifier = Modifier.cameraLabelTurn(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 首次拖动提示：出现在水印下方，4 秒后自动收起，不拦截手势。 */
@Composable
fun DragHintBubble(visible: Boolean, modifier: Modifier = Modifier) {
    if (!visible) return
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(WmRadius.full))
            .background(OverlayChip)
            .padding(horizontal = WmSpace.x3, vertical = WmSpace.x2),
    ) {
        Text(
            text = "拖动水印卡片可调整位置",
            style = WmTypography.labelMedium,
            color = WmViewfinderColors.overlayOn,
            modifier = Modifier.cameraLabelTurn(),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CaptureRow(
    vertical: Boolean,
    recentUri: String?,
    canCapture: Boolean,
    onOpenGallery: () -> Unit,
    onOpenRecent: (String) -> Unit,
    onCapture: () -> Unit,
    onWatermark: () -> Unit,
    modifier: Modifier = Modifier,
    onGalleryBounds: ((Rect) -> Unit)? = null,
    onGalleryImage: ((String, ImageBitmap?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val resolved by produceState<Pair<String, String?>?>(null, recentUri, context) {
        value = recentUri?.let { uri -> uri to withContext(Dispatchers.IO) { PhotoLocator.resolve(context, uri) } }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thumbnailSize = if (onGalleryImage != null) with(density) { 256.toDp() } else WmSize.thumb
    val recentPath = resolved?.takeIf { it.first == recentUri }?.second
    val thumb = rememberPhotoThumbnail(path = recentPath, width = thumbnailSize, height = thumbnailSize)
    val thumbnail = remember(thumb) { thumb?.asImageBitmap() }
    val galleryImageListener by androidx.compose.runtime.rememberUpdatedState(onGalleryImage)
    androidx.compose.runtime.LaunchedEffect(recentUri, thumbnail) {
        recentUri?.let { galleryImageListener?.invoke(it, thumbnail) }
    }
    val captureGuide = Modifier.guideTarget(GuideStep.CAPTURE)
    val albumGuide = Modifier.guideTarget(GuideStep.GALLERY)
    val watermarkGuide = Modifier.guideTarget(GuideStep.WATERMARK)
    val albumColors = WmTheme.colors
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        // Protect all three hit targets in either direction, including narrow split-screen.
        val span = if (vertical) maxHeight else maxWidth
        val compact = span < 176.dp
        val actionTarget = if (compact) 48.dp else 56.dp
        val shutterTouch = captureShutterTouch(span.value, WmSize.shutterTouch.value, actionTarget.value).dp
        ShutterButton(
            enabled = canCapture,
            onClick = onCapture,
            modifier = Modifier.align(Alignment.Center).size(shutterTouch).then(captureGuide),
            touchSize = shutterTouch,
        )
        Box(
            modifier = Modifier
                .align(when {
                    !vertical -> Alignment.CenterStart
                        else -> Alignment.BottomCenter
                })
                .size(WmSize.touchTarget)
                .then(albumGuide)
                .then(if (onGalleryBounds == null) Modifier else Modifier.onGloballyPositioned {
                    onGalleryBounds(it.boundsInRoot())
                })
                .clip(RoundedCornerShape(WmRadius.medium))
                .border(1.dp, albumColors.outline, RoundedCornerShape(WmRadius.medium))
                .background(albumColors.surfaceVariant)
                .combinedClickable(
                    role = Role.Button,
                    onClick = onOpenGallery,
                    onLongClickLabel = "查看刚拍的照片",
                    onLongClick = recentUri?.let { uri -> { onOpenRecent(uri) } },
                )
                .semantics { contentDescription = "打开相册" },
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(WmSize.thumb),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_photo),
                    contentDescription = null,
                    tint = albumColors.onSurfaceVariant,
                    modifier = Modifier.size(WmSize.icon),
                )
            }
        }
        CameraAction(
            R.drawable.ic_camera_stamp, "水印", "选择水印样式", onWatermark,
            Modifier.align(when {
                !vertical -> Alignment.CenterEnd
                else -> Alignment.TopCenter
            }).then(watermarkGuide),
            compact = compact,
        )
    }
}

/** 快门：72dp 环 + 56dp 内圈，热区 88dp；按下缩到 92%，走 motion.short。 */
@Composable
fun ShutterButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    touchSize: Dp = WmSize.shutterTouch,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shutterColor = WmTheme.colors.onSurface
    val motion = WmTheme.motion
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && motion.press > 0) 0.91f else 1f,
        animationSpec = motion.spec(if (pressed) motion.press else motion.short),
        label = "shutterScale",
    )
    Box(
        modifier = modifier
            .size(touchSize)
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
                .size(minOf(WmSize.shutterRing, touchSize - 8.dp))
                .alpha(if (enabled) 1f else 0.4f)
                .border(3.dp, shutterColor, CircleShape)
                .padding(6.dp),
        ) {
            Box(Modifier.matchParentSize()
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .background(shutterColor, CircleShape))
        }
    }
}

internal fun flashLabel(mode: FlashMode): String = when (mode) {
    FlashMode.AUTO -> "自动"
    FlashMode.ON -> "开启"
    FlashMode.TORCH -> "常亮"
    FlashMode.OFF -> "关闭"
}
