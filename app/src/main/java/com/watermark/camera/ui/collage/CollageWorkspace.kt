package com.watermark.camera.ui.collage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.watermark.camera.data.collage.CollageRect
import com.watermark.camera.data.collage.SheetResult
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.drawPhotoSelectionMarker
import kotlin.math.roundToInt

/** The displayed raster and touch geometry come from the same sheet renderer. */
@Composable
internal fun CollageWorkspace(
    result: SheetResult,
    paths: List<String>,
    selected: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onMove: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val select by rememberUpdatedState(onSelect)
    val move by rememberUpdatedState(onMove)
    var source by remember(result, enabled) { mutableIntStateOf(-1) }
    var finger by remember(result, enabled) { mutableStateOf(Offset.Zero) }
    val image = remember(result.bitmap) { result.bitmap.asImageBitmap() }
    val accent = WmTheme.colors.primary
    BoxWithConstraints(modifier.background(WmTheme.colors.surfaceVariant).clipToBounds()) {
        val ratio = image.width.toFloat() / image.height
        // On wide phones/tablets prefer a comfortable readable column over a wall of pixels.
        val density = LocalDensity.current
        // Protect Compose's packed constraints for pathological source aspect ratios.
        val heightLimit = with(density) { 24_000.toDp() }
        val imageWidth = minOf(maxWidth, maxOf(380.dp, maxHeight * ratio), 840.dp, heightLimit * ratio)
        val imageHeight = imageWidth / ratio
        val topPadding = maxOf(0.dp, (maxHeight - imageHeight) / 2)
        val widthPx = with(density) { imageWidth.roundToPx().toFloat() }.coerceAtLeast(1f)
        val heightPx = with(density) { imageHeight.roundToPx().toFloat() }.coerceAtLeast(1f)
        val viewportHeight = constraints.maxHeight.toFloat()
        val x = ((constraints.maxWidth - widthPx) / 2f).roundToInt().toFloat()
        val y = with(density) { topPadding.roundToPx().toFloat() }

        fun slotAt(p: Offset, imageOnly: Boolean): Int {
            val sx = (p.x - x) / widthPx
            val sy = (p.y - y + scroll.value) / heightPx
            return result.slots.indexOfFirst { (if (imageOnly) it.photo else it.slot).contains(sx, sy) }
        }
        val edge = minOf(with(density) { 54.dp.toPx() }, viewportHeight / 4f)
        val maxSpeed = with(density) { 460.dp.toPx() }
        LaunchedEffect(source, viewportHeight, edge, maxSpeed) {
            if (source >= 0 && edge > 0) {
                var frame = withFrameNanos { it }
                while (source >= 0) {
                    val now = withFrameNanos { it }
                    val elapsed = ((now - frame) / 1_000_000_000f).coerceIn(0f, .04f)
                    frame = now
                    val distance = collageDragEdgeFactor(finger.y, viewportHeight, edge) * maxSpeed * elapsed
                    if (distance != 0f) scroll.scrollBy(distance)
                }
            }
        }
        val gestures = if (!enabled) Modifier else Modifier
            .pointerInput(result, paths, x, y, widthPx, heightPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val index = slotAt(down.position, imageOnly = true)
                    val from = paths.getOrNull(index) ?: return@awaitEachGesture
                    val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    try {
                        while (true) {
                            // Once the long press wins, consume before vertical scroll. Sliding
                            // before this timeout remains regular scrolling, never selection.
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == held.id } ?: break
                            if (event.changes.any { it.id != held.id && it.pressed }) break
                            finger = change.position
                            if (paths.size > 1 && source < 0 && change.pressed &&
                                (finger - held.position).getDistance() >= viewConfiguration.touchSlop) {
                                source = index
                            }
                            change.consume()
                            if (!change.pressed) {
                                if (source >= 0) {
                                    val to = paths.getOrNull(slotAt(finger, imageOnly = false))
                                    if (to != null && from != to) move(from, to)
                                }
                                select(from)
                                break
                            }
                        }
                    } finally {
                        source = -1
                    }
                }
            }
        Box(Modifier.fillMaxSize().then(gestures)) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = topPadding),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.requiredSize(imageWidth, imageHeight)) {
                    Image(image, "拼图预览；长按松手选中，长按后拖动排序", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    Canvas(Modifier.fillMaxSize()) {
                        val target = if (source >= 0) slotAt(finger, imageOnly = false) else -1
                        fun outline(rect: CollageRect, stroke: Float, alpha: Float, shade: Float = 0f) {
                            val pos = Offset(rect.left * size.width, rect.top * size.height)
                            val area = Size((rect.right - rect.left) * size.width, (rect.bottom - rect.top) * size.height)
                            if (shade > 0f) drawRect(accent.copy(alpha = shade), pos, area)
                            drawRect(accent.copy(alpha = alpha), pos, area, style = Stroke(stroke))
                        }
                        result.slots.getOrNull(selected?.let(paths::indexOf) ?: -1)?.let {
                            outline(it.photo, 2.dp.toPx(), .9f)
                            val r = minOf(10.dp.toPx(), (it.photo.right - it.photo.left) * size.width / 4f,
                                (it.photo.bottom - it.photo.top) * size.height / 4f)
                            if (r >= 2f) {
                                val center = Offset(it.photo.right * size.width - r * 1.24f,
                                    it.photo.top * size.height + r * 1.24f)
                                drawPhotoSelectionMarker(center, r, checked = true)
                            }
                        }
                        if (target != source) result.slots.getOrNull(target)?.let { outline(it.slot, 3.dp.toPx(), 1f, .22f) }
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val photo = result.slots.getOrNull(source)?.photo ?: return@Canvas
                val srcX = (photo.left * image.width).roundToInt().coerceIn(0, image.width - 1)
                val srcY = (photo.top * image.height).roundToInt().coerceIn(0, image.height - 1)
                val srcW = ((photo.right - photo.left) * image.width).roundToInt().coerceIn(1, image.width - srcX)
                val srcH = ((photo.bottom - photo.top) * image.height).roundToInt().coerceIn(1, image.height - srcY)
                val scale = 84.dp.toPx() / maxOf(srcW, srcH)
                val w = (srcW * scale).roundToInt().coerceAtLeast(1)
                val h = (srcH * scale).roundToInt().coerceAtLeast(1)
                val gap = 12.dp.toPx()
                val dst = IntOffset(
                    (finger.x - w / 2f).roundToInt().coerceIn(0, (size.width.roundToInt() - w).coerceAtLeast(0)),
                    collageDragGhostTop(finger.y, h.toFloat(), size.height, gap).roundToInt(),
                )
                drawImage(image, IntOffset(srcX, srcY), IntSize(srcW, srcH), dst, IntSize(w, h), alpha = .92f)
                drawRect(accent, Offset(dst.x.toFloat(), dst.y.toFloat()), Size(w.toFloat(), h.toFloat()), style = Stroke(2.dp.toPx()))
            }
        }
    }
}
