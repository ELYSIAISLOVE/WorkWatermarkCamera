package com.watermark.camera.data.collage

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class CollageWorkspaceGeometryTest {
    @Test fun twoPortraitsPairAndWidePhotoSpansTheNextRowWithoutCropping() {
        val geometry = denseCollageGeometry(listOf(3f to 4f, 3f to 4f, 4f to 3f), 620f, 10f, 4f, 40f)
        val (a, b, c) = geometry.slots.map { it.photo }
        assertEquals(50f, a.top, .001f)
        assertEquals(10f, c.left, .001f)
        assertEquals(610f, c.right, .001f)
        assertEquals(a.top, b.top, .001f)
        assertEquals(a.bottom, b.bottom, .001f)
        assertEquals(4f, b.left - a.right, .001f)
        assertEquals(4f, c.top - a.bottom, .001f)
        assertEquals(.75f, a.width / a.height, .0001f)
        assertEquals(4f / 3f, c.width / c.height, .0001f)
    }

    @Test fun grid27KeepsThreeColumnsAndHoldsNoBlankSlotsInPartialRows() {
        val sequence = List(27) { if (it % 4 == 0) 18f to 4f else 3f to 4f }
        for (count in listOf(8, 9, 10, 25, 26, 27)) {
            val geometry = collageSheetGeometry(sequence.take(count), 3, false, 1440f, 36f, 6f, 100f)
            assertEquals(count, geometry.slots.size)
            geometry.slots.forEachIndexed { i, item ->
                assertEquals(geometry.slots[i % 3].slot.left, item.slot.left, .001f)
                assertEquals(i / 3, geometry.slots.take(i + 1).map { it.slot.top }.distinct().lastIndex)
                assertEquals(sequence[i].first / sequence[i].second, item.photo.width / item.photo.height, .001f)
            }
            if (count % 3 == 1) assertEquals(36f, geometry.slots.last().slot.left, .001f)
        }
    }

    @Test fun threeWideGridUsesLeadingPortraitAspectWithoutChangingColumnWidths() {
        val dimensions = listOf(3f to 4f, 3f to 4f, 3f to 4f, 4f to 3f)
        val grid = collageSheetGeometry(dimensions, 3, false, 600f, 10f, 5f, 80f, adaptGridAspect = true)
        grid.slots.take(3).forEach { assertEquals(it.slot, it.photo) }
        val last = grid.slots.last()
        assertEquals(10f, last.slot.left, .001f)
        assertEquals(5f, last.slot.top - grid.slots.first().slot.bottom, .001f)
        assertEquals(4f / 3f, last.photo.width / last.photo.height, .001f)
    }

    @Test fun randomizedDenseRowsDoNotChangeOrderOrAspectRatio() {
        val random = Random(927)
        repeat(500) {
            val source = List(random.nextInt(2, 11)) { random.nextInt(50, 8000).toFloat() to random.nextInt(50, 8000).toFloat() }
            val geometry = denseCollageGeometry(source, 1440f, 36f, 5f, 234f)
            geometry.slots.zip(source).forEach { (slot, dims) ->
                assertEquals(dims.first / dims.second, slot.photo.width / slot.photo.height, .025f)
                assertEquals(slot.slot, slot.photo)
                assertTrue(slot.photo.left >= 35.9f && slot.photo.right <= 1404.1f)
            }
            geometry.slots.zipWithNext().forEach { (a, b) ->
                if (a.slot.top == b.slot.top) assertEquals(5f, b.slot.left - a.slot.right, .003f)
                else assertEquals(5f, b.slot.top - a.slot.bottom, .003f)
            }
        }
    }

    @Test fun longSheetRetainsTheHeaderAndEachPhotoFitsWhole() {
        val sources = listOf(900f to 1600f, 1800f to 900f, null, 1600f to 900f)
        val sheet = collageSheetGeometry(sources, 1, true, 1440f, 36f, 24f, 202f)
        assertEquals(238f, sheet.slots.first().slot.top, .001f)
        assertEquals(sheet.slots.last().slot.bottom + 36, sheet.height, .001f)
        sheet.slots.zipWithNext().forEach { (previous, next) ->
            assertEquals(24f, next.slot.top - previous.slot.bottom, .001f)
        }
        assertEquals(sheet.slots[2].slot, sheet.slots[2].photo)
        assertEquals(9f / 16f, sheet.slots[0].photo.width / sheet.slots[0].photo.height, .0001f)
        assertEquals(2f, sheet.slots[1].photo.width / sheet.slots[1].photo.height, .0001f)
    }

    @Test fun letterboxIsOnlyADropTargetAndGuttersAreNotDropTargets() {
        val sheet = collageSheetGeometry(listOf(3f to 4f, 4f to 3f), 2, false, 1440f, 36f, 24f, 150f)
        val first = sheet.slots[0]
        val second = sheet.slots[1]
        fun norm(rect: CollageRect) = rect.normalized(sheet.width, sheet.height)
        val slot = norm(first.slot)
        val image = norm(first.photo)
        val midY = (image.top + image.bottom) / 2
        val letterboxX = (slot.left + image.left) / 2
        assertTrue(slot.contains(letterboxX, midY))
        assertFalse(image.contains(letterboxX, midY))
        val gutter = (slot.right + norm(second.slot).left) / 2
        assertTrue(sheet.slots.none { norm(it.slot).contains(gutter, midY) })
        assertTrue(sheet.slots.none { norm(it.slot).contains(.5f, .01f) })
    }

    @Test fun randomizedMixedSizesAndFramePaddingNeverClipAFittedPhoto() {
        val random = Random(20261216)
        repeat(1000) {
            val vertical = random.nextBoolean()
            val columns = if (vertical) 1 else random.nextInt(2, 4)
            val dimensions = List(if (vertical) random.nextInt(2, 11) else columns * columns) {
                if (random.nextInt(8) == 0) null else
                    (random.nextInt(60, 4000).toFloat() to random.nextInt(60, 4000).toFloat())
            }
            val sheet = collageSheetGeometry(dimensions, columns, vertical, 1440f, random.nextInt(0, 48).toFloat(),
                random.nextInt(0, 73).toFloat(), random.nextInt(0, 205).toFloat())
            assertEquals(dimensions.size, sheet.slots.size)
            sheet.slots.zip(dimensions).forEach { (entry, photo) ->
                val n = entry.photo.normalized(sheet.width, sheet.height)
                assertTrue(n.left >= -.00001f && n.top >= -.00001f && n.right <= 1.00001f && n.bottom <= 1.00001f)
                assertTrue(entry.photo.left >= entry.slot.left - .05f && entry.photo.right <= entry.slot.right + .05f)
                assertTrue(entry.photo.top >= entry.slot.top - .05f && entry.photo.bottom <= entry.slot.bottom + .05f)
                if (photo != null) assertEquals(photo.first / photo.second, entry.photo.width / entry.photo.height, .01f)
            }
        }
    }
}
