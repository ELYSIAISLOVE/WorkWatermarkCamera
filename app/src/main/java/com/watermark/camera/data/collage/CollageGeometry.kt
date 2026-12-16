package com.watermark.camera.data.collage

import kotlin.math.min

internal fun fitDimensions(width: Float, height: Float, slotWidth: Float, slotHeight: Float): Pair<Float, Float> {
    val fit = min(slotWidth / width, slotHeight / height)
    return width * fit to height * fit
}

internal data class CollageRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top

    fun contains(x: Float, y: Float) = x >= left && y >= top && x < right && y < bottom

    fun normalized(sheetWidth: Float, sheetHeight: Float) =
        CollageRect(left / sheetWidth, top / sheetHeight, right / sheetWidth, bottom / sheetHeight)
}

internal data class SheetSlot(val slot: CollageRect, val photo: CollageRect)

internal data class CollageSheetGeometry(val width: Float, val height: Float, val slots: List<SheetSlot>)

/** Renderer and touch targets share the same fitted rectangles; gutter and letterboxing aren't photos. */
internal fun collageSheetGeometry(
    photoDimensions: List<Pair<Float, Float>?>,
    columns: Int,
    vertical: Boolean,
    width: Float,
    padding: Float,
    spacing: Float,
    headerHeight: Float,
    adaptGridAspect: Boolean = false,
): CollageSheetGeometry {
    require(columns > 0 && photoDimensions.isNotEmpty())
    val cell = (width - 2 * padding - spacing * (columns - 1)) / columns
    require(cell > 0)
    val rowRatios = if (adaptGridAspect && !vertical) photoDimensions.take(3)
        .mapNotNull { it?.let { (w, h) -> w / h } }.sorted() else emptyList()
    val gridAspect = rowRatios.getOrNull((rowRatios.size - 1) / 2)?.coerceIn(.5f, 2f) ?: 1f
    val gridHeight = cell / gridAspect
    var topOfNext = padding + headerHeight
    val slots = photoDimensions.mapIndexed { index, photo ->
        val left = padding + (index % columns) * (cell + spacing)
        val top = if (vertical) topOfNext else padding + headerHeight + index / columns * (gridHeight + spacing)
        val height = if (vertical) {
            photo?.let { cell * it.second / it.first } ?: cell * .75f
        } else gridHeight
        val slot = CollageRect(left, top, left + cell, top + height)
        topOfNext += height + spacing
        val rect = if (photo == null) slot else {
            val (w, h) = fitDimensions(photo.first, photo.second, cell, height)
            val x = left + (cell - w) / 2
            val y = top + (height - h) / 2
            CollageRect(x, y, x + w, y + h)
        }
        SheetSlot(slot, rect)
    }
    return CollageSheetGeometry(width, slots.last().slot.bottom + padding, slots)
}

/**
 * Keep source order and make the images, not predefined cells, determine each row.
 * Similar shapes share a row at a common height; a markedly wider photo forms a row of its own.
 * This reserves one thin seam rather than two letterbox bands when photos fit together.
 */
internal fun denseCollageGeometry(
    photoDimensions: List<Pair<Float, Float>?>,
    width: Float,
    padding: Float,
    spacing: Float,
    headerHeight: Float,
): CollageSheetGeometry {
    require(photoDimensions.isNotEmpty())
    val contentWidth = width - 2f * padding
    require(contentWidth > spacing)
    val firstRatios = photoDimensions.take(3).mapNotNull { it?.let { (w, h) -> w / h } }
    val anchor = firstRatios.firstOrNull() ?: 1f
    val peerRatios = firstRatios.filter { maxOf(it, anchor) / minOf(it, anchor) <= 1.6f }
    val preferred = (if (peerRatios.isEmpty()) anchor else peerRatios.average().toFloat()).coerceIn(.35f, 2f)
    val ratios = photoDimensions.map { it?.let { (w, h) -> w / h } ?: preferred }
    val slots = mutableListOf<SheetSlot>()
    var top = padding + headerHeight
    val wideLimit = (preferred * 1.65f).coerceIn(1.15f, 2.05f)
    var i = 0
    while (i < ratios.size) {
        val a = ratios[i]
        val b = ratios.getOrNull(i + 1)
        val pair = b != null && a < wideLimit && b < wideLimit && maxOf(a, b) / minOf(a, b) <= 1.6f
        val row = if (pair) listOf(a, requireNotNull(b)) else listOf(a)
        val imageWidth = contentWidth - spacing * (row.size - 1)
        val rowHeight = imageWidth / row.sum()
        var left = padding
        row.forEachIndexed { index, ratio ->
            // Force the last edge to the shared page width, avoiding a sub-pixel seam at the frame.
            val right = if (index == row.lastIndex) width - padding else left + rowHeight * ratio
            val rect = CollageRect(left, top, right, top + rowHeight)
            slots += SheetSlot(rect, rect)
            left = right + spacing
        }
        top += rowHeight + spacing
        i += row.size
    }
    return CollageSheetGeometry(width, slots.last().slot.bottom + padding, slots)
}
