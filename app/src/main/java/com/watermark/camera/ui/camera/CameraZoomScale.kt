package com.watermark.camera.ui.camera

import kotlin.math.exp
import kotlin.math.ln

internal fun zoomOptions(min: Float, max: Float): List<Float> {
    if (!min.isFinite() || !max.isFinite() || min <= 0f || max <= min + 0.05f) return emptyList()
    return buildList {
        if (min < .95f) add(min)
        add(1f)
        if (max >= 2f) add(2f)
        if (max >= 3f) add(3f)
        if (max >= 10f) add(10f) else add(max)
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
