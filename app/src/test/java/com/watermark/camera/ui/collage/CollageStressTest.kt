package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.fitDimensions
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class CollageStressTest {
    @Test fun fullImageFitsRandomScreenShapesAndRotations() {
        val rng = Random(8710)
        val ratios = listOf(4f/3, 16f/9, 19.5f/9, 21f/9, 1f)
        repeat(150) {
            val rawW = rng.nextInt(40, 12000).toFloat()
            val rawH = rng.nextInt(40, 12000).toFloat()
            for (ratio in ratios) for (landscape in listOf(false, true)) {
                val scale = rng.nextInt(70, 401).toFloat()
                val w = if (landscape) rawH else rawW
                val h = if (landscape) rawW else rawH
                val slotW = if (landscape) scale * ratio else scale
                val slotH = if (landscape) scale else scale * ratio
                val fit = fitDimensions(w,h,slotW,slotH)
                assertTrue(fit.first <= slotW + .002f && fit.second <= slotH + .002f)
                assertTrue(abs(fit.first / w - fit.second / h) < .00001f)
                assertTrue(abs(fit.first-slotW) < .002f || abs(fit.second-slotH) < .002f)
            }
        }
    }

    @Test fun repeatedDraftsKeepOrderRotationsAndUnreachableReference() {
        val rng = Random(1730)
        CollageFrame.entries.forEach { frame ->
            repeat(75) { i ->
                val photos = listOf("content://media/external/images/media/73", "content://documents/missing-$i",
                    "content://documents/YESTERDAY.jpg", "/local/photo-$i.jpg", "content://documents/中文照片").shuffled(rng)
                val draft = CollageDraft(photos, CollageTemplate.ALL.indexOf(CollageTemplate.VerticalLong),
                    frame, CollageHeading("第 $i 次", "东区", "无裁切", "2026-12-16"),
                    mapOf(photos.first() to 1, photos.last() to 3), 7f, 11f)
                var reopened = requireNotNull(CollageDraft.decode(draft.encode()))
                repeat(3) { reopened = requireNotNull(CollageDraft.decode(reopened.encode())) }
                assertEquals(draft, reopened)
                assertTrue(reopened.photos.any { "/missing-" in it })
                assertTrue(CollageTemplate.VerticalLong.fitsPhotoCount(reopened.photos.size))
                assertFalse(CollageTemplate.Grid4.fitsPhotoCount(reopened.photos.size))
            }
        }
    }
}
