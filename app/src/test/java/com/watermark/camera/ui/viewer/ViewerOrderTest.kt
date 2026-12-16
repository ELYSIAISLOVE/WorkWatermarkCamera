package com.watermark.camera.ui.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewerOrderTest {
    @Test fun navigatesWithinTheOrderedFilterAcrossPageBoundaries() {
        val photos = (1..100).map { "photo-$it" }
        assertEquals("photo-61", adjacentViewerUri(photos, "photo-60", 1))
        assertEquals("photo-60", adjacentViewerUri(photos, "photo-61", -1))
    }

    @Test fun boundariesAndAbsentUriDoNotWrapOrJump() {
        val photos = listOf("a", "c")
        assertNull(adjacentViewerUri(photos, "a", -1))
        assertNull(adjacentViewerUri(photos, "c", 1))
        assertNull(adjacentViewerUri(photos, "b", 1))
        assertNull(adjacentViewerUri(photos, "a", 2))
    }
    @Test fun swipeRequiresDistanceDominantHorizontalAndExistingNeighbor() {
        assertEquals(1, viewerSwipeDirection(-80f, 10f, 48f, false, true))
        assertEquals(-1, viewerSwipeDirection(70f, -12f, 48f, true, false))
        assertNull(viewerSwipeDirection(-47f, 0f, 48f, false, true))
        assertNull(viewerSwipeDirection(80f, 79f, 48f, true, true))
        assertNull(viewerSwipeDirection(100f, 0f, 48f, false, true))
    }
}
