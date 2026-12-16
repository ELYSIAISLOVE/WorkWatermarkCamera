package com.watermark.camera.data.watermark

import com.watermark.camera.data.model.WatermarkPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatermarkGeometryTest {
    @Test fun boundsMatchAtPreviewAndPhotoResolutionsForAllUserAnchors() {
        for ((width, height) in listOf(360f to 480f, 480f to 360f, 480f to 480f)) {
            for (x in listOf(0f, .26f, .5f, 1f)) for (y in listOf(0f, .7f, 1f)) {
                val actual = WatermarkGeometry.origin(width, height, 110f, 68f, WatermarkPosition.CENTER, x, y)
                val scaled = WatermarkGeometry.origin(width * 6f, height * 6f, 660f, 408f, WatermarkPosition.CENTER, x, y)
                assertEquals(actual.x, scaled.x / 6f, .0001f)
                assertEquals(actual.y, scaled.y / 6f, .0001f)
            }
        }
    }

    @Test fun defaultAnchorLeavesRoomForZoomButDragReachesItsBottomCorner() {
        val initial = WatermarkGeometry.origin(360f, 480f, 110f, 68f, WatermarkPosition.BOTTOM_LEFT, null, null)
        val dragged = WatermarkGeometry.origin(360f, 480f, 110f, 68f, WatermarkPosition.BOTTOM_LEFT, 0f, 1f)
        assertEquals(initial.x, dragged.x, .001f)
        assertTrue(dragged.y > initial.y)
        assertEquals(480f - 68f - WatermarkGeometry.edge(360f, 480f), dragged.y, .001f)
    }

    @Test fun hitAndDragAreInverseOfUprightRenderingAcrossFourRotations() {
        for (angle in listOf(0, 90, 180, 270)) {
            val plane = WatermarkGeometry.Plane(360f, 480f, angle)
            val upright = WatermarkGeometry.Bounds(
                plane.logicalWidth * .35f, plane.logicalHeight * .19f, 105f, 52f,
            )
            val screen = plane.screenBounds(upright)
            val matched = plane.screenToLogical(screen.centerX, screen.centerY)
            assertEquals(upright.centerX, matched.x, .0001f)
            assertEquals(upright.centerY, matched.y, .0001f)
            for ((x, y) in listOf(0f to 0f, 360f to 0f, 0f to 480f, 320f to 341f)) {
                val local = plane.screenToLogical(x, y)
                val back = plane.logicalToScreen(local.x, local.y)
                assertEquals(x, back.x, .0001f)
                assertEquals(y, back.y, .0001f)
            }
        }
    }

    @Test fun dateAndWeekdayAreOnlyPlacedBesideTimeWhenTheWholeGroupFits() {
        assertTrue(fitsInline(173f, 14f, 198f, 385f))
        assertFalse(fitsInline(173f, 14f, 198f, 365f))
    }
}
