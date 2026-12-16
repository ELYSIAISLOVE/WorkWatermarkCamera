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
): CollageSheetGeometry {
    require(columns > 0 && photoDimensions.isNotEmpty())
    val cell = (width - 2 * padding - spacing * (columns - 1)) / columns
    require(cell > 0)
    var topOfNext = padding + headerHeight
    val slots = photoDimensions.mapIndexed { index, photo ->
        val left = padding + (index % columns) * (cell + spacing)
        val top = if (vertical) topOfNext else padding + headerHeight + index / columns * (cell + spacing)
        val height = if (vertical) {
            photo?.let { cell * it.second / it.first } ?: cell * .75f
        } else cell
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
