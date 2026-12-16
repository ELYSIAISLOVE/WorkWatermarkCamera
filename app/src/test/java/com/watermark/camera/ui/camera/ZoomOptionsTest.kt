package com.watermark.camera.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomOptionsTest {
    @Test
    fun noZoomRangeNeedsNoLandscapeRail() {
        assertTrue(zoomOptions(1f, 1f).isEmpty())
    }

    @Test
    fun landscapeAndPortraitShareOrderedZoomStops() {
        assertEquals(listOf(1f, 2f, 3f, 8f), zoomOptions(1f, 8f))
        assertEquals(listOf(1f, 2f, 3f), zoomOptions(1f, 3f))
        assertEquals(listOf(2f, 3f, 5f), zoomOptions(1.6f, 5f))
    }

    @Test
    fun fineDragIsMultiplicativeAndCannotGoBeyondTheAvailableZoom() {
        assertEquals(4f, zoomAfterDrag(2f, 1f, 16f, .25f), 0.001f)
        assertEquals(1f, zoomAfterDrag(2f, 1f, 16f, -1f), 0.001f)
        assertEquals(16f, zoomAfterDrag(2f, 1f, 16f, 5f), 0.001f)
    }

    @Test
    fun currentValueLandsUnderTheFixedIndex() {
        val current = kotlin.math.ln(1.9f)
        val range = kotlin.math.ln(8f)
        assertEquals(0f, zoomArcOffset(current, current, range), 0.001f)
        assertTrue(zoomArcOffset(kotlin.math.ln(4f), current, range) > 0f)
        assertTrue(zoomArcOffset(kotlin.math.ln(1f), current, range) < 0f)
    }

    @Test
    fun fixedStopsUseDeviceRangeAndTheWheelCanGoBeyondTheLastButton() {
        assertEquals(listOf(.6f, 1f, 2f, 3f, 10f, 20f), zoomOptions(.6f, 30f))
        assertEquals(listOf(1f, 2f, 2.5f), zoomOptions(1f, 2.5f))
        assertEquals(30f, zoomAfterDrag(10f, .6f, 30f, 1f), .001f)
        assertTrue(zoomOptions(1f, Float.NaN).isEmpty())
    }
    @Test fun twentyTimesAppearsOnlyAtSupportedLensRange() {
        assertFalse(20f in zoomOptions(1f, 19.999f))
        assertTrue(20f in zoomOptions(1f, 20f))
        assertTrue(20f in zoomOptions(1f, 30f))
        assertEquals("19.9x", formatZoomForLens(19.98f, 19.99f))
        assertEquals("20x", formatZoomForLens(20f, 20f))
    }

    @Test fun hapticsFollowMajorMovementNotFramesAndRespectEnds() {
        val gate = ZoomHapticTicks()
        val presets = zoomOptions(1f, 30f)
        fun tick(from: Float, to: Float, ms: Long) = gate.shouldTick(from, to, 1f, 30f, presets, ms)
        assertFalse(tick(1.1f, 1.12f, 0L))
        assertTrue(tick(1.8f, 2.01f, 100L))
        assertFalse(tick(2.01f, 2.9f, 120L)) // Fast gestures coalesce.
        assertFalse(tick(2.01f, 1.99f, 180L)) // Not a buzz if the finger shakes at the same stop.
        assertTrue(tick(2.9f, 3.1f, 260L))
        assertTrue(tick(19.8f, 20f, 340L))
        assertFalse(tick(30f, 30f, 500L))
        gate.beginDrag()
        assertTrue(tick(19.8f, 20f, 510L))
    }
}
