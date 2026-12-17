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

    @Test fun pageMotionUsesWidthAndKeepsBothEdgesAligned() {
        for (width in listOf(320f, 1220f, 3200f)) {
            for (step in listOf(-1, 1)) {
                assertEquals(width * step, viewerPageOffset(width, step, 0f, incoming = true), 0.01f)
                assertEquals(0f, viewerPageOffset(width, step, 0f, incoming = false), 0.01f)
                for (fraction in listOf(0.2f, 0.5f, 0.9f)) {
                    val entering = viewerPageOffset(width, step, fraction, incoming = true)
                    val leaving = viewerPageOffset(width, step, fraction, incoming = false)
                    assertEquals(width * step, entering - leaving, 0.01f)
                }
                assertEquals(0f, viewerPageOffset(width, step, 1f, incoming = true), 0.01f)
                assertEquals(-width * step, viewerPageOffset(width, step, 1f, incoming = false), 0.01f)
            }
        }
    }
}
