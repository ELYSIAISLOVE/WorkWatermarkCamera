package com.watermark.camera.ui.viewer

internal fun adjacentViewerUri(order: List<String>, uri: String, step: Int): String? {
    if (step != -1 && step != 1) return null
    val index = order.indexOf(uri)
    return if (index < 0) null else order.getOrNull(index + step)
}

internal fun viewerSwipeDirection(
    dx: Float, dy: Float, threshold: Float, hasPrevious: Boolean, hasNext: Boolean,
): Int? {
    val distance = kotlin.math.abs(dx)
    if (distance < threshold || distance <= kotlin.math.abs(dy) * 1.15f) return null
    return when {
        dx < 0 && hasNext -> 1
        dx > 0 && hasPrevious -> -1
        else -> null
    }
}
