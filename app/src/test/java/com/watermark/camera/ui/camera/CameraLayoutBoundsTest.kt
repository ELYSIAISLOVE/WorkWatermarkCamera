package com.watermark.camera.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraLayoutBoundsTest {
    @Test fun previewAndDialAreTheSameSizeRotatedAfterReservingTheSameControls() {
        val screens = listOf(360f to 480f, 360f to 640f, 360f to 780f, 360f to 840f, 320f to 568f, 280f to 497f)
        screens.forEach { (short, long) ->
            val chrome = cameraChromeBounds(short, long, false, toolsMin = 72f, shutterMin = 96f)
            assertEquals(chrome, cameraChromeBounds(long, short, true, toolsMin = 72f, shutterMin = 96f))
            assertTrue(chrome.shutterStrip > chrome.toolStrip)
            val availableLong = long - chrome.toolStrip - chrome.shutterStrip
            val portrait = cameraFrameBounds(short, availableLong, false)
            val landscape = cameraFrameBounds(availableLong, short, true)

            assertTrue(portrait.width > 0f)
            assertTrue(portrait.width <= short)
            assertEquals(availableLong, portrait.height, .01f)
            assertEquals(4f / 3f, portrait.height / portrait.width, .0001f)
            assertEquals(portrait.width, landscape.height, .01f)
            assertEquals(portrait.height, landscape.width, .01f)

            val portraitFace = zoomFaceBounds(portrait.width, portrait.height)
            val landscapeFace = zoomFaceBounds(landscape.height, landscape.width)
            assertEquals(portrait.width, portraitFace.span, .01f)
            assertEquals(portraitFace, landscapeFace)
        }
    }

    @Test fun wideLandscapeDialDoesNotUseTheOldNarrow72DpRail() {
        val frame = cameraFrameBounds(640f - 168f, 360f, true)
        val face = zoomFaceBounds(frame.height, frame.width)
        assertTrue(face.depth > 100f)
        assertTrue(face.span > 320f)
    }

    @Test fun dialDepthFitsConstrainedWindowsAndShutterKeepsTouchTarget() {
        assertEquals(44f, zoomFaceBounds(300f, 44f).depth, .01f)
        assertEquals(88f, landscapeShutterTouch(240f, 88f), 0f)
        for (h in listOf(160f, 175f, 190f, 200f, 280f)) {
            assertTrue(landscapeShutterTouch(h, 88f) >= 48f)
            assertTrue(landscapeShutterTouch(h, 88f) + 112f <= h)
        }
    }

    @Test fun nativeReferenceUsesFull943PixelShortAxisInEitherOrientation() {
        val long = 2048f
        val short = 943f
        // Express all values in physical pixels for this reference comparison.
        val chrome = cameraChromeBounds(long, short, true, toolsMin = 200f, shutterMin = 270f)
        val frame = cameraFrameBounds(long - chrome.toolStrip - chrome.shutterStrip, short, true)
        val rotated = cameraFrameBounds(short, long - chrome.toolStrip - chrome.shutterStrip, false)
        assertEquals(943f, frame.height, .01f)
        assertEquals(1257.33f, frame.width, .02f)
        assertEquals(263.56f, chrome.toolStrip, .02f)
        assertEquals(frame.width, rotated.height, .01f)
        assertEquals(frame.height, rotated.width, .01f)
    }

    @Test fun preservingTouchableControlsOnlyReducesThePreviewOnShortWindows() {
        val chrome = cameraChromeBounds(470f, 340f, true, toolsMin = 90f, shutterMin = 96f)
        val frame = cameraFrameBounds(470f - chrome.toolStrip - chrome.shutterStrip, 340f, true)
        assertEquals(90f, chrome.toolStrip, .01f)
        assertEquals(96f, chrome.shutterStrip, .01f)
        assertEquals(4f / 3f, frame.width / frame.height, .0001f)
    }

    @Test fun onePointFiveKAndTwoKPanelsKeepTheSameFrameRulesWhenDisplaySizeIncreases() {
        val displays = listOf(
            Triple(1220f, 2712f, 3.0f),
            Triple(1440f, 3120f, 3.5f),
        )
        for ((pixelWidth, pixelHeight, density) in displays) for (displaySize in listOf(1f, 1.18f, 1.30f)) {
            val short = pixelWidth / (density * displaySize)
            val long = pixelHeight / (density * displaySize)
            val chrome = cameraChromeBounds(short, long, false, toolsMin = 72f, shutterMin = 96f)
            val landscapeChrome = cameraChromeBounds(long, short, true, toolsMin = 72f, shutterMin = 96f)
            assertEquals(chrome, landscapeChrome)
            val remaining = long - chrome.toolStrip - chrome.shutterStrip
            val portrait = cameraFrameBounds(short, remaining, false)
            val landscape = cameraFrameBounds(remaining, short, true)
            assertEquals(portrait.height, landscape.width, .01f)
            assertEquals(portrait.width, landscape.height, .01f)
            assertEquals(4f / 3f, landscape.width / landscape.height, .0001f)
            assertTrue(landscape.width <= remaining && landscape.height <= short)
            assertTrue(landscapeShutterTouch(short, 88f) >= 48f)
        }
    }
    @Test fun narrowPortraitAndShortLandscapeKeepThreeNonOverlappingTouchTargets() {
        for (span in listOf(144f, 156f, 168f, 175f, 176f, 192f, 240f)) {
            val side = if (span < 176f) 48f else 56f
            val shutter = captureShutterTouch(span, 88f, side)
            assertTrue(shutter >= 48f)
            assertTrue(shutter + side * 2 <= span)
        }
    }

}
