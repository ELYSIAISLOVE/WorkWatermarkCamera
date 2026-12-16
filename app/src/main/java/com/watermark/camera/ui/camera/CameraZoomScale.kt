package com.watermark.camera.ui.camera

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln

internal fun zoomOptions(min: Float, max: Float): List<Float> {
    if (!min.isFinite() || !max.isFinite() || min <= 0f || max <= min + 0.05f) return emptyList()
    return buildList {
        if (min < .95f) add(min)
        add(1f)
        if (max >= 2f) add(2f)
        if (max >= 3f) add(3f)
        if (max >= 10f) add(10f) else add(max)
        if (max >= 20f) add(20f)
    }.distinct().filter { it in min..max }.ifEmpty { listOf(min, max) }.let {
        if (it.size == 1) (it + listOf(min, max)).distinct().sorted() else it
    }
}

internal fun formatZoom(ratio: Float): String {
    val rounded = kotlin.math.round(ratio * 10f) / 10f
    return if (rounded == kotlin.math.floor(rounded.toDouble()).toFloat()) {
        "${rounded.toInt()}x"
    } else {
        "${rounded}x"
    }
}

internal fun zoomAfterDrag(ratio: Float, min: Float, max: Float, fraction: Float): Float {
    val lower = ln(min)
    val upper = ln(max)
    return exp((ln(ratio.coerceIn(min, max)) + fraction * (upper - lower)).coerceIn(lower, upper))
        .coerceIn(min, max)
}

internal fun zoomArcOffset(logZoom: Float, logCurrent: Float, logRange: Float): Float =
    (logZoom - logCurrent) / logRange * 190f


internal const val ZOOM_DIAL_MINOR_TICKS = 72
internal const val ZOOM_DIAL_MAJOR_STEP = 6

/** One tactile pulse per meaningful dial movement, never one pulse for every frame. */
internal class ZoomHapticTicks {
    private var lastTickAtMs: Long? = null
    private var lastTickLog: Float? = null

    fun beginDrag() {
        lastTickAtMs = null
        lastTickLog = null
    }

    fun shouldTick(before: Float, after: Float, min: Float, max: Float,
        presets: List<Float>, nowMs: Long,
    ): Boolean {
        if (after == before) return false // Includes overdrag at a lens's limit.
        val lower = ln(min)
        val range = ln(max) - lower
        if (range <= 0f || !range.isFinite()) return false
        val old = ln(before)
        val new = ln(after)
        val majorCount = ZOOM_DIAL_MINOR_TICKS / ZOOM_DIAL_MAJOR_STEP
        fun majorBucket(value: Float) = floor((value - lower) / range * majorCount).toInt()
        val crossedMark = majorBucket(new) != majorBucket(old) ||
            presets.any { p -> (before < p && after >= p) || (before > p && after <= p) }
        if (!crossedMark) return false
        if (lastTickAtMs?.let { nowMs - it < 65L } == true) return false
        // A tiny shake back and forth across the same mark is not a second tick.
        if (lastTickLog?.let { abs(new - it) < range / (majorCount * 3) } == true) return false
        lastTickAtMs = nowMs
        lastTickLog = new
        return true
    }
}

/** A rounded readout must not advertise a 20× stop on a lens that cannot reach it. */
internal fun formatZoomForLens(ratio: Float, max: Float): String =
    if (ratio >= 19.95f && max < 20f) "19.9x" else formatZoom(ratio)
