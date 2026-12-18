package com.watermark.camera.ui.gallery

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class GalleryPhotoMotionGeometryTest {
    @Test fun preservesWholePhotoAtViewerEnd() {
        val screen = Rect(0f, 0f, 400f, 800f)
        assertEquals(Rect(0f, 300f, 400f, 500f), fitPhotoRect(screen, 800, 400))
        assertEquals(Rect(0f, 0f, 400f, 800f), fitPhotoRect(screen, 400, 800))
        assertEquals(Rect(100f, 0f, 300f, 800f), fitPhotoRect(screen, 200, 800))
    }

    @Test fun gridEndpointUsesExactlyCentredCrop() {
        val square = Rect(0f, 0f, 100f, 100f)
        assertEquals(Rect(0.25f, 0f, .75f, 1f), cropPhotoSource(square, 200, 100))
        assertEquals(Rect(0f, .375f, 1f, .625f), cropPhotoSource(square, 100, 400))
    }

    @Test fun offscreenOrClippedTileIsNotAViableReturnTarget() {
        val tile = Rect(1f, 3f, 201f, 203f)
        assertTrue(tileIsFullyVisible(tile, tile))
        assertFalse(tileIsFullyVisible(tile, Rect(1f, 103f, 201f, 203f)))
        assertFalse(tileIsFullyVisible(tile, Rect.Zero))
    }
}
