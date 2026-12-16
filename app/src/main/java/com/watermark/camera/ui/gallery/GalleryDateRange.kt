package com.watermark.camera.ui.gallery

import java.util.Calendar

enum class GalleryDateFilter(val label: String, val days: Int) {
    ALL("全部", 0),
    TODAY("今天", 1),
    LAST_WEEK("近7天", 7),
}

internal fun galleryDateRange(filter: GalleryDateFilter, now: Calendar = Calendar.getInstance()): Pair<Long, Long>? {
    if (filter.days == 0) return null
    val midnight = (now.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, 1)
    }
    val until = midnight.timeInMillis
    midnight.add(Calendar.DAY_OF_YEAR, -filter.days)
    return midnight.timeInMillis to until
}
