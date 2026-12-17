package com.watermark.camera.ui.markup

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkupRasterTest {
    @Test fun uprightExportKeepsCornersAndMarksOnlyTheCopy() {
        val original = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888)
        val copy = Bitmap.createBitmap(120, 200, Bitmap.Config.ARGB_8888)
        try {
            original.eraseColor(Color.BLUE)
            // Source is oriented 90° clockwise. Four swatches make lost/flipped pixels obvious.
            for (y in 0 until 12) for (x in 0 until 12) {
                original.setPixel(x, y, Color.RED)
                original.setPixel(199 - x, y, Color.GREEN)
                original.setPixel(x, 119 - y, Color.YELLOW)
                original.setPixel(199 - x, 119 - y, Color.WHITE)
            }
            val render = MarkupRenderer()
            val rect = MarkRect(0f, 0f, 120f, 200f)
            val photo = MarkPhoto(original, 6, false)
            assertEquals(120, photo.width)
            assertEquals(200, photo.height)
            val canvas = Canvas(copy)
            render.drawPhoto(canvas, photo, rect)
            render.drawStrokes(canvas, listOf(
                MarkStroke(MarkTool.RECTANGLE, MarkPoint(.25f, .25f), MarkPoint(.75f, .75f), Color.GREEN),
                MarkStroke(MarkTool.ARROW, MarkPoint(.25f, .5f), MarkPoint(.75f, .5f), Color.RED),
            ), null, rect)
            assertEquals(Color.YELLOW, copy.getPixel(4, 4))
            assertEquals(Color.RED, copy.getPixel(115, 4))
            assertEquals(Color.WHITE, copy.getPixel(4, 195))
            assertEquals(Color.GREEN, copy.getPixel(115, 195))
            // Center of the arrow has a colored antialiased stroke, but original remains blue.
            val marked = copy.getPixel(60, 99)
            org.junit.Assert.assertTrue(Color.red(marked) > Color.blue(marked))
            assertEquals(Color.BLUE, original.getPixel(100, 60))
        } finally {
            original.recycle(); copy.recycle()
        }
    }
}
