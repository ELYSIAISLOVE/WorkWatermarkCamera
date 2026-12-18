package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageRect
import com.watermark.camera.data.collage.SheetSlot
import com.watermark.camera.data.collage.collageSheetGeometry
import org.junit.Assert.*
import org.junit.Test

class CollageDragMotionTest {
    @Test fun layerUsesStableGeometryOnlyForEqualImages() {
        val photos = List(9) { 4f to 3f }
        fun slots(shapes: List<Pair<Float, Float>?>): List<SheetSlot> =
            collageSheetGeometry(shapes, 3, false, 1440f, 52f, 12f, 200f, true).let { sheet ->
                sheet.slots.map { SheetSlot(it.slot.normalized(sheet.width, sheet.height),
                    it.photo.normalized(sheet.width, sheet.height)) }
            }
        assertTrue(canAnimateGridReorder(slots(photos), emptySet()))
        assertFalse(canAnimateGridReorder(slots(photos), setOf(0)))
        assertFalse(canAnimateGridReorder(slots(photos.toMutableList().apply { this[4] = 3f to 4f }), emptySet()))
    }

    @Test fun directionCanReverseAcrossRowsWithoutChangingCommitOrder() {
        val paths = (1..9).map(Int::toString)
        assertEquals(listOf("1", "3", "4", "5", "2", "6", "7", "8", "9"), moveCollagePhoto(paths, "2", "5"))
        assertEquals(listOf("1", "3", "2", "4", "5", "6", "7", "8", "9"), moveCollagePhoto(paths, "2", "3"))
        val slot = CollageRect(0f, 10f, 100f, 110f)
        assertFalse(slot.acceptsTarget(4f, 50f, 7f, 7f))
        assertTrue(slot.acceptsTarget(8f, 50f, 7f, 7f))
        assertFalse(slot.acceptsTarget(5f, 8f, 7f, 7f))
    }

    @Test fun exactLiftedRectangleAndDestinationAreEndpoints() {
        val dragged = CollageRect(74f, 85f, 134f, 125f)
        val destination = CollageRect(106f, 145f, 151f, 175f)
        assertEquals(dragged, dragged.interpolate(destination, 0f))
        assertEquals(destination, dragged.interpolate(destination, 1f))
        assertEquals(CollageRect(90f, 115f, 142.5f, 150f), dragged.interpolate(destination, .5f))
    }
}
