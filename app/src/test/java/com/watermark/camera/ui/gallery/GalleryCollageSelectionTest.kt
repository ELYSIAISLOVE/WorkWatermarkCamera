package com.watermark.camera.ui.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryCollageSelectionTest {
    @Test
    fun passesNineTenAndTwentySevenWithoutChangingTheSelectionOrder() {
        for (count in listOf(9, 10, 27)) {
            val expected = (1..count).reversed().map { "content://work/photos/$it" }
            assertEquals(
                GalleryCollageSelection.Ready(expected),
                galleryCollageSelection(expected.toSet(), expected.sorted().toSet()),
            )
        }
    }

    @Test
    fun rejectsTwentyEightWithoutReturningATruncatedList() {
        val sources = (1..28).mapTo(linkedSetOf()) { "content://work/photos/$it" }
        val result = galleryCollageSelection(sources, sources) as GalleryCollageSelection.Blocked
        assertTrue(result.message.contains("27"))
    }

    @Test
    fun rejectsUnavailableOriginalRatherThanQuietlySkippingIt() {
        val sources = setOf("original-a", "original-b", "original-c")
        assertTrue(galleryCollageSelection(sources, sources - "original-b") is GalleryCollageSelection.Blocked)
    }
}
