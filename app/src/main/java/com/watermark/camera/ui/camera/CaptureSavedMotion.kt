package com.watermark.camera.ui.camera

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Both ends contain the actual photo, so even a non-camera aspect ratio is never cropped. */
internal fun savedPhotoBounds(preview: Rect, album: Rect, fraction: Float, photoWidth: Int, photoHeight: Int): Rect {
    val t = fraction.coerceIn(0f, 1f)
    val w = photoWidth.coerceAtLeast(1).toFloat()
    val h = photoHeight.coerceAtLeast(1).toFloat()
    val initial = minOf(preview.width / w, preview.height / h)
    val end = minOf(album.width * .82f / w, album.height * .82f / h, initial)
    fun mix(a: Float, b: Float) = a + (b - a) * t
    val center = Offset(
        mix(preview.center.x, album.center.x),
        mix(preview.center.y, album.center.y) -
            sin(t * Math.PI.toFloat()) * minOf(preview.width, preview.height) * .055f,
    )
    val width = w * mix(initial, end)
    val height = h * mix(initial, end)
    return Rect(center.x - width / 2, center.y - height / 2, center.x + width / 2, center.y + height / 2)
}

/** The album's own sampled bitmap is reused for the flight; never decode the full-resolution JPEG here. */
@Composable
internal fun CaptureSavedMotion(
    receipt: String?,
    photo: ImageBitmap?,
    preview: Rect?,
    album: Rect?,
    modifier: Modifier = Modifier,
) {
    val motion = WmTheme.motion
    val accent = WmTheme.colors.primary
    val phase = remember { Animatable(2f) }
    val latestPhoto by rememberUpdatedState(photo)
    var shownPhoto by remember { mutableStateOf<ImageBitmap?>(null) }
    var canvasOrigin by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(receipt) {
        phase.snapTo(2f)
        shownPhoto = null
        if (receipt == null || motion.medium <= 0) return@LaunchedEffect
        // A rapid next save cancels this one rather than queuing full-screen flyovers.
        val resolved = latestPhoto ?: withTimeoutOrNull((motion.long + motion.medium).toLong()) {
            snapshotFlow { latestPhoto }.first { it != null }
        }
        try {
            shownPhoto = resolved
            if (resolved != null) {
                phase.snapTo(0f)
                phase.animateTo(1f, tween(motion.medium, easing = LinearEasing))
            }
            phase.snapTo(1f)
            phase.animateTo(2f, tween(motion.short, easing = LinearEasing))
        } finally {
            shownPhoto = null
        }
    }
    Canvas(modifier.onGloballyPositioned { canvasOrigin = it.positionInRoot() }) {
        drawSavedReceiptFrame(phase.value, shownPhoto, preview, album, canvasOrigin, accent)
    }
}

internal fun DrawScope.drawSavedReceiptFrame(
    time: Float,
    image: ImageBitmap?,
    preview: Rect?,
    album: Rect?,
    canvasOrigin: Offset,
    accent: Color,
) {
    val target = album ?: return
    if (time >= 2f || target.width <= 0f || target.height <= 0f) return
    val localTarget = target.translate(-canvasOrigin)
    if (time >= 1f) {
        val fade = (2f - time).coerceIn(0f, 1f)
        drawRoundRect(
            color = Color.White.copy(alpha = .22f * fade),
            topLeft = localTarget.topLeft,
            size = localTarget.size,
            cornerRadius = CornerRadius(9.dp.toPx()),
        )
        drawRoundRect(
            color = accent.copy(alpha = .8f * fade),
            topLeft = localTarget.topLeft + Offset(1.dp.toPx(), 1.dp.toPx()),
            size = Size((localTarget.width - 2.dp.toPx()).coerceAtLeast(0f),
                (localTarget.height - 2.dp.toPx()).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(8.dp.toPx()),
            style = Stroke(1.5.dp.toPx()),
        )
    } else if (image != null && preview != null && preview.width > 0f && preview.height > 0f) {
        val rect = savedPhotoBounds(
            preview.translate(-canvasOrigin), localTarget, FastOutSlowInEasing.transform(time),
            image.width, image.height,
        )
        drawImage(
            image = image,
            dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
            dstSize = IntSize(rect.width.roundToInt().coerceAtLeast(1), rect.height.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Medium,
        )
    }
}
