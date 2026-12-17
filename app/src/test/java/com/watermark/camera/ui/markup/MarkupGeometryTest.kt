package com.watermark.camera.ui.markup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkupGeometryTest {
    @Test fun letterboxStartsAreRejectedAndDragEndIsClamped() {
        val rect = fitMarkRect(300f, 600f, 400, 300)
        assertEquals(MarkRect(0f, 187.5f, 300f, 225f), rect)
        assertNull(rect.normalized(100f, 100f, clamp = false))
        assertEquals(MarkPoint(0.5f, 0.5f), rect.normalized(150f, 300f, clamp = false))
        assertEquals(MarkPoint(1f, 0f), rect.normalized(400f, 90f, clamp = true))
    }

    @Test fun noisyTapAndCollapsedRectangleAreIgnored() {
        val rect = MarkRect(0f, 0f, 240f, 320f)
        val origin = MarkPoint(.1f, .1f)
        assertFalse(rect.meaningful(MarkStroke(MarkTool.ARROW, origin, MarkPoint(.11f, .11f), 0), 7f))
        assertFalse(rect.meaningful(MarkStroke(MarkTool.RECTANGLE, origin, MarkPoint(.11f, .7f), 0), 7f))
        assertTrue(rect.meaningful(MarkStroke(MarkTool.RECTANGLE, origin, MarkPoint(.2f, .7f), 0), 7f))
        assertTrue(rect.meaningful(MarkStroke(MarkTool.ARROW, origin, MarkPoint(.11f, .7f), 0), 7f))
    }

    @Test fun smallImagesStayFullSizeAndLargeImagesRespectBothCaps() {
        assertEquals(1, markupSampleSize(1200, 1600, 4_200_000, 4096))
        assertEquals(2, markupSampleSize(4000, 3000, 4_200_000, 4096))
        assertEquals(4, markupSampleSize(110, 16_000, 4_200_000, 4096))
        val oddSample = markupSampleSize(4001, 3001, 3_001_000, 4096)
        assertEquals(4, oddSample)
    }
}
