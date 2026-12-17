package com.watermark.camera.ui.viewer

internal const val VIEWER_HORIZONTAL_DOMINANCE = 1.2f

internal fun adjacentViewerUri(order: List<String>, uri: String, step: Int): String? {
    if (step != -1 && step != 1) return null
    val index = order.indexOf(uri)
    return if (index < 0) null else order.getOrNull(index + step)
}

internal fun viewerSwipeDirection(
    dx: Float, dy: Float, threshold: Float, hasPrevious: Boolean, hasNext: Boolean,
): Int? {
    val distance = kotlin.math.abs(dx)
    if (distance < threshold || distance <= kotlin.math.abs(dy) * VIEWER_HORIZONTAL_DOMINANCE) return null
    return when {
        dx < 0 && hasNext -> 1
        dx > 0 && hasPrevious -> -1
        else -> null
    }
}

/** Switching to the next photo pushes the old one left, and vice versa. */
internal fun viewerPageOffset(width: Float, step: Int, progress: Float, incoming: Boolean): Float {
    val fraction = progress.coerceIn(0f, 1f)
    return width * step * (if (incoming) 1f - fraction else -fraction)
}

/** Map drag directly to normalized width. Invalid directions cannot expose nonexistent pages. */
internal fun viewerDragFraction(dx: Float, width: Float, hasPrevious: Boolean, hasNext: Boolean): Float =
    if (width <= 0f) 0f else (dx / width).coerceIn(if (hasNext) -1f else 0f, if (hasPrevious) 1f else 0f)

/** A short, horizontal flick can turn a page, but not if its velocity contradicts the drag. */
internal fun viewerReleaseDirection(
    dx: Float,
    dy: Float,
    velocityX: Float,
    velocityY: Float,
    distanceThreshold: Float,
    flingMinDistance: Float,
    flingMinSpeed: Float,
    hasPrevious: Boolean,
    hasNext: Boolean,
): Int? {
    val fling = kotlin.math.abs(velocityX) >= flingMinSpeed &&
        kotlin.math.abs(velocityX) > kotlin.math.abs(velocityY) * VIEWER_HORIZONTAL_DOMINANCE && dx * velocityX > 0f
    return viewerSwipeDirection(
        dx, dy, if (fling) flingMinDistance else distanceThreshold, hasPrevious, hasNext,
    )
}

internal fun viewerRemainingDuration(baseMs: Int, remaining: Float): Int = when {
    baseMs <= 0 || remaining <= 0f -> 0
    else -> (baseMs * remaining.coerceIn(.24f, 1f)).toInt().coerceAtLeast(1)
}
