package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageTemplate
import org.junit.Assert.*
import org.junit.Test

class CollageUiStateTest {
    @Test fun longLayoutAcceptsTwoToTenPhotos() {
        val state = CollageUiState(template = CollageTemplate.VerticalLong)
        for (n in 0..10) {
            val selected = state.copy(photoPaths = List(n) { "$it.jpg" })
            assertEquals(n >= 2, selected.canGenerate)
            assertEquals(n, selected.usedCount)
            assertFalse(selected.copy(isGenerating = true).canGenerate)
        }
    }

    @Test fun gridRequiresExactCountAndNeverTruncatesSelectedPhotos() {
        val state = CollageUiState(template = CollageTemplate.Grid4)
        assertFalse(state.copy(photoPaths = List(3) { "$it.jpg" }).canGenerate)
        val filled = state.copy(photoPaths = List(4) { "$it.jpg" })
        assertTrue(filled.canGenerate)
        assertEquals(4, filled.usedCount)
        val overfilled = state.copy(photoPaths = List(5) { "$it.jpg" })
        assertFalse(overfilled.canGenerate)
        assertEquals(5, overfilled.usedCount)
    }
}
