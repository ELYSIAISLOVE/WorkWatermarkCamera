package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageRect
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.SheetSlot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollageEditMotionTest {
    @Test fun allCornersFitTheCellThroughAFullQuarterTurn() {
        val photo = CollageRect(0f, 30f, 100f, 70f)
        val cell = CollageRect(0f, 0f, 100f, 100f)
        for (a in 0..90) {
            val dest = collageTurnRect(photo, cell, a.toFloat())
            assertEquals(2.5f, dest.width / dest.height, .0002f)
            val angle = a * PI / 180.0
            val w = abs(cos(angle)) * dest.width + abs(sin(angle)) * dest.height
            val h = abs(sin(angle)) * dest.width + abs(cos(angle)) * dest.height
            assertTrue("At $a deg: $w x $h", w <= 100.001 && h <= 100.001)
        }
        assertEquals(photo, collageTurnRect(photo, cell, 0f))
        val tall = CollageRect(90f, 5f, 110f, 135f)
        val narrow = CollageRect(80f, 5f, 120f, 135f)
        assertEquals(40f, collageTurnRect(tall, narrow, 90f).height, .0002f)
        val tallCell = CollageRect(0f, 0f, 100f, 200f)
        val landscape = CollageRect(0f, 85f, 100f, 115f)
        val fittedFinish = collageTurnRect(landscape, tallCell, 90f)
        assertEquals("Matches the next preview instead of snapping to a larger crop", 200f, fittedFinish.width, .0002f)
        assertEquals(60f, fittedFinish.height, .0002f)
    }

    @Test fun onlyAFrameChangeWithTheMatchingContentCanUseThePreviousCrop() {
        val before = key()
        val after = before.copy(immediate = before.immediate.copy(frame = CollageFrame.BLUE_DOCUMENT),
            heading = CollageHeading("巡检记录", date = "2026-12-18"))
        assertTrue(after.matchesFrameChange(before, CollageFrame.BLUE_DOCUMENT))
        assertFalse(after.copy(heading = after.heading.copy(title = "其他")).matchesFrameChange(before, CollageFrame.BLUE_DOCUMENT))
        assertFalse(after.copy(spacing = 7f).matchesFrameChange(before, CollageFrame.BLUE_DOCUMENT))
        assertFalse(after.copy(immediate = after.immediate.copy(width = 640)).matchesFrameChange(before, CollageFrame.BLUE_DOCUMENT))
        assertFalse(after.forOrder(listOf("b", "a")).matchesFrameChange(before, CollageFrame.BLUE_DOCUMENT))
    }

    @Test fun outputKeyIsAdvancedOnceAndLandsOnTheExactRotatedSource() {
        val initial = key()
        val first = initial.forQuarterTurn("a")
        assertEquals(mapOf("a" to 1), first.immediate.turns)
        assertEquals(mapOf("a" to 2), first.forQuarterTurn("a").immediate.turns)
        val whole = (1..4).fold(initial) { key, _ -> key.forQuarterTurn("a") }
        assertEquals(initial, whole)
        assertFalse(initial.forQuarterTurn("b") == first)
    }

    @Test fun headerNeverIncludesTheFirstPhotoSlotOrAssumesASortedList() {
        val first = SheetSlot(CollageRect(0f, .16f, .4f, .4f), CollageRect(.04f, .19f, .35f, .35f))
        val second = SheetSlot(CollageRect(0f, .4f, .4f, .6f), CollageRect(.03f, .42f, .35f, .56f))
        assertEquals(.16f, collageHeaderCut(listOf(second, first)))
        assertEquals(0f, collageHeaderCut(emptyList()))
        assertEquals(0f, collageHeaderCut(listOf(first.copy(slot = first.slot.copy(top = 0f)))))
    }

    @Test fun mixedAspectMovesOnlyWhenTheGridIsFixedAndPhotoStaysCentered() {
        val first = SheetSlot(CollageRect(0f, 0f, .4f, .4f), CollageRect(.1f, 0f, .3f, .4f))
        val second = SheetSlot(CollageRect(.6f, 0f, 1f, .4f), CollageRect(.6f, .1f, 1f, .3f))
        val slots = listOf(first, second)
        assertFalse(canAnimateGridReorder(slots, emptySet()))
        assertTrue(canAnimateGridReorder(slots, emptySet(), fixedCellGeometry = true))
        assertFalse(canAnimateGridReorder(slots, setOf(1), fixedCellGeometry = true))
        val moved = recenterCollageCrop(first, second)
        assertEquals(first.photo.width, moved.width, .0001f)
        assertEquals(first.photo.height, moved.height, .0001f)
        assertEquals(.8f, (moved.left + moved.right) / 2f, .0001f)
    }

    private fun key() = CollagePreviewKey(
        CollageImmediateKey(listOf("a", "b"), CollageTemplate.Grid4, CollageFrame.PLAIN, emptyMap(), false, 2, 320),
        CollageHeading("巡检记录"), 2f, 7f,
    )
}
