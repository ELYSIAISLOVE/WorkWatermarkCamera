package com.watermark.camera.data.collage

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.roundToInt

class CollagePreviewBudgetTest {
    private val mib = 1024L * 1024
    private val ample = PreviewResources(false, false, 384, 280 * mib, 1800 * mib)

    @Test fun realViewportAndAvailableMemoryDrivePixelCount() {
        val high = collagePreviewBudget(1440, ample)
        val low = collagePreviewBudget(1440, ample.copy(lowRam = true, lowMemory = true, heapFree = 30 * mib))
        val narrow = collagePreviewBudget(480, ample)
        assertTrue(high.widthPx > 1000)
        assertTrue(high.pixels > 3_000_000)
        assertTrue(high.pixels > low.pixels)
        assertTrue(high.widthPx > low.widthPx)
        assertTrue(narrow.widthPx <= 530)
        assertTrue(low.sourceEdgePx < high.sourceEdgePx)
    }

    @Test fun budgetsRemainBoundedEvenForExtremeSheetAspect() {
        for (height in listOf(600f, 2000f, 3400f, 16_000f, 100_000f)) {
            for (r in listOf(ample, ample.copy(lowRam = true, lowMemory = true, heapFree = 0, systemFreeAboveThreshold = 0))) {
                val budget = collagePreviewBudget(Int.MAX_VALUE, r)
                val scale = budget.scale(1440f, height)
                assertTrue(scale.isFinite() && scale in 0f..1f)
                val w = (1440f * scale).roundToInt().coerceAtLeast(1)
                val h = (height * scale).roundToInt().coerceAtLeast(1)
                assertTrue(h <= budget.longEdgePx + 1)
                assertTrue(w.toLong() * h <= budget.pixels + 3500L)
            }
        }
    }

    @Test fun unusualTextStaysLiteralAndDoesNotBreakTheReportLine() {
        val raw = "A/../B（巡检）🧰\n<标签>&\u202e尾\u0000"
        val label = collageLabel(raw, 38)
        assertEquals("A/../B（巡检）🧰 <标签>&尾", label)
        assertEquals("好🧰", collageLabel("好🧰再", 2))
        assertEquals(32, collageLabel("好".repeat(8000), 32).length)
        assertFalse(validCollageImageSize(Int.MAX_VALUE, Int.MAX_VALUE))
        assertTrue(validCollageImageSize(16_320, 12_240))
        assertFalse(validCollageImageSize(24_576, 24_576))
        assertFalse(validCollageImageSize(0, 2))
    }
}
