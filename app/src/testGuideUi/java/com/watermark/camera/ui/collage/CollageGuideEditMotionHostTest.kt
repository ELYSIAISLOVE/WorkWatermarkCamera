package com.watermark.camera.ui.collage

import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.watermark.camera.WatermarkCameraApp
import com.watermark.camera.data.collage.CollageRect
import com.watermark.camera.data.collage.SheetResult
import com.watermark.camera.data.collage.SheetSlot
import com.watermark.camera.ui.MainActivity
import com.watermark.camera.ui.design.WmTheme
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(sdk = [27], application = WatermarkCameraApp::class, qualifiers = "w360dp-h640dp-port-mdpi")
class CollageGuideEditMotionHostTest : CollageGuideHostBase() {
    @Test fun onlyTheSelectedPhotoAndHeaderAnimateInTheRealWorkspace() {
        val app = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val mid = 0xFF20A673.toInt()
        val left = 0xFFCB5735.toInt()
        val right = 0xFF406BBE.toInt()
        val newInk = 0xFFBA9A44.toInt()
        val paper = 0xFFF7EEDC.toInt()
        val slots = listOf(
            SheetSlot(CollageRect(0f, .25f, .48f, .82f), CollageRect(.02f, .43f, .46f, .64f)),
            SheetSlot(CollageRect(.52f, .25f, 1f, .82f), CollageRect(.56f, .33f, .96f, .74f)),
        )
        fun sheet(header: Int) = SheetResult(
            Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888).also { bmp ->
                Canvas(bmp).apply {
                    drawColor(paper)
                    val paint = Paint().apply { color = header }
                    drawRect(0f, 0f, 360f, 90f, paint)
                    slots.forEachIndexed { i, info ->
                        val photo = info.photo
                        paint.color = if (i == 0) left else right
                        drawRect(photo.left * 360f, photo.top * 360f, photo.right * 360f, photo.bottom * 360f, paint)
                    }
                }
            }, emptySet(), slots,
        )
        val before = sheet(mid)
        val after = sheet(newInk)
        val image = mutableStateOf(before)
        val spinner = mutableStateOf<CollagePhotoTurn?>(null)
        val header = mutableStateOf<CollageHeaderTurn?>(null)
        val turn = CollagePhotoTurn("left", paper)
        val dissolve = CollageHeaderTurn(before, removingHeader = false, paperColor = paper)
        var turnFinished = 0
        var crossfadeFinished = 0
        Robolectric.buildActivity(MainActivity::class.java).create().use { controller ->
            val activity = controller.get()
            val density = Density(1f)
            val context = ContextWrapper(activity)
            val config = Configuration(activity.resources.configuration).apply {
                screenWidthDp = 360
                screenHeightDp = 640
            }
            activity.setContent {
                CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides config,
                    LocalDensity provides density) {
                    WmTheme(darkTheme = false) {
                        CollageWorkspace(image.value, listOf("left", "right"), null, false,
                            onSelect = {}, onMove = {}, modifier = Modifier.fillMaxSize(),
                            photoTurn = spinner.value,
                            onPhotoTurnFinished = { if (it === turn) turnFinished++ },
                            headerTurn = header.value,
                            onHeaderTurnFinished = { if (it === dissolve) crossfadeFinished++ })
                    }
                }
            }
            controller.start().resume().visible()
            val view = activity.window.decorView
            val looper = shadowOf(Looper.getMainLooper())
            fun frame() {
                view.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, 360, 640)
                Snapshot.sendApplyNotifications()
                looper.idleFor(18, TimeUnit.MILLISECONDS)
                Thread.sleep(10)
            }
            fun screen() = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            fun checkNeighbor(frame: Bitmap, x: Int, y: Int) = assertEquals(right, frame.getPixel(x, y))
            fun record(frame: Bitmap, name: String) {
                val dir = System.getenv("WM_QA_SCREENSHOTS")?.let(::File) ?: return
                check(dir.mkdirs() || dir.isDirectory)
                File(dir, "collage-local-$name.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            repeat(15) { frame() }
            val original = screen()
            // Use the real plotted coordinates rather than assuming the system insets.
            val photoYs = (0..639).filter { original.getPixel(85, it) == left }
            val headerYs = (0..639).filter { original.getPixel(85, it) == mid }
            val rightYs = (0..639).filter { original.getPixel(270, it) == right }
            assertTrue("Photo and header must be rendered by Compose", photoYs.size > 40 && headerYs.size > 40 && rightYs.size > 60)
            val cy = photoYs.average().toInt()
            val hy = headerYs.average().toInt()
            val ny = rightYs.average().toInt()
            val startWidth = (0..359).count { original.getPixel(it, cy) == left }
            record(original, "before")
            original.recycle()

            spinner.value = turn
            repeat(80) {
                if (turnFinished == 0) frame()
            }
            assertEquals(1, turnFinished)
            frame()
            val rotated = screen()
            checkNeighbor(rotated, 270, ny)
            assertEquals(mid, rotated.getPixel(85, hy))
            val turnedWidth = (0..359).count { rotated.getPixel(it, cy) == left }
            assertTrue("Landscape swatch rotates to a narrower portrait crop: $startWidth -> $turnedWidth",
                turnedWidth in 40 until startWidth - 20)
            record(rotated, "rotated")
            rotated.recycle()

            spinner.value = null
            image.value = after
            header.value = dissolve
            var intermediate = false
            repeat(80) {
                if (crossfadeFinished == 0) {
                    frame()
                    val current = screen()
                    val shade = current.getPixel(85, hy)
                    checkNeighbor(current, 270, ny)
                    assertEquals(left, current.getPixel(85, cy))
                    if (shade != mid && shade != newInk && !intermediate) {
                        intermediate = true
                        record(current, "header-intermediate")
                    }
                    current.recycle()
                }
            }
            assertEquals(1, crossfadeFinished)
            // Robolectric can collapse the platform-frame sequence to one draw;
            // this asserts entry/cleanup and visual isolation, not a frame rate.
            frame()
            val updated = screen()
            assertEquals(newInk, updated.getPixel(85, hy))
            checkNeighbor(updated, 270, ny)
            record(updated, "header-final")
            updated.recycle()
        }
        before.bitmap.recycle()
        after.bitmap.recycle()
    }
}
