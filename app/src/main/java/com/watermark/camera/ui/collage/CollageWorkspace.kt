package com.watermark.camera.ui.collage

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.watermark.camera.data.collage.CollageRect
import com.watermark.camera.data.collage.SheetResult
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.drawPhotoSelectionMarker
import com.watermark.camera.ui.design.motion.rememberWmMotionSpecs
import com.watermark.camera.util.Haptics
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class CollageDropFeedback(
    val source: String, val target: String, val finger: Offset, val viewport: IntSize,
    val lastGrip: CollageRect? = null,
)

/** The displayed raster and touch geometry come from the same sheet renderer. */
@Composable
internal fun CollageWorkspace(
    result: SheetResult,
    paths: List<String>,
    selected: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onMove: (CollageDropFeedback) -> Unit,
    pendingDrop: CollageDropFeedback? = null,
    animateGrid: Boolean = false,
    fixedCellGeometry: Boolean = false,
    photoTurn: CollagePhotoTurn? = null,
    onPhotoTurnFinished: (CollagePhotoTurn) -> Unit = {},
    headerTurn: CollageHeaderTurn? = null,
    onHeaderTurnFinished: (CollageHeaderTurn) -> Unit = {},
    onDropAnimationFinished: (CollageDropFeedback) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val finishDrop by rememberUpdatedState(onDropAnimationFinished)
    val finishPhotoTurn by rememberUpdatedState(onPhotoTurnFinished)
    val finishHeaderTurn by rememberUpdatedState(onHeaderTurnFinished)
    val select by rememberUpdatedState(onSelect)
    val move by rememberUpdatedState(onMove)
    var source by remember(result, enabled) { mutableIntStateOf(-1) }
    var finger by remember(result, enabled) { mutableStateOf(Offset.Zero) }
    var grabbedAt by remember(result, enabled) { mutableStateOf(Offset.Zero) }
    var grabScroll by remember(result, enabled) { mutableIntStateOf(0) }
    var moving by remember(result, enabled) { mutableStateOf(false) }
    var target by remember(result, enabled) { mutableIntStateOf(-1) }
    var ghostAbove by remember(result, enabled) { mutableStateOf(true) }
    val view = LocalView.current
    val motion = rememberWmMotionSpecs()
    val lift by animateFloatAsState(if (source >= 0) 1f else 0f,
        if (motion.short > 0) tween(motion.short, easing = FastOutSlowInEasing) else snap(),
        label = "collage lift")
    // Each drop starts from its own grip pose. Re-grabbing immediately cannot
    // inherit the previous drop's spring fraction while it returns to zero.
    val settleAnimation = remember(pendingDrop) { Animatable(0f) }
    val settling by settleAnimation.asState()
    LaunchedEffect(pendingDrop, motion.medium) {
        val drop = pendingDrop ?: return@LaunchedEffect
        if (motion.medium > 0) settleAnimation.animateTo(1f, tween(motion.medium, easing = DragMotionEasing))
        else settleAnimation.snapTo(1f)
        finishDrop(drop)
    }
    val photoAnimation = remember(photoTurn) { Animatable(0f) }
    LaunchedEffect(photoTurn, motion.medium) {
        val turn = photoTurn ?: return@LaunchedEffect
        if (motion.medium > 0) photoAnimation.animateTo(1f, tween(motion.medium, easing = DragMotionEasing))
        else photoAnimation.snapTo(1f)
        finishPhotoTurn(turn)
    }
    val headerAnimation = remember(headerTurn) { Animatable(0f) }
    LaunchedEffect(headerTurn, motion.short) {
        val turn = headerTurn ?: return@LaunchedEffect
        if (motion.short > 0) headerAnimation.animateTo(1f, tween(motion.short, easing = FastOutSlowInEasing))
        else headerAnimation.snapTo(1f)
        finishHeaderTurn(turn)
    }
    val image = remember(result.bitmap) { result.bitmap.asImageBitmap() }
    val oldHeaderImage = remember(headerTurn) {
        headerTurn?.takeUnless { it.removingHeader }?.previous?.bitmap?.asImageBitmap()
    }
    val rotatingSlot = photoTurn?.path?.let(paths::indexOf)?.takeIf { it >= 0 && it !in result.missing }
        ?.let(result.slots::getOrNull)
    val grid = animateGrid && result.slots.size == paths.size && remember(result, fixedCellGeometry) {
        canAnimateGridReorder(result.slots, result.missing, fixedCellGeometry)
    }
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
        val viewport = IntSize(constraints.maxWidth, constraints.maxHeight)
        val viewportHeight = viewport.height.toFloat()
        val waiting = pendingDrop?.takeIf { it.viewport == viewport }
        val pendingSource = waiting?.source?.let(paths::indexOf) ?: -1
        val pendingTarget = waiting?.target?.let(paths::indexOf) ?: -1
        val x = ((constraints.maxWidth - widthPx) / 2f).roundToInt().toFloat()
        val y = with(density) { topPadding.roundToPx().toFloat() }

        fun screenRect(rect: CollageRect, scrollOffset: Int = 0): CollageRect =
            CollageRect(x + rect.left * widthPx, y + rect.top * heightPx - scrollOffset,
                x + rect.right * widthPx, y + rect.bottom * heightPx - scrollOffset)

        fun gripRect(index: Int, pointer: Offset, amount: Float): CollageRect? {
            val normal = result.slots.getOrNull(index)?.photo?.let { screenRect(it, grabScroll) } ?: return null
            val maxWidth = viewport.width * .66f
            val maxHeight = viewport.height * .60f
            val scale = 1f + (minOf(1.035f, maxWidth / normal.width, maxHeight / normal.height) - 1f) * amount
            val fromX = (grabbedAt.x - normal.left).coerceIn(0f, normal.width)
            val fromY = (grabbedAt.y - normal.top).coerceIn(0f, normal.height)
            val left = pointer.x - fromX * scale
            val top = pointer.y - fromY * scale
            return CollageRect(left, top, left + normal.width * scale, top + normal.height * scale)
        }

        fun slotAt(p: Offset, imageOnly: Boolean): Int {
            val sx = (p.x - x) / widthPx
            val sy = (p.y - y + scroll.value) / heightPx
            return result.slots.indexOfFirst { (if (imageOnly) it.photo else it.slot).contains(sx, sy) }
        }
        val edge = minOf(with(density) { 54.dp.toPx() }, viewportHeight / 4f)
        val maxSpeed = with(density) { 460.dp.toPx() }
        fun updateTarget() {
            if (!moving || finger.x < 0 || finger.x >= viewport.width || finger.y < 0 || finger.y >= viewport.height) {
                target = -1
                return
            }
            val next = slotAt(finger, imageOnly = false)
            if (!grid || target < 0 || next == target) {
                target = next
            } else if (next >= 0) {
                val candidate = result.slots[next].slot
                val inset = with(density) { 7.dp.toPx() }
                if (candidate.acceptsTarget((finger.x - x) / widthPx, (finger.y - y + scroll.value) / heightPx,
                        inset / widthPx, inset / heightPx)) target = next
            }

        }
        val inScrollZone by remember(result, enabled, viewportHeight, edge) {
            derivedStateOf {
                moving && edge > 0f && finger.y >= 0f && finger.y < viewportHeight &&
                    (finger.y < edge || finger.y > viewportHeight - edge)
            }
        }
        // Only consume animation frames inside an actual scroll zone.
        LaunchedEffect(inScrollZone, viewport, maxSpeed) {
            if (inScrollZone) {
                var frame = withFrameNanos { it }
                while (inScrollZone) {
                    val now = withFrameNanos { it }
                    val elapsed = ((now - frame) / 1_000_000_000f).coerceIn(0f, .04f)
                    frame = now
                    val distance = smoothCollageEdgeFactor(finger.y, viewportHeight, edge) * maxSpeed * elapsed
                    if (distance != 0f) {
                        scroll.scrollBy(distance)
                        updateTarget()
                    }
                }
            }
        }
        val gestures = if (!enabled) Modifier else Modifier
            .pointerInput(result, paths, viewport, x, y, widthPx, heightPx, view, grid) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val index = slotAt(down.position, imageOnly = true)
                    val from = paths.getOrNull(index) ?: return@awaitEachGesture
                    val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    if (held.id != down.id) return@awaitEachGesture
                    // Grabbing is visible immediately, but never changes order before touch slop.
                    val photo = result.slots[index].photo
                    val ghostHeight = 84.dp.toPx() * ((photo.bottom - photo.top) * heightPx) /
                        maxOf((photo.right - photo.left) * widthPx, (photo.bottom - photo.top) * heightPx)
                    val threshold = ghostHeight + 12.dp.toPx()
                    val hysteresis = 8.dp.toPx()
                    try {
                        source = index
                        finger = held.position
                        grabbedAt = held.position
                        grabScroll = scroll.value
                        ghostAbove = finger.y >= threshold
                        Haptics.clockTick(view)
                        held.consume()
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == held.id } ?: break
                            if (change.isConsumed || event.changes.any { it.id != held.id && it.pressed }) break
                            finger = change.position
                            ghostAbove = collageGhostAbove(finger.y - threshold, ghostAbove, hysteresis)
                            if (paths.size > 1 && !moving &&
                                (finger - held.position).getDistance() >= viewConfiguration.touchSlop) moving = true
                            updateTarget()
                            change.consume()
                            if (!change.pressed) {
                                if (moving) {
                                    paths.getOrNull(target)?.takeIf { it != from && slotAt(finger, imageOnly = false) == target }?.let {
                                        move(CollageDropFeedback(from, it, finger, viewport,
                                            if (grid) gripRect(index, finger, lift) else null))
                                    }
                                } else if (slotAt(finger, imageOnly = false) == index) select(from)
                                break
                            }
                        }
                    } finally {
                        moving = false
                        source = -1
                        target = -1
                    }
                }
            }
        val feedbackTarget = if (source >= 0) target else pendingTarget
        val feedbackSource = if (source >= 0) source else pendingSource
        val drawGrid = grid && feedbackSource >= 0
        val animatedOrder = remember(drawGrid, feedbackSource, feedbackTarget, paths) {
            if (drawGrid && feedbackTarget >= 0)
                moveCollagePhoto(paths, paths[feedbackSource], paths[feedbackTarget]) else paths
        }
        val neighborOffsets = if (grid) paths.mapIndexed { index, path ->
            key(path) {
                val from = result.slots.getOrNull(index)
                val to = result.slots.getOrNull(animatedOrder.indexOf(path))
                val delta = if (from != null && to != null) {
                    val fitted = recenterCollageCrop(from, to)
                    Offset((fitted.left - from.photo.left) * widthPx, (fitted.top - from.photo.top) * heightPx)
                } else Offset.Zero
                animateOffsetAsState(delta,
                    if (motion.medium > 0) tween(motion.medium, easing = DragMotionEasing) else snap(),
                    label = "collage neighbor")
            }
        } else emptyList()
        Box(Modifier.fillMaxSize().then(gestures)) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = topPadding),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.requiredSize(imageWidth, imageHeight)) {
                    Image(image, "拼图预览；长按松手选中，长按后拖动排序", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    Canvas(Modifier.fillMaxSize()) {
                        fun outline(rect: CollageRect, stroke: Float, alpha: Float, shade: Float = 0f) {
                            val pos = Offset(rect.left * size.width, rect.top * size.height)
                            val area = Size((rect.right - rect.left) * size.width, (rect.bottom - rect.top) * size.height)
                            if (shade > 0f) drawRect(accent.copy(alpha = shade), pos, area)
                            drawRect(accent.copy(alpha = alpha), pos, area, style = Stroke(stroke))
                        }
                        if (drawGrid) {
                            // Cover only old photo pixels before compositing crop layers. The
                            // actual paper, gutter and photo bounds are never regenerated.
                            val holder = Color(0xFFDDD8CF)
                            fun rectFor(rect: CollageRect) = CollageRect(rect.left * size.width,
                                rect.top * size.height, rect.right * size.width, rect.bottom * size.height)
                            result.slots.forEachIndexed { index, slot ->
                                val delta = neighborOffsets[index].value
                                if (index == feedbackSource || delta != Offset.Zero || animatedOrder[index] != paths[index]) {
                                    val rect = rectFor(slot.photo)
                                    drawRect(holder, Offset(rect.left, rect.top), Size(rect.width, rect.height))
                                }
                            }
                            result.slots.forEachIndexed { index, slot ->
                                val delta = neighborOffsets[index].value
                                if (index != feedbackSource && (delta != Offset.Zero || animatedOrder[index] != paths[index])) {
                                    drawCollageCrop(image, slot.photo, rectFor(slot.photo).shift(delta.x, delta.y))
                                }
                            }
                        }
                        headerTurn?.let { turn ->
                            // A strip above the first real slot is the only allowed surface.
                            // The new bitmap/slots are shown directly, so no double photos.
                            val capacity = floor(size.height * collageHeaderCut(result.slots))
                            if (capacity > 0f) {
                                val mix = headerAnimation.value
                                clipRect(bottom = capacity) {
                                    if (turn.removingHeader) {
                                        drawRect(Color(turn.paperColor).copy(alpha = mix), size = Size(size.width, capacity))
                                    } else {
                                        val old = oldHeaderImage
                                        val alpha = 1f - mix
                                        if (old == null || collageHeaderCut(turn.previous.slots) <= 0f) {
                                            drawRect(Color(turn.paperColor).copy(alpha = alpha),
                                                size = Size(size.width, capacity))
                                        } else {
                                            val oldHeight = size.width * old.height / old.width
                                            val cut = minOf(collageHeaderCut(turn.previous.slots), capacity / oldHeight)
                                            val end = floor(oldHeight * cut)
                                            if (end > 0f) {
                                                drawCollageCrop(old, CollageRect(0f, 0f, 1f, cut),
                                                    CollageRect(0f, 0f, size.width, end), alpha)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (photoTurn != null && rotatingSlot != null) {
                            fun local(rect: CollageRect) = CollageRect(rect.left * size.width,
                                rect.top * size.height, rect.right * size.width, rect.bottom * size.height)
                            val previousPhoto = local(rotatingSlot.photo)
                            val ownCell = local(rotatingSlot.slot)
                            val degrees = photoAnimation.value * 90f
                            val destination = collageTurnRect(previousPhoto, ownCell, degrees)
                            // Clear only the selected old crop. Per-frame math uses its own cell;
                            // it never touches another photo, the paper header or the export.
                            drawRect(Color(photoTurn.paperColor), Offset(previousPhoto.left, previousPhoto.top),
                                Size(previousPhoto.width, previousPhoto.height))
                            val pivot = Offset((destination.left + destination.right) / 2f,
                                (destination.top + destination.bottom) / 2f)
                            rotate(degrees = degrees, pivot = pivot) {
                                drawCollageCrop(image, rotatingSlot.photo, destination)
                            }
                        }
                        if (!drawGrid && rotatingSlot == null) result.slots.getOrNull(selected?.let(paths::indexOf) ?: -1)?.let {
                            outline(it.photo, 2.dp.toPx(), .9f)
                            val r = minOf(10.dp.toPx(), (it.photo.right - it.photo.left) * size.width / 4f,
                                (it.photo.bottom - it.photo.top) * size.height / 4f)
                            if (r >= 2f) {
                                val center = Offset(it.photo.right * size.width - r * 1.24f,
                                    it.photo.top * size.height + r * 1.24f)
                                drawPhotoSelectionMarker(center, r, checked = true)
                            }
                        }
                        if (!drawGrid) result.slots.getOrNull(source)?.let { outline(it.photo, 2.dp.toPx(), .95f, .12f) }
                        if (!drawGrid && feedbackTarget != feedbackSource) result.slots.getOrNull(feedbackTarget)?.let {
                            val next = it.slot
                            val first = result.slots.getOrNull(feedbackSource)?.slot ?: next
                            val sameRow = maxOf(first.top, next.top) < minOf(first.bottom, next.bottom)
                            val placingAfter = feedbackSource < feedbackTarget
                            outline(next, 1.dp.toPx(), .7f, .14f)
                            if (sameRow) {
                                val side = if (placingAfter) next.right else next.left
                                drawLine(accent, Offset(side * size.width, next.top * size.height),
                                    Offset(side * size.width, next.bottom * size.height), 3.dp.toPx())
                            } else {
                                val side = if (placingAfter) next.bottom else next.top
                                drawLine(accent, Offset(next.left * size.width, side * size.height),
                                    Offset(next.right * size.width, side * size.height), 3.dp.toPx())
                            }
                        }
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val photo = result.slots.getOrNull(feedbackSource)?.photo ?: return@Canvas
                if (drawGrid) {
                    val destination = when {
                        waiting?.lastGrip != null -> {
                            val from = result.slots.getOrNull(pendingSource)
                            val finalSlot = result.slots.getOrNull(pendingTarget)
                            val end = if (from != null && finalSlot != null) {
                                screenRect(recenterCollageCrop(from, finalSlot), scroll.value)
                            } else waiting.lastGrip
                            waiting.lastGrip.interpolate(end, settling)
                        }
                        else -> gripRect(feedbackSource, finger, lift)
                    } ?: return@Canvas
                    if (motion.medium > 0) {
                        val elevation = 3.dp.toPx() * lift * (1f - settling)
                        if (elevation > 0f) drawRect(Color.Black.copy(alpha = .16f),
                            Offset(destination.left + elevation, destination.top + elevation),
                            Size(destination.width, destination.height))
                    }
                    drawCollageCrop(image, photo, destination)
                    drawRect(accent.copy(alpha = 1f - settling), Offset(destination.left, destination.top),
                        Size(destination.width, destination.height), style = Stroke(2.dp.toPx()))
                    return@Canvas
                }
                val srcX = (photo.left * image.width).roundToInt().coerceIn(0, image.width - 1)
                val srcY = (photo.top * image.height).roundToInt().coerceIn(0, image.height - 1)
                val srcW = ((photo.right - photo.left) * image.width).roundToInt().coerceIn(1, image.width - srcX)
                val srcH = ((photo.bottom - photo.top) * image.height).roundToInt().coerceIn(1, image.height - srcY)
                val scale = 84.dp.toPx() * (if (waiting != null) 1f else .87f + .13f * lift) / maxOf(srcW, srcH)
                val w = (srcW * scale).roundToInt().coerceAtLeast(1)
                val h = (srcH * scale).roundToInt().coerceAtLeast(1)
                val gap = 12.dp.toPx()
                val pointer = waiting?.finger ?: finger
                val above = if (waiting == null) ghostAbove else pointer.y >= h + gap
                val initialY = if (above) pointer.y - h - gap else pointer.y + gap
                val initialX = pointer.x - w / 2f
                // Settle on a temporary marker; actual mixed-layout positions are read only
                // from the next renderer result, never inferred by stretching the old bitmap.
                val marker = waiting?.let { result.slots.getOrNull(pendingTarget)?.slot }
                val dx = marker?.let { x + (it.left + it.right) * widthPx / 2f - w / 2f } ?: initialX
                val dy = marker?.let { y - scroll.value + (it.top + it.bottom) * heightPx / 2f - h / 2f } ?: initialY
                val dst = IntOffset(
                    (initialX + (dx - initialX) * settling).roundToInt().coerceIn(0, (size.width.roundToInt() - w).coerceAtLeast(0)),
                    (initialY + (dy - initialY) * settling).roundToInt().coerceIn(0, (size.height.roundToInt() - h).coerceAtLeast(0)),
                )
                drawImage(image, IntOffset(srcX, srcY), IntSize(srcW, srcH), dst, IntSize(w, h), alpha = .92f)
                drawRect(accent, Offset(dst.x.toFloat(), dst.y.toFloat()), Size(w.toFloat(), h.toFloat()), style = Stroke(2.dp.toPx()))
            }
            // This small status overlay never changes the preview's measured height.
            if (!drawGrid && feedbackSource >= 0 && feedbackTarget >= 0 && feedbackTarget != feedbackSource) {
                Text("第 ${feedbackSource + 1} 张 → 第 ${feedbackTarget + 1} 张",
                    color = WmTheme.colors.onSurface,
                    modifier = Modifier.align(Alignment.TopCenter).padding(6.dp)
                        .background(WmTheme.colors.surface).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}


private val DragMotionEasing = CubicBezierEasing(.2f, 0f, 0f, 1f)

private fun DrawScope.drawCollageCrop(
    image: androidx.compose.ui.graphics.ImageBitmap, source: CollageRect, destination: CollageRect, alpha: Float = 1f,
) {
    val sx = (source.left * image.width).roundToInt().coerceIn(0, image.width - 1)
    val sy = (source.top * image.height).roundToInt().coerceIn(0, image.height - 1)
    val right = (source.right * image.width).roundToInt().coerceIn(sx + 1, image.width)
    val bottom = (source.bottom * image.height).roundToInt().coerceIn(sy + 1, image.height)
    drawImage(image, IntOffset(sx, sy), IntSize(right - sx, bottom - sy),
        IntOffset(destination.left.roundToInt(), destination.top.roundToInt()),
        IntSize(destination.width.roundToInt().coerceAtLeast(1), destination.height.roundToInt().coerceAtLeast(1)), alpha = alpha)
}
