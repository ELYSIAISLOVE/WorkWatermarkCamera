package com.watermark.camera.data.collage

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpiralNotebookStockTest {
    @Test
    fun theNotebookHasCloselySpacedPairsAndInsetPunchedHoles() {
        val bitmap = Bitmap.createBitmap(1440, 770, Bitmap.Config.ARGB_8888)
        try {
            drawCollageFrameThumbnail(Canvas(bitmap), 1440f, 770f, CollageFrame.SPIRAL_NOTEBOOK)
            fun darkRuns(y: Int): List<Int> {
                var wasDark = false
                return (0 until bitmap.width).mapNotNull { x ->
                    val pixel = bitmap.getPixel(x, y)
                    val dark = maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) < 120
                    val start = if (dark && !wasDark) x else null
                    wasDark = dark
                    start
                }
            }
            val wires = darkRuns(y = 58)
            assertEquals("Two descending legs per pair", 54, wires.size)
            val gaps = wires.zipWithNext { current, next -> next - current }
            assertTrue("Intra-pair separation is smaller than inter-pair spacing",
                gaps.withIndex().all { (i, gap) -> gap in if (i % 2 == 0) 12..18 else 30..38 })
            assertEquals("Separate holes receive the descending wire ends", 54, darkRuns(y = 75).size)
            assertTrue("Binding stops before the blank writing zone", darkRuns(y = 90).isEmpty())
        } finally {
            bitmap.recycle()
        }
    }
}
