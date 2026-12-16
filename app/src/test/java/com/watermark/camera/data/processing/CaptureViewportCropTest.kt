package com.watermark.camera.data.processing

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureViewportCropTest {
    @Test fun existingFourThreeAndRoundingStayUncropped() {
        assertEquals(CaptureCrop(0, 0, 4032, 3024), captureViewportCrop(
            4032, 3024, 4032, 3024, CaptureCrop(0, 0, 4032, 3024),
        ))
        assertEquals(CaptureCrop(0, 0, 749, 1000), captureViewportCrop(
            749, 1000, 1498, 2000, CaptureCrop(0, 0, 1498, 2000),
        ))
    }

    @Test fun cameraXCropUsesItsActualPositionAfterSampling() {
        val actual = captureViewportCrop(1920, 1080, 3840, 2160, CaptureCrop(560, 0, 3440, 2160))
        assertEquals(CaptureCrop(280, 0, 1720, 1080), actual)
    }

    @Test fun fallbackIsCenteredForBothOrientations() {
        assertEquals(CaptureCrop(240, 0, 1680, 1080), captureViewportCrop(
            1920, 1080, 1920, 1080, CaptureCrop(0, 0, 1920, 1080),
        ))
        assertEquals(CaptureCrop(0, 240, 1080, 1680), captureViewportCrop(
            1080, 1920, 1920, 1080, CaptureCrop(240, 0, 1680, 1080),
        ))
    }

    @Test fun invalidProxyCropCannotAddressOutsideJpeg() {
        assertEquals(CaptureCrop(240, 0, 1680, 1080), captureViewportCrop(
            1920, 1080, 1920, 1080, CaptureCrop(-5, 0, 1925, 1080),
        ))
    }
}
