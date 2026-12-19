package com.watermark.camera.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import com.watermark.camera.ui.design.tokens.WmColors
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max

/** Distances are in pixels; the window and controls are never transformed. */
internal fun themeCoverRadius(width: Float, height: Float, point: Offset): Float =
    hypot(max(point.x, width - point.x), max(point.y, height - point.y))

@Stable
internal class SettingsThemeReveal(private val scope: CoroutineScope) {
    private data class Sweep(
        val previous: WmColors, val next: WmColors, val center: Offset,
        val progress: Animatable<Float, AnimationVector1D> = Animatable(0f),
    )
    private var sweep by mutableStateOf<Sweep?>(null)
    private var job: Job? = null

    fun start(previous: WmColors, next: WmColors, anchor: Offset?, rootOrigin: Offset?, size: IntSize, duration: Int) {
        val point = revealLocalAnchor(anchor, rootOrigin, size)
        if (point == null || duration <= 0) { cancel(); return }
        job?.cancel()
        val pending = Sweep(previous, next, point)
        sweep = pending
        job = scope.launch {
            pending.progress.animateTo(1f, tween(duration))
            if (sweep === pending) sweep = null
        }
    }

    fun cancel() {
        job?.cancel()
        sweep = null
    }

    fun modifier(current: Color): Modifier = Modifier.drawBehind {
        val transition = sweep
        if (transition == null) {
            drawRect(current)
        } else {
            drawRect(transition.previous.bg)
            val radius = themeCoverRadius(size.width, size.height, transition.center)
            clipRect { drawCircle(transition.next.bg, radius * transition.progress.value, transition.center) }
        }
    }
}

/**
 * Anchor is reported in the same root coordinate space as the screen. Clamp round-off
 * at edges; an unmeasured or invalid anchor disables only the animation.
 */
internal fun revealLocalAnchor(center: Offset?, origin: Offset?, size: IntSize): Offset? {
    if (center == null || origin == null || size.width <= 0 || size.height <= 0) return null
    val point = center - origin
    if (!point.x.isFinite() || !point.y.isFinite()) return null
    return Offset(point.x.coerceIn(0f, size.width.toFloat()), point.y.coerceIn(0f, size.height.toFloat()))
}
