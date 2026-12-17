package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageTemplate

internal val CollageTemplate.minimumPhotos: Int
    get() = when (this) {
        CollageTemplate.Grid4 -> 4
        else -> 2
    }

internal fun CollageTemplate.fitsPhotoCount(count: Int): Boolean = count in minimumPhotos..maxPhotos

internal fun recommendedCollageTemplate(count: Int): CollageTemplate = when (count) {
    in 0..CollageTemplate.Dense.maxPhotos -> CollageTemplate.Dense
    else -> CollageTemplate.Grid9
}


/** Move to the target slot, shifting intervening photos; a stale/unchanged gesture is a no-op. */
internal fun moveCollagePhoto(photos: List<String>, source: String, target: String): List<String> {
    val from = photos.indexOf(source)
    val to = photos.indexOf(target)
    if (from < 0 || to < 0 || from == to) return photos
    return photos.toMutableList().apply { add(to, removeAt(from)) }
}

/** Both secondary labels and the save label must fit alongside their icons and padding. */
internal fun stackCollageFooter(widthDp: Float, fontScale: Float): Boolean =
    widthDp < 150f + 112f * fontScale

internal fun collageDragEdgeFactor(y: Float, viewportHeight: Float, edge: Float): Float = when {
    edge <= 0f -> 0f
    y < edge -> -1f + (y / edge).coerceIn(0f, 1f)
    y > viewportHeight - edge -> ((y - viewportHeight + edge) / edge).coerceIn(0f, 1f)
    else -> 0f
}

/** Keep the dragged image visible when the finger reaches the top or bottom of a short window. */
internal fun collageDragGhostTop(fingerY: Float, ghostHeight: Float, viewportHeight: Float, gap: Float): Float {
    val above = fingerY - ghostHeight - gap
    val top = if (above >= 0f) above else fingerY + gap
    return top.coerceIn(0f, (viewportHeight - ghostHeight).coerceAtLeast(0f))
}

/** Smooth acceleration from a stationary edge boundary to the scroll speed cap. */
internal fun smoothCollageEdgeFactor(y: Float, height: Float, edge: Float): Float {
    val t = collageDragEdgeFactor(y, height, edge)
    val magnitude = kotlin.math.abs(t)
    return if (t < 0f) -magnitude * magnitude * (3f - 2f * magnitude)
    else magnitude * magnitude * (3f - 2f * magnitude)
}

/** The spacer above the finger is preferred; don't switch sides on every near-edge sample. */
internal fun collageGhostAbove(available: Float, wasAbove: Boolean, hysteresis: Float): Boolean =
    if (wasAbove) available >= -hysteresis else available >= hysteresis

internal data class CollageOrderUndo(val before: List<String>, val after: List<String>) {
    fun restore(current: List<String>): List<String>? = before.takeIf { current == after }
}
