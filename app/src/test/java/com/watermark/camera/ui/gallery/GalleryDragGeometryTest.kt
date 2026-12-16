package com.watermark.camera.ui.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GalleryDragGeometryTest {
    @Test fun stationaryPressOnlyHitsContainingTile() {
        assertEquals(0f, galleryTileEntry(5f, 5f, 5f, 5f, 0f, 0f, 10f, 10f))
        assertNull(galleryTileEntry(10f, 5f, 10f, 5f, 0f, 0f, 10f, 10f))
    }

    @Test fun fastDragSelectsCrossedTilesInFingerOrder() {
        assertEquals(.2f, galleryTileEntry(0f, 8f, 50f, 8f, 10f, 0f, 20f, 10f))
        assertEquals(.6f, galleryTileEntry(50f, 8f, 0f, 8f, 10f, 0f, 20f, 10f))
    }

    @Test fun parallelDragInGridGapDoesNotSelectAdjacentRow() {
        assertNull(galleryTileEntry(0f, 11f, 50f, 11f, 10f, 0f, 20f, 10f))
    }

    @Test fun reversingRestoresSelectionsBeforeTheGesture() {
        val range = GalleryRange(setOf("4", "8"))
        fun move(to: Int) = range.move(2, to, 10, Int::toString)
        assertEquals(setOf("2", "3", "4", "5", "6", "8"), move(6))
        assertEquals(setOf("2", "3", "4", "8"), move(3))
        assertEquals(setOf("0", "1", "2", "4", "8"), move(0))
    }
}
