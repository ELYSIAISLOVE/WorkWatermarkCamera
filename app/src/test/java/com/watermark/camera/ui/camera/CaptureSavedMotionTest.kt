package com.watermark.camera.ui.camera

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureSavedMotionTest {
    @Test fun wholePhotoStartsAtTheViewfinderAndEndsAtTheMeasuredAlbum() {
        for ((preview, album, w, h) in listOf(
            Quad(Rect(0f, 54f, 320f, 480f), Rect(4f, 510f, 52f, 558f), 300, 400),
            Quad(Rect(60f, 0f, 591f, 320f), Rect(612f, 253f, 660f, 301f), 400, 300),
        )) {
            val start = savedPhotoBounds(preview, album, 0f, w, h)
            val middle = savedPhotoBounds(preview, album, 0.5f, w, h)
            val end = savedPhotoBounds(preview, album, 1f, w, h)
            assertEquals(preview.center.x, start.center.x, 0.01f)
            assertEquals(preview.center.y, start.center.y, 0.01f)
            assertEquals(album.center.x, end.center.x, 0.01f)
            assertEquals(album.center.y, end.center.y, 0.01f)
            assertTrue(start.width >= preview.width - .01f || start.height >= preview.height - .01f)
            assertTrue(start.width <= preview.width + .01f && start.height <= preview.height + .01f)
            assertTrue(start.width > middle.width && middle.width > end.width)
            assertTrue(end.width < album.width && end.height < album.height)
            listOf(start, middle, end).forEach { rect ->
                assertEquals(w.toFloat() / h, rect.width / rect.height, .001f)
            }
        }
    }

    @Test fun tinyWindowDoesNotUpscaleThePhoto() {
        val preview = Rect(0f, 20f, 32f, 48f)
        val album = Rect(72f, 40f, 120f, 88f)
        val start = savedPhotoBounds(preview, album, -1f, 300, 400)
        val end = savedPhotoBounds(preview, album, 2f, 300, 400)
        assertTrue(end.width <= start.width + 0.01f)
        assertEquals(album.center.x, end.center.x, 0.01f)
    }

    @Test fun completeSaveHasNoBannerButIncompleteSaveKeepsItsWarning() {
        assertNull(captureSavedWarning(exifWritten = true, indexed = true))
        assertNotNull(captureSavedWarning(exifWritten = true, indexed = false))
        assertNotNull(captureSavedWarning(exifWritten = false, indexed = true))
        assertNotNull(captureSavedWarning(exifWritten = false, indexed = false))
    }

    private data class Quad(val preview: Rect, val album: Rect, val w: Int, val h: Int)
}
