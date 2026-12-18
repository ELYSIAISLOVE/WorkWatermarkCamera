package com.watermark.camera.data.collage

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Environment
import com.watermark.camera.data.repository.PhotoMedia
import com.watermark.camera.data.repository.StorageRepositoryImpl
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CollageStockExportTest {
    @Test fun everyStockProducesAReadableJpegAndPreservesMixedAspectPhotoCorners() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED)
        val storage = StorageRepositoryImpl(context, PhotoMedia(context))
        val demos = System.getenv("WM_STOCK_PHOTOS")?.let { File(it).listFiles()?.sorted() }.orEmpty()
        val out = System.getenv("WM_STOCK_OUTPUT")?.let { File(it).apply { mkdirs() } }
        val photos = mutableListOf<File>()
        val palette = listOf(0xFF3E685E.toInt(), 0xFF4A5B6E.toInt(), 0xFF73553D.toInt(), 0xFF6B4D57.toInt())
        try {
            for (i in 0..2) {
                val bmp = Bitmap.createBitmap(listOf(480, 330, 520)[i], listOf(320, 460, 520)[i], Bitmap.Config.ARGB_8888)
                try {
                    val sample = demos.getOrNull(i)?.let { BitmapFactory.decodeFile(it.path) }
                    val c = Canvas(bmp)
                    if (sample != null) {
                        c.drawBitmap(sample, null, RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                        sample.recycle()
                    } else {
                        val p = Paint()
                        palette.forEachIndexed { quadrant, color ->
                            p.color = color
                            val x = (quadrant % 2) * bmp.width / 2f
                            val y = (quadrant / 2) * bmp.height / 2f
                            c.drawRect(x, y, x + bmp.width / 2f, y + bmp.height / 2f, p)
                        }
                    }
                    photos += File.createTempFile("stock-photo-", ".png", context.cacheDir).apply {
                        outputStream().use { assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    }
                } finally { bmp.recycle() }
            }
            val inputs = photos.map { it.path }
            val heading = CollageHeading("设备巡检记录", "北区机房 · A-03", "检修完成，运行正常", "2026-12-18")
            CollageFrame.entries.forEach { frame ->
                val preview = renderCollageSheet(context, inputs, CollageTemplate.Dense, frame, heading,
                    emptyMap(), preview = true, spacing = 8f, corner = 8f)
                val export = renderCollageSheet(context, inputs, CollageTemplate.Dense, frame, heading,
                    emptyMap(), preview = false, spacing = 8f, corner = 8f)
                try {
                    assertTrue(preview.missing.isEmpty() && export.missing.isEmpty())
                    assertEquals(3, preview.slots.size)
                    val uri = storage.saveCollage(export.bitmap, "COLLAGE_${UUID.randomUUID()}.jpg", 90).getOrThrow()
                    val file = File(requireNotNull(uri.path))
                    try {
                        val read = requireNotNull(BitmapFactory.decodeFile(file.path))
                        try {
                            assertEquals(export.bitmap.width, read.width)
                            assertEquals(export.bitmap.height, read.height)
                            for ((index, slot) in preview.slots.withIndex()) {
                                val b = slot.photo
                                for ((q, xy) in listOf(.12f to .12f, .88f to .12f, .12f to .88f, .88f to .88f).withIndex()) {
                                    fun sample(image: Bitmap): Int = image.getPixel(
                                        ((b.left + b.width * xy.first) * image.width).toInt(),
                                        ((b.top + b.height * xy.second) * image.height).toInt(),
                                    )
                                    if (demos.isEmpty()) assertEquals("$frame photo $index quadrant $q", palette[q], sample(export.bitmap))
                                    val original = sample(export.bitmap)
                                    for (shift in listOf(0, 8, 16)) {
                                        val delta = kotlin.math.abs((original shr shift and 255) - (sample(read) shr shift and 255))
                                        assertTrue("$frame JPEG sample delta $delta", delta <= if (demos.isEmpty()) 12 else 38)
                                    }
                                }
                            }
                            if (out != null) {
                                file.copyTo(File(out, "${frame.name}.jpg"), overwrite = true)
                                File(out, "${frame.name}.slots").writeText(preview.slots.joinToString("\n") {
                                    listOf(it.photo.left, it.photo.top, it.photo.right, it.photo.bottom).joinToString(",")
                                })
                                File(out, "${frame.name}.png").outputStream().use { export.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                            }
                        } finally { read.recycle() }
                    } finally { file.delete() }
                } finally { preview.bitmap.recycle(); export.bitmap.recycle() }
            }
        } finally { photos.forEach(File::delete) }
    }
}
