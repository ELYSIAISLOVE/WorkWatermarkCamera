package com.watermark.camera.ui.guide

import com.watermark.camera.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Test

class GuideStepsTest {
    @Test fun startsAtShutterAndOnlyMovesToGalleryAfterGalleryShortcut() {
        val all = generateSequence(GuideStep.CAPTURE) { it.next() }.toList()
        assertEquals(listOf(GuideStep.CAPTURE, GuideStep.WATERMARK, GuideStep.GALLERY, GuideStep.COLLAGE), all)
        assertEquals(listOf(Routes.CAMERA, Routes.CAMERA, Routes.CAMERA, Routes.GALLERY), all.map { it.route })
    }
}
