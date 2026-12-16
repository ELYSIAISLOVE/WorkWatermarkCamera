package com.watermark.camera.data.collage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CollageResilienceAndroidTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun interruptedMissingAndMislabeledKeepTheirSlotsAndCanRecover() = runBlocking {
        val dir = File(context.cacheDir, "collage-resilience-${System.nanoTime()}").apply { check(mkdir()) }
        try {
            val good = File(dir, "相册 O'Neil 🧰.jpg").apply { writeBytes(jpeg(96,128)) }
            val empty = File(dir, "interrupted.jpg").apply { createNewFile() }
            val missing = File(dir, "moved.jpg")
            val text = File(dir, "note.png").apply { writeText("not a photo") }
            val originalFiles = dir.list().orEmpty().toSet()
            val head = CollageHeading("A/../B（巡检）🧰\n<标签>&", "设备／現場".repeat(300), "#1 & 区域 A", "2026-12-17")
            val paths = listOf(Uri.fromFile(good).toString(), empty.path, missing.path, text.path)
            suspend fun assemble(preview: Boolean) = renderCollageSheet(context, paths, CollageTemplate.Grid4,
                CollageFrame.PAPER_CHECKLIST, head, emptyMap(), preview, Float.NaN, Float.POSITIVE_INFINITY, PreviewBudget.Recovery)
            val preview = assemble(true)
            try {
                assertEquals(setOf(1,2,3), preview.missing)
                assertEquals(4, preview.slots.size)
                assertTrue(preview.slots.zipWithNext().all { (a,b) -> a.slot.top <= b.slot.top })
            } finally { preview.bitmap.recycle() }
            val failure = runCatching { assemble(false) }.exceptionOrNull()
            assertTrue(failure?.message.orEmpty().contains("第 2 张"))
            assertEquals(originalFiles, dir.list().orEmpty().toSet())
            val bytes = good.readBytes()
            listOf(empty,missing,text).forEach { it.writeBytes(bytes) }
            val recovered = assemble(false)
            try { assertTrue(recovered.missing.isEmpty()); assertTrue(recovered.bitmap.width > 0) }
            finally { recovered.bitmap.recycle() }
        } finally { dir.deleteRecursively() }
    }

    @Test fun honorExifAndManualRotationWithoutChangingOriginal() = runBlocking {
        val photo = File.createTempFile("collage-exif-", ".jpg", context.cacheDir)
        try {
            photo.writeBytes(jpeg(96,144))
            ExifInterface(photo).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val initial = photo.readBytes()
            for ((turn, ratio) in listOf(0 to 1.5f, 1 to (2f/3f), -1 to (2f/3f))) {
                val preview = renderCollageSheet(context,listOf(photo.path),CollageTemplate.Dense,CollageFrame.PLAIN,
                    CollageHeading(),mapOf(photo.path to turn),true)
                try {
                    val rect = preview.slots.single().photo
                    val actual = (rect.width * preview.bitmap.width) / (rect.height * preview.bitmap.height)
                    assertEquals(ratio, actual, .02f)
                } finally { preview.bitmap.recycle() }
            }
            assertArrayEquals(initial,photo.readBytes())
        } finally { photo.delete() }
    }

    @Test fun ordinaryAnimationDecodesAsFirstFrame() {
        val photo = File.createTempFile("collage-animation-", ".gif", context.cacheDir)
        try {
            photo.writeBytes(Base64.decode("R0lGODlhCAAIAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAACAAIAAAIDwABCBxIsKDBgwgTKkwYEAAh+QQBCgABACwAAAAACAAIAIEAAP8AAAAAAAAAAAAIDwABCBxIsKDBgwgTKkwYEAA7", Base64.DEFAULT))
            val first = loadCollagePhoto(context, photo.path, 0, 128)
            try { assertEquals(8,first.width); assertEquals(8,first.height); assertEquals(Color.RED,first.getPixel(4,4)) }
            finally { first.recycle() }
        } finally { photo.delete() }
    }

    private fun jpeg(w: Int, h: Int): ByteArray {
        val bmp = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        try {
            bmp.eraseColor(Color.DKGRAY)
            return java.io.ByteArrayOutputStream().use { check(bmp.compress(Bitmap.CompressFormat.JPEG,82,it)); it.toByteArray() }
        } finally { bmp.recycle() }
    }
}
