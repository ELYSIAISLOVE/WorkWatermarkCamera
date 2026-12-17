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
