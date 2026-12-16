package com.watermark.camera.ui.camera

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.tokens.WmTypography
import com.watermark.camera.util.Haptics
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

private val DialBackground = Color(0xA8151515)
private val DialSelected = Color(0xD9202020)
private val DialAccent = Color(0xFFFFC246)

@Composable
internal fun CameraZoomDial(
    ratio: Float,
    min: Float,
    max: Float,
    onSelect: (Float) -> Unit,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
) {
    val options = remember(min, max) { zoomOptions(min, max) }
    if (options.size < 2 || min <= 0f || max <= min) return

    var expanded by remember(vertical, min, max) { mutableStateOf(false) }
    var dragging by remember(vertical, min, max) { mutableStateOf(false) }
    var dragRatio by remember(vertical, min, max) { mutableStateOf(ratio) }
    val currentRatio by rememberUpdatedState(ratio)
    val dispatchZoom by rememberUpdatedState(onSelect)
    val dragSpan = with(LocalDensity.current) { 220.dp.toPx() }
    val view by rememberUpdatedState(LocalView.current)
    val zoomHaptics = remember(vertical, min, max) { ZoomHapticTicks() }

    fun beginDrag() {
        dragRatio = currentRatio.coerceIn(min, max)
        zoomHaptics.beginDrag()
        dragging = true
        expanded = true
    }

    fun drag(delta: Float) {
        val direction = if (vertical) delta else -delta
        val previous = dragRatio
        val next = zoomAfterDrag(previous, min, max, direction / dragSpan)
        if (next == previous) return
        dragRatio = next
        if (zoomHaptics.shouldTick(previous, next, min, max, options, SystemClock.uptimeMillis())) {
            Haptics.clockTick(view)
        }
        dispatchZoom(next)
    }

    val arcDragState = rememberDraggableState { drag(it) }
    LaunchedEffect(expanded, dragging, ratio) {
        if (expanded && !dragging) {
            delay(1600)
            expanded = false
        }
    }

    // Keep the compact control mounted and edge-aligned while the arc is drawn over it.
    // This preserves the original pointer stream as a hold becomes a continuous wheel drag.
    val edgeAlignment = if (vertical) Alignment.CenterEnd else Alignment.BottomCenter
    BoxWithConstraints(modifier, contentAlignment = edgeAlignment) {
        val span = if (vertical) maxHeight else maxWidth
        val count = (span.value / 48f).toInt().coerceIn(1, options.size)
        val active = options.minByOrNull { abs(it - ratio) } ?: options.first()
        val nearest = options.indexOf(active)
        val start = (nearest - count / 2).coerceIn(0, options.size - count)
        val visible = options.subList(start, start + count)
        val pill = Modifier
            .then(if (expanded) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier)
            .clip(CircleShape).background(DialBackground)
            .pointerInput(vertical, min, max, dragSpan) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { beginDrag() },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, amount ->
                    change.consume()
                    drag(if (vertical) amount.y else amount.x)
                }
            }
            .selectableGroup()
        val chip: @Composable (Float) -> Unit = { option ->
            val isActive = abs(option - ratio) <= 0.001f
            val label = displayRatio(option, max)
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(if (isActive) DialSelected else Color.Transparent)
                    .selectable(
                        selected = isActive,
                        role = Role.RadioButton,
                        onClick = {
                            if (!dragging) {
                                Haptics.clockTick(view)
                                dispatchZoom(option)
                            }
                        },
                    )
                    .semantics { contentDescription = "变焦 $label，长按拖动精细调节" },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, modifier = Modifier.cameraLabelTurn(), style = WmTypography.labelMedium,
                    color = if (isActive) DialAccent else Color.White)
            }
        }
        if (vertical) Column(pill) { visible.asReversed().forEach { chip(it) } }
        else Row(pill) { visible.forEach { chip(it) } }

        if (expanded) {
            val effectiveRatio = (if (dragging) dragRatio else ratio).coerceIn(min, max)
            val face = if (vertical) zoomFaceBounds(maxHeight.value, maxWidth.value)
            else zoomFaceBounds(maxWidth.value, maxHeight.value)
            val faceSize = if (vertical) Modifier.width(face.depth.dp).height(face.span.dp)
            else Modifier.width(face.span.dp).height(face.depth.dp)
            Box(
                faceSize.clipToBounds().draggable(
                    state = arcDragState,
                    orientation = if (vertical) Orientation.Vertical else Orientation.Horizontal,
                    onDragStarted = { beginDrag() },
                    onDragStopped = { dragging = false },
                ).semantics {
                    contentDescription = "精细变焦"
                    progressBarRangeInfo = ProgressBarRangeInfo(effectiveRatio, min..max)
                    setProgress { target ->
                        dispatchZoom(target.coerceIn(min, max))
                        true
                    }
                },
            ) {
                ZoomArcFace(effectiveRatio, min, max, options, vertical, Modifier.matchParentSize())
                val inset = (face.depth * 0.23f).dp
                val valuePosition = if (vertical) {
                    Modifier.align(Alignment.CenterStart).padding(start = inset)
                } else {
                    Modifier.align(Alignment.TopCenter).padding(top = inset)
                }
                DialValue(displayRatio(effectiveRatio, max), valuePosition) { expanded = false }
            }
        }
    }
}

@Composable
private fun ZoomArcFace(
    ratio: Float,
    min: Float,
    max: Float,
    presets: List<Float>,
    vertical: Boolean,
    modifier: Modifier = Modifier,
) {
    val labelAngle = LocalCameraLabelAngle.current
    val captionPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    Canvas(modifier) {
        // The same circle is rotated toward the preview in landscape.
        val span = if (vertical) size.height else size.width
        val depth = if (vertical) size.width else size.height
        val halfSpan = span / 2f
        // Circle cap touches both ends of its base and opens toward the preview.
        if (depth <= 0f || span <= 0f) return@Canvas
        val radius = (halfSpan * halfSpan + depth * depth) / (2f * depth)
        val center = if (vertical) Offset(radius, halfSpan) else Offset(halfSpan, radius)
        val axis = if (vertical) 180f else -90f
        fun radial(angle: Float, distance: Float): Offset {
            val rad = (axis + angle) * Math.PI / 180.0
            return center + Offset(cos(rad).toFloat(), sin(rad).toFloat()) * distance
        }

        drawCircle(DialBackground, radius, center)
        val outer = radius - 8.dp.toPx()
        val range = ln(max) - ln(min)
        val current = ln(ratio)
        val angleFor = { logZoom: Float -> zoomArcOffset(logZoom, current, range) }
        // Tick positions are absolute zoom values on a logarithmic scale; dragging
        // moves those values past a stationary pointer rather than moving an ornament.
        for (i in 0..ZOOM_DIAL_MINOR_TICKS) {
            val angle = angleFor(ln(min) + range * i / ZOOM_DIAL_MINOR_TICKS)
            if (abs(angle) > 62f || abs(angle) < .9f) continue
            val length = (if (i % ZOOM_DIAL_MAJOR_STEP == 0) 12.dp else 6.dp).toPx()
            drawLine(Color.White.copy(alpha = .47f), radial(angle, outer - length), radial(angle, outer), 1.dp.toPx())
        }
        for (stop in presets) {
            if (stop < min || stop > max) continue
            val angle = angleFor(ln(stop))
            if (abs(angle) in 1f..62f) {
                drawLine(Color.White.copy(alpha = .74f),
                    radial(angle, outer - 14.dp.toPx()), radial(angle, outer), 1.5.dp.toPx())
            }
            if (abs(angle) !in 12f..46f) continue
            val mark = radial(angle, outer - 25.dp.toPx())
            captionPaint.textSize = 10.dp.toPx()
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                val checkpoint = canvas.save()
                canvas.rotate(labelAngle(), mark.x, mark.y)
                canvas.drawText(displayRatio(stop, max), mark.x,
                    mark.y - (captionPaint.ascent() + captionPaint.descent()) / 2, captionPaint)
                canvas.restoreToCount(checkpoint)
            }
        }
        // Fixed index mark. The numeric label is the actual ratio at this index.
        drawLine(DialAccent, radial(0f, outer - 15.dp.toPx()), radial(0f, outer), 2.dp.toPx())
    }
}

@Composable
private fun DialValue(label: String, modifier: Modifier, onClose: () -> Unit) {
    Box(
        modifier.size(48.dp).clickable(role = Role.Button, onClick = onClose)
            .semantics { contentDescription = "$label，收起精细变焦" },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, modifier = Modifier.cameraLabelTurn(), style = WmTypography.labelMedium, color = DialAccent)
    }
}

private fun displayRatio(ratio: Float, max: Float): String = formatZoomForLens(ratio, max).replace('x', '×')
