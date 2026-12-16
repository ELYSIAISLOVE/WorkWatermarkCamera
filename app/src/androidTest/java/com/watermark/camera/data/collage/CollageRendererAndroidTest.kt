package com.watermark.camera.data.collage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CollageRendererAndroidTest {
    @Test fun mixedPortraitLandscapeKeepsFourEdgesInPreviewAndExport() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val portrait = markedPhoto(context.cacheDir, 240, 360)
        val landscape = markedPhoto(context.cacheDir, 360, 240)
        try {
            for (preview in listOf(true, false)) {
                val result = renderCollageSheet(
                    context, listOf(portrait.path, landscape.path), CollageTemplate.Grid2,
                    CollageFrame.PLAIN, CollageHeading(), emptyMap(), preview,
                )
                try {
                    assertTrue(result.missing.isEmpty())
                    val sample = collageSheetGeometry(listOf(240f to 360f, 360f to 240f), 2, false, 1440f, 0f, 12f, 0f)
                    for ((i, entry) in sample.slots.withIndex()) {
                        val normalized = entry.photo.normalized(sample.width, sample.height)
                        if (preview) assertEquals(normalized, result.slots[i].photo)
                        checkEdges(result.bitmap, normalized)
                    }
                } finally { result.bitmap.recycle() }
            }
        } finally { portrait.delete(); landscape.delete() }
    }

    @Test fun formalHeadingAndMissingSlotDoNotBecomeAValidSavedReport() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val photo = markedPhoto(context.cacheDir, 240, 360)
        val unavailable = photo.path + ".missing"
        val heading = CollageHeading("现场汇报", "巡查", "备注", "2026-12-16")
        try {
            val result = renderCollageSheet(context, listOf(photo.path, unavailable), CollageTemplate.Grid2,
                CollageFrame.FORMAL, heading, emptyMap(), true)
            try {
                assertEquals(setOf(1), result.missing)
                assertEquals(2, result.slots.size)
                assertFalse(result.slots.any { it.slot.contains(.5f, .04f) })
                assertEquals(0xFF183831.toInt(), result.bitmap.getPixel(result.bitmap.width / 2, 8))
            } finally { result.bitmap.recycle() }
            val exported = runCatching { renderCollageSheet(context, listOf(photo.path, unavailable), CollageTemplate.Grid2,
                CollageFrame.FORMAL, heading, emptyMap(), false) }
            assertTrue(exported.isFailure)
        } finally { photo.delete() }
    }

    private fun markedPhoto(directory: File, width: Int, height: Int): File {
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            canvas.drawColor(Color.WHITE)
            val paint = Paint()
            fun mark(rect: Rect, color: Int) { paint.color = color; canvas.drawRect(rect, paint) }
            mark(Rect(0, 0, width, height / 8), Color.RED)
            mark(Rect(0, height * 7 / 8, width, height), Color.BLUE)
            mark(Rect(0, 0, width / 8, height), Color.GREEN)
            mark(Rect(width * 7 / 8, 0, width, height), Color.YELLOW)
            return File.createTempFile("collage-edges-", ".png", directory).apply {
                outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
        } finally { image.recycle() }
    }

    private fun checkEdges(image: Bitmap, bounds: CollageRect) {
        fun pixel(x: Float, y: Float) = image.getPixel(
            ((bounds.left + x * bounds.width) * image.width).toInt().coerceIn(0, image.width - 1),
            ((bounds.top + y * bounds.height) * image.height).toInt().coerceIn(0, image.height - 1),
        )
        assertEquals(Color.RED, pixel(.5f, .05f))
        assertEquals(Color.BLUE, pixel(.5f, .95f))
        assertEquals(Color.GREEN, pixel(.05f, .5f))
        assertEquals(Color.YELLOW, pixel(.95f, .5f))
    }
}
