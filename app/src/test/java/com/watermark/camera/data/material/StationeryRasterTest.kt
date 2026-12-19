package com.watermark.camera.data.material

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Environment
import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.drawCollageFrameThumbnail
import com.watermark.camera.data.collage.renderCollageSheet
import com.watermark.camera.data.collage.layoutCollageHeading
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.repository.PhotoMedia
import com.watermark.camera.data.repository.StorageRepositoryImpl
import com.watermark.camera.data.watermark.WatermarkRenderer
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class StationeryRasterTest {
    @Test fun approvedStampMaterialsKeepGeometryAndPreviewExportRasterAligned() {
        val context = RuntimeEnvironment.getApplication()
        val time = 1784515380000L
        val input = listOf(WatermarkTemplate.A3_PAPER, WatermarkTemplate.A4_DOCUMENT)
        input.forEach { template ->
            for (background in listOf("wall", "dark", "workbench")) {
                for (opacity in listOf(.3f, 1f)) {
                    val preview = backdrop(background)
                    val export = backdrop(background)
                    try {
                        val config = WatermarkConfig(template = template, projectName = "配电室 P-01",
                            remark = "安全巡检 / Daily check", transparency = opacity, fontScale = 2.2f)
                        val location = "广州 · 第二作业区"
                        val first = WatermarkRenderer(context).draw(Canvas(preview), 900f, 560f, config,
                            location, timeMs = time, previewMode = true)
                        val second = WatermarkRenderer(context).draw(Canvas(export), 900f, 560f, config,
                            location, timeMs = time, previewMode = false)
                        assertTrue(first != null && first.width > 0f && first.height > 0f)
                        assertEquals(first, second)
                        assertTrue(preview.sameAs(export))
                        store(preview, "stamp-${template.name}-$background-$opacity.png")
                    } finally {
                        preview.recycle()
                        export.recycle()
                    }
                }
            }
        }
    }

    @Test fun fivePairedSceneStampsKeepExactPreviewAndExportPixels() {
        val context = RuntimeEnvironment.getApplication()
        val variants = WatermarkTemplate.menuEntries().filter { it.scenarioStock != null }
        val signatures = mutableSetOf<Int>()
        assertEquals(5, variants.size)
        for (template in variants) {
            val stock = requireNotNull(template.scenarioStock)
            val frame = CollageFrame.entries.single { it.scenarioStock == stock }
            assertEquals(stock.title, layoutCollageHeading(frame, CollageHeading(), 3, 1440f, 52f).title)
            assertEquals("替换标题", layoutCollageHeading(frame, CollageHeading(title = "替换标题"), 3, 1440f, 52f).title)
            val preview = backdrop("workbench")
            val export = backdrop("workbench")
            try {
                val settings = WatermarkConfig(template = template, transparency = 1f, fontScale = 2.2f)
                val time = 1797644520000L
                val metrics = requireNotNull(WatermarkRenderer(context).draw(Canvas(preview), 900f, 560f, settings,
                    "示例地点", timeMs = time, previewMode = true))
                val output = WatermarkRenderer(context).draw(Canvas(export), 900f, 560f, settings,
                    "示例地点", timeMs = time, previewMode = false)
                assertEquals(metrics, output)
                assertTrue(preview.sameAs(export))
                assertTrue(metrics.lines.any { it.text == stock.title })
                assertTrue(metrics.lines.any { it.text == "示例地点" })
                val pixels = IntArray(preview.width * preview.height)
                preview.getPixels(pixels, 0, preview.width, 0, 0, preview.width, preview.height)
                assertTrue(signatures.add(pixels.contentHashCode()))
                store(preview, "scene-stamp-${stock.name}.png")
            } finally {
                preview.recycle()
                export.recycle()
            }
        }
    }

    @Test fun headersHaveDistinctStableThumbnailsAndPreservePhotoPixels() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val photo = File.createTempFile("stationery-qa", ".png", context.cacheDir)
        val swatch = Bitmap.createBitmap(90, 70, Bitmap.Config.ARGB_8888)
        val photoColor = 0xFF19816D.toInt()
        swatch.eraseColor(photoColor)
        photo.outputStream().use { assertTrue(swatch.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        swatch.recycle()
        val sources = listOf(photo.path, photo.path, photo.path)
        try {
            val signatures = mutableSetOf<Int>()
            val short = CollageHeading("设备巡检", date = "2026-12-17")
            val populated = CollageHeading(
                "北区备用电源综合运行检查 A-03 UPS",
                "北楼配电室设备清点及复检 / Emergency Power A3",
                "核对剩余运行时长 / Readings observed in place",
                "2026-12-17",
            )
            CollageFrame.entries.forEach { frame ->
                val thumbnail = Bitmap.createBitmap(288, 154, Bitmap.Config.ARGB_8888)
                val repeated = Bitmap.createBitmap(288, 154, Bitmap.Config.ARGB_8888)
                try {
                    drawCollageFrameThumbnail(Canvas(thumbnail), 288f, 154f, frame)
                    drawCollageFrameThumbnail(Canvas(repeated), 288f, 154f, frame)
                    assertTrue(thumbnail.sameAs(repeated))
                    val pixels = IntArray(288 * 154)
                    thumbnail.getPixels(pixels, 0, 288, 0, 0, 288, 154)
                    assertTrue(signatures.add(pixels.contentHashCode()))
                    store(thumbnail, "thumbnail-${frame.name}.png")
                } finally {
                    thumbnail.recycle()
                    repeated.recycle()
                }
                val compact = renderCollageSheet(context, sources, CollageTemplate.Dense, frame,
                    short, emptyMap(), preview = true)
                val edit = renderCollageSheet(context, sources, CollageTemplate.Dense, frame,
                    populated, emptyMap(), preview = true)
                val export = renderCollageSheet(context, sources, CollageTemplate.Dense, frame,
                    populated, emptyMap(), preview = false)
                try {
                    assertTrue(edit.missing.isEmpty())
                    assertEquals(3, edit.slots.size)
                    if (frame == CollageFrame.PLAIN) assertEquals(compact.slots.first(), edit.slots.first())
                    else assertTrue("Optional rows reserve space only when present: $frame",
                        edit.slots.first().slot.top > compact.slots.first().slot.top)
                    edit.slots.forEach { info ->
                        for (image in listOf(edit.bitmap, export.bitmap)) {
                            val x = ((info.photo.left + info.photo.right) * image.width / 2f).toInt()
                            val y = ((info.photo.top + info.photo.bottom) * image.height / 2f).toInt()
                            assertEquals("Material on a photo: $frame", photoColor, image.getPixel(x, y))
                        }
                    }
                    assertFalse(frame != CollageFrame.PLAIN && edit.bitmap.sameAs(compact.bitmap))
                    store(compact.bitmap, "empty-fields-${frame.name}.png")
                    store(edit.bitmap, "preview-${frame.name}.png")
                    store(export.bitmap, "export-${frame.name}.png")
                } finally {
                    compact.bitmap.recycle()
                    edit.bitmap.recycle()
                    export.bitmap.recycle()
                }
            }
        } finally {
            photo.delete()
        }
    }

    @Test fun paperStampStaysInsideItsBoundsAndSurvivesRealJpegSave() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val actual = backdrop("workbench")
        val background = backdrop("workbench")
        val storage = StorageRepositoryImpl(context, PhotoMedia(context))
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED)
        try {
            for (opacity in listOf(.3f, 1f)) {
                Canvas(actual).drawBitmap(background, 0f, 0f, null)
                val metrics = requireNotNull(WatermarkRenderer(context).draw(Canvas(actual), 900f, 560f,
                    WatermarkConfig(template = WatermarkTemplate.A3_PAPER, fontScale = 2.2f,
                        projectName = "机房 A3", transparency = opacity), "北区设备间",
                    timeMs = 1784515380000L, previewMode = false))
                for (y in 0 until actual.height step 5) for (x in 0 until actual.width step 5) {
                    if (x < metrics.left - 1 || x > metrics.left + metrics.width + 1 ||
                        y < metrics.top - 1 || y > metrics.top + metrics.height + 1) {
                        assertEquals(background.getPixel(x, y), actual.getPixel(x, y))
                    }
                }
                val uri = storage.savePhoto(actual, "WM_${UUID.randomUUID()}.jpg", 82).getOrThrow()
                val file = File(requireNotNull(uri.path))
                try {
                    val decoded = requireNotNull(BitmapFactory.decodeFile(file.path))
                    try {
                        assertEquals(actual.width, decoded.width)
                        assertEquals(actual.height, decoded.height)
                        val scaled = Bitmap.createScaledBitmap(decoded, 390, 243, true)
                        try {
                            val cx = ((metrics.left + metrics.width * .82f) * 390 / actual.width).toInt()
                            val cy = ((metrics.top + metrics.height * .83f) * 243 / actual.height).toInt()
                            val pixel = scaled.getPixel(cx, cy)
                            // That part of the card is empty paper, not a dark scene pixel.
                            assertTrue("Paper visible after JPEG and downsampling", ((pixel ushr 16) and 255) > 188)
                        } finally { scaled.recycle() }
                    } finally { decoded.recycle() }
                } finally { file.delete() }
            }
        } finally {
            actual.recycle()
            background.recycle()
        }
    }

    private fun backdrop(kind: String): Bitmap {
        val bitmap = Bitmap.createBitmap(900, 560, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (kind) {
            "wall" -> canvas.drawColor(0xFFE7E5DF.toInt())
            "dark" -> canvas.drawColor(0xFF202731.toInt())
            else -> {
                val p = Paint().apply {
                    shader = LinearGradient(0f, 0f, 760f, 530f, 0xFF647986.toInt(),
                        0xFFC1A989.toInt(), Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, 900f, 560f, p)
                p.shader = null
                for (i in 0..11) {
                    p.color = if (i % 2 == 0) 0x3EF6D090 else 0x5E25323C
                    canvas.drawRect(i * 86f, 0f, i * 86f + 36f, 560f, p)
                }
                p.color = 0xCC354457.toInt()
                canvas.drawRect(190f, 142f, 740f, 236f, p)
            }
        }
        return bitmap
    }

    private fun store(bitmap: Bitmap, filename: String) {
        val directory = System.getenv("WM_MATERIAL_SCREENSHOTS")?.let(::File) ?: return
        check(directory.mkdirs() || directory.isDirectory)
        File(directory, filename).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
