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

    @Test fun dragFollowsWidthAtOneToOneAndCannotExposePastEitherEnd() {
        assertEquals(-.25f, viewerDragFraction(-80f, 320f, false, true), 0f)
        assertEquals(.25f, viewerDragFraction(80f, 320f, true, false), 0f)
        assertEquals(0f, viewerDragFraction(80f, 320f, false, true), 0f)
        assertEquals(0f, viewerDragFraction(-80f, 320f, true, false), 0f)
        assertEquals(1f, viewerDragFraction(800f, 320f, true, true), 0f)
        assertEquals(-1f, viewerDragFraction(-800f, 320f, true, true), 0f)
        assertEquals(0f, viewerDragFraction(180f, 0f, true, true), 0f)
    }

    @Test fun releaseDistinguishesSlowDragFlickDiagonalAndReversal() {
        fun direction(dx: Float, dy: Float = 0f, vx: Float = 0f, vy: Float = 0f) =
            viewerReleaseDirection(dx, dy, vx, vy, 64f, 20f, 720f, true, true)
        assertEquals(1, direction(-80f))
        assertEquals(-1, direction(80f))
        assertNull(direction(-30f))
        assertEquals(1, direction(-30f, vx = -1050f))
        assertNull(direction(-12f, vx = -2000f))
        assertNull(direction(-30f, vx = 1050f))
        assertNull(direction(-30f, dy = 26f, vx = -1050f))
        assertEquals(1, direction(-30f, dy = 22f, vx = -1050f))
        assertNull(direction(-30f, vx = -1050f, vy = 1030f))
    }

    @Test fun finishingStartsWhereDragEndsAndSkipsAnimationWhenDisabled() {
        for (step in listOf(-1, 1)) {
            val width = 1220f
            val drag = -step * .63f
            val start = -drag * step
            assertEquals(width * drag, viewerPageOffset(width, step, start, incoming = false), .01f)
        }
        assertEquals(220, viewerRemainingDuration(220, 1f))
        assertEquals(110, viewerRemainingDuration(220, .5f))
        assertEquals(0, viewerRemainingDuration(220, 0f))
        assertEquals(0, viewerRemainingDuration(0, .65f))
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
