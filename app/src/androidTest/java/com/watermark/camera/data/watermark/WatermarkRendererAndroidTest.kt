package com.watermark.camera.data.watermark

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.watermark.camera.data.model.TimeStyle
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.util.OrientationHelper
import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WatermarkRendererAndroidTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val time = GregorianCalendar(2026, Calendar.DECEMBER, 17, 8, 42).timeInMillis
    private val address = "北区综合运维中心地下二层冷冻水泵房东侧巡检通道"
    private val variants = WatermarkTemplate.menuEntries()

    @Test fun previewAndSavedGeometryMatchForAllTemplatesAndFourCorners() {
        val renderer = WatermarkRenderer(context)
        for (template in variants) for ((w, h) in listOf(603f to 804f, 804f to 603f)) {
            for ((x, y) in listOf(0f to 0f, 0f to 1f, 1f to 0f, 1f to 1f, .43f to .61f)) {
                val config = WatermarkConfig(
                    template = template, customX = x, customY = y,
                    useGyroscope = true, fontScale = 1.25f, remark = "检查压力表与排水阀",
                )
                val preview = requireNotNull(renderer.measure(w, h, config, address, time, "可信时间", previewMode = true))
                val saved = requireNotNull(renderer.measure(w * 4f, h * 4f, config, address, time, "可信时间"))
                assertEquals("$template", preview.left, saved.left / 4f, .02f)
                assertEquals(preview.top, saved.top / 4f, .02f)
                assertEquals(preview.width, saved.width / 4f, .02f)
                assertEquals(preview.height, saved.height / 4f, .02f)
                assertEquals(preview.lines, saved.lines)
                assertTrue(preview.left >= 0f && preview.top >= 0f)
                assertTrue(preview.left + preview.width <= w && preview.top + preview.height <= h)
            }
        }
    }

    @Test fun dateAndWeekdayStayTogetherAndAddressAndRemarkRemainLegible() {
        val renderer = WatermarkRenderer(context)
        for (t in variants) {
            val config = WatermarkConfig(template = t, fontScale = 2.2f, remark = "稳压检查")
            val stamp = requireNotNull(renderer.measure(320f, 430f, config, address, time))
            assertEquals("08:42", stamp.lines.single { it.useTimeStyle }.text)
            assertEquals("2026.12.17  周四", stamp.lines.single { it.text.contains("周四") }.text)
            assertTrue(stamp.lines.any { it.text.contains("稳压检查") })
            assertTrue(stamp.lines.any { it.text.contains("北区") })
            assertTrue(stamp.height + stamp.top <= 430f)
        }
    }

    @Test fun fontScaleAndOldSystemFontChoiceDoNotAlterWatermarkPixels() {
        val altered = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            fontScale = 1.85f
        })
        for (t in variants) {
            val config = WatermarkConfig(template = t, customTitle = "设备巡检", remark = "阀门正常")
            val a = Bitmap.createBitmap(500, 667, Bitmap.Config.ARGB_8888)
            val b = Bitmap.createBitmap(500, 667, Bitmap.Config.ARGB_8888)
            try {
                val r = WatermarkRenderer(context).draw(Canvas(a), 500f, 667f, config, address, timeMs = time, previewMode = true)
                val s = WatermarkRenderer(altered).draw(Canvas(b), 500f, 667f,
                    config.copy(fontFamily = "SERIF", timeStyle = TimeStyle.RETRO_SLASH), address, timeMs = time)
                assertEquals(r, s)
                assertTrue(t.name, a.sameAs(b))
            } finally { a.recycle(); b.recycle() }
        }
    }

    @Test fun pathologicalPastedNoteStaysInsideCanvas() {
        val renderer = WatermarkRenderer(context)
        for (t in variants) {
            val config = WatermarkConfig(template = t, fontScale = 2.2f)
            val pasted = requireNotNull(renderer.measure(
                320f, 430f, config.copy(remark = "压力表待复核 ".repeat(600)), address, time,
            ))
            assertTrue(t.name, pasted.top + pasted.height <= 430f)
            assertTrue(t.name, pasted.lines.any { it.text.endsWith("…") })
        }
    }

    @Test fun upsideDownPreviewRetainsDragAnchor() {
        val renderer = WatermarkRenderer(context)
        val config = WatermarkConfig(customX = 1f, customY = 0f, position = WatermarkPosition.TOP_RIGHT)
        val bitmap = Bitmap.createBitmap(360, 480, Bitmap.Config.ARGB_8888)
        try {
            val orient = OrientationHelper.DeviceOrientation.UPSIDE_DOWN
            val preview = requireNotNull(renderer.draw(Canvas(bitmap), 360f, 480f, config, address, orient, time))
            val upright = requireNotNull(renderer.measure(360f, 480f, config, address, time))
            assertEquals(upright.bounds, preview.bounds)
            val expected = renderer.orientationPlane(360f, 480f, config, orient).screenBounds(upright.bounds)
            assertNotEquals(upright.left, expected.left)
            assertTrue(Color.alpha(bitmap.getPixel(expected.centerX.toInt(), expected.centerY.toInt())) > 0)
        } finally { bitmap.recycle() }
    }

    @Test fun nativeRasterHasTenDistinctDesignsAndPipelineMatchesPreview() {
        val input = Bitmap.createBitmap(540, 720, Bitmap.Config.ARGB_8888)
        input.eraseColor(Color.rgb(52, 60, 66))
        val hashes = mutableSetOf<Int>()
        try {
            for (t in variants) {
                val config = WatermarkConfig(template = t, customTitle = "设备巡检", transparency = 1f)
                val preview = input.copy(Bitmap.Config.ARGB_8888, true)
                val output = WatermarkCanvas(context).drawWatermark(input, config, "东莞 · 大朗", capturedAtMs = time)
                try {
                    WatermarkRenderer(context).draw(Canvas(preview), 540f, 720f, config, "东莞 · 大朗",
                        timeMs = time, previewMode = true)
                    assertTrue(t.name, output.sameAs(preview))
                    assertFalse(t.name, input.sameAs(output))
                    val pixels = IntArray(540 * 720)
                    output.getPixels(pixels, 0, 540, 0, 0, 540, 720)
                    assertTrue(t.name, hashes.add(pixels.contentHashCode()))
                } finally { preview.recycle(); output.recycle() }
            }
        } finally { input.recycle() }
    }
}
