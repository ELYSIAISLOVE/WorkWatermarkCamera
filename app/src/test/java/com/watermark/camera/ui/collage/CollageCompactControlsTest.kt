package com.watermark.camera.ui.collage

import org.junit.Assert.*
import org.junit.Test

class CollageCompactControlsTest {
    @Test fun footerPreservesRoomForSaveTextAtLargeScaleAndNarrowWidth() {
        assertTrue(stackCollageFooter(240f, 1f))
        assertTrue(stackCollageFooter(300f, 2f))
        assertTrue(stackCollageFooter(340f, 2f))
        assertFalse(stackCollageFooter(360f, 1f))
        assertFalse(stackCollageFooter(520f, 2f))
    }

    @Test fun dragEdgeFactorIsBoundedAndSymmetricForShortWindows() {
        assertEquals(0f, collageDragEdgeFactor(20f, 100f, 0f),.0001f)
        assertEquals(-1f, collageDragEdgeFactor(-8f, 100f, 25f),.0001f)
        assertEquals(-.5f, collageDragEdgeFactor(12.5f, 100f, 25f),.0001f)
        assertEquals(0f, collageDragEdgeFactor(50f, 100f, 25f),.0001f)
        assertEquals(.5f, collageDragEdgeFactor(87.5f, 100f, 25f),.0001f)
        assertEquals(1f, collageDragEdgeFactor(120f, 100f, 25f),.0001f)
    }

    @Test fun dragEdgeAccelerationIsSmoothAndSymmetric() {
        assertEquals(-1f, smoothCollageEdgeFactor(0f, 100f, 20f), 0.0001f)
        assertEquals(-0.15625f, smoothCollageEdgeFactor(15f, 100f, 20f), 0.0001f)
        assertEquals(0f, smoothCollageEdgeFactor(20f, 100f, 20f), 0.0001f)
        assertEquals(0.15625f, smoothCollageEdgeFactor(85f, 100f, 20f), 0.0001f)
        assertEquals(1f, smoothCollageEdgeFactor(100f, 100f, 20f), 0.0001f)
    }

    @Test fun liftedThumbnailDoesNotFlipInTheDeadBand() {
        assertTrue(collageGhostAbove(-5f, true, 8f))
        assertFalse(collageGhostAbove(5f, false, 8f))
        assertFalse(collageGhostAbove(-9f, true, 8f))
        assertTrue(collageGhostAbove(9f, false, 8f))
    }

    @Test fun dropAndUndoIdentityForSmallAndFullGrids() {
        for (size in listOf(2, 9, 27)) {
            val originals = (1..size).map(Int::toString)
            val reordered = moveCollagePhoto(originals, originals.first(), originals.last())
            assertEquals(originals.first(), reordered.last())
            assertEquals(originals.drop(1), reordered.dropLast(1))
            val undo = CollageOrderUndo(originals, reordered)
            assertEquals(originals, undo.restore(reordered))
            assertNull(undo.restore(reordered.dropLast(1)))
            assertEquals(originals, moveCollagePhoto(reordered, originals.first(), reordered.first()))
        }
    }

    @Test fun dragThumbnailFlipsBelowFingerAtTopAndClampsInShortViewport() {
        assertEquals(14f, collageDragGhostTop(2f, 80f, 250f, 12f),.0001f)
        assertEquals(58f, collageDragGhostTop(150f, 80f, 250f, 12f),.0001f)
        assertEquals(0f, collageDragGhostTop(2f, 80f, 44f, 12f),.0001f)
    }
}
