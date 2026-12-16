package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.fitDimensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollageLayoutRulesTest {
    @Test fun fixedGridRejectsTooManyPhotos() {
        assertFalse(CollageTemplate.Grid4.fitsPhotoCount(5))
        assertTrue(CollageTemplate.Grid4.fitsPhotoCount(4))
        assertTrue(CollageTemplate.VerticalLong.fitsPhotoCount(5))
        assertFalse(CollageTemplate.VerticalLong.fitsPhotoCount(11))
    }

    @Test fun everyPermittedCountHasARecommendedTemplateThatUsesAllPhotos() {
        for (count in 2..10) assertTrue(recommendedCollageTemplate(count).fitsPhotoCount(count))
    }

    @Test fun mixedAspectRatiosKeepFullImage() {
        val portrait = fitDimensions(400f, 800f, 120f, 120f)
        assertEquals(60f, portrait.first, .001f)
        assertEquals(120f, portrait.second, .001f)
        val landscape = fitDimensions(800f, 400f, 120f, 120f)
        assertEquals(120f, landscape.first, .001f)
        assertEquals(60f, landscape.second, .001f)
    }
}
