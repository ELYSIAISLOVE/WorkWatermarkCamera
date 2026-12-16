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
