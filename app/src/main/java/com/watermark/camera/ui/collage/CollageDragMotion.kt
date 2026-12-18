package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageRect
import com.watermark.camera.data.collage.SheetSlot
import kotlin.math.abs

/** Adaptive grids can change shape when their first three photos change. Animate neighbors
 * only when the original fitted rectangles agree; mixed or missing photos use the guide line. */
internal fun canAnimateGridReorder(
    slots: List<SheetSlot>, missing: Set<Int>, fixedCellGeometry: Boolean = false,
): Boolean {
    val first = slots.firstOrNull() ?: return false
    fun near(a: Float, b: Float) = abs(a - b) < .0002f
    return slots.size > 1 && missing.isEmpty() && slots.all { item ->
        near(item.slot.width, first.slot.width) && near(item.slot.height, first.slot.height) &&
            (fixedCellGeometry || (
                near(item.photo.width, first.photo.width) && near(item.photo.height, first.photo.height) &&
                near(item.photo.left - item.slot.left, first.photo.left - first.slot.left) &&
                near(item.photo.top - item.slot.top, first.photo.top - first.slot.top)
            ))
    }
}

internal fun CollageRect.interpolate(other: CollageRect, fraction: Float): CollageRect {
    fun along(a: Float, b: Float) = a + (b - a) * fraction
    return CollageRect(along(left, other.left), along(top, other.top),
        along(right, other.right), along(bottom, other.bottom))
}

/** Center the crop in an equal-size destination cell without changing its aspect or size. */
internal fun recenterCollageCrop(source: SheetSlot, destination: SheetSlot): CollageRect {
    val dx = (destination.slot.left + destination.slot.right - source.slot.left - source.slot.right) / 2f
    val dy = (destination.slot.top + destination.slot.bottom - source.slot.top - source.slot.bottom) / 2f
    return source.photo.shift(dx, dy)
}

internal fun CollageRect.shift(x: Float, y: Float) = CollageRect(left + x, top + y, right + x, bottom + y)

/** A small inset requires positive intent at the adjoining edge, but the original slot,
 * moving pointer and final commit always use the same index space. */
internal fun CollageRect.acceptsTarget(x: Float, y: Float, insetX: Float, insetY: Float): Boolean {
    val marginX = insetX.coerceIn(0f, width / 4f)
    val marginY = insetY.coerceIn(0f, height / 4f)
    return x >= left + marginX && x < right - marginX && y >= top + marginY && y < bottom - marginY
}
