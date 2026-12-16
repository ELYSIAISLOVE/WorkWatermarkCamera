package com.watermark.camera.ui.camera

import org.junit.Assert.assertEquals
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
}
