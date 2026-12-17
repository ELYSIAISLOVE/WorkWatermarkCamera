package com.watermark.camera.ui.collage

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.watermark.camera.WatermarkCameraApp
import com.watermark.camera.data.collage.CollageRect
import com.watermark.camera.data.collage.SheetResult
import com.watermark.camera.data.collage.SheetSlot
import com.watermark.camera.ui.MainActivity
import com.watermark.camera.ui.design.WmTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@Config(sdk = [27], application = WatermarkCameraApp::class, qualifiers = "w360dp-h640dp-port-mdpi")
class CollageGuideDragHostTest : CollageGuideHostBase() {
    @Test fun longPressDragAndCancelThroughPointerInput() {
        val left = CollageRect(0f, 0f, .45f, 1f)
        val right = CollageRect(.55f, 0f, 1f, 1f)
        val sheet = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
        Canvas(sheet).apply {
            drawColor(0xFFF6F6F6.toInt())
            val paint = Paint()
            paint.color = 0xFF467488.toInt()
            drawRect(0f, 0f, 162f, 360f, paint)
            paint.color = 0xFF9C7651.toInt()
            drawRect(198f, 0f, 360f, 360f, paint)
        }
        val result = SheetResult(sheet, emptySet(), listOf(SheetSlot(left, left), SheetSlot(right, right)))
        val selected = mutableListOf<String>()
        val drops = mutableListOf<CollageDropFeedback>()
        Robolectric.buildActivity(MainActivity::class.java).create().use { holder ->
            val activity = holder.get()
            val config = Configuration(activity.resources.configuration).apply {
                screenWidthDp = 360
                screenHeightDp = 640
            }
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalConfiguration provides config) {
                    WmTheme {
                        CollageWorkspace(result, listOf("first", "second"), null, true,
                            onSelect = { selected.add(it) }, onMove = { drops.add(it) }, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            holder.start().resume().visible()
            val view = activity.window.decorView
            val looper = shadowOf(Looper.getMainLooper())
            fun frame(milliseconds: Long) {
                view.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, 360, 640)
                Snapshot.sendApplyNotifications()
                looper.idleFor(milliseconds, TimeUnit.MILLISECONDS)
            }
            fun touch(action: Int, start: Long, x: Float, y: Float = 320f) {
                val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                try {
                    check(view.dispatchTouchEvent(event) || action != MotionEvent.ACTION_DOWN) {
                        "Gesture never reached the Compose workspace"
                    }
                } finally { event.recycle() }
                frame(33)
            }
            fun secondFinger(start: Long) {
                val pointers = Array(2) { index ->
                    MotionEvent.PointerProperties().apply { id = index; toolType = MotionEvent.TOOL_TYPE_FINGER }
                }
                val xy = Array(2) { index ->
                    MotionEvent.PointerCoords().apply {
                        x = if (index == 0) 270f else 300f
                        y = if (index == 0) 320f else 360f
                        pressure = 1f
                        size = 1f
                    }
                }
                for (action in listOf(MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP)) {
                    val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(),
                        action or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        2, pointers, xy, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
                    try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                    frame(33)
                }
            }
            fun record(name: String) {
                val dir = System.getenv("WM_QA_SCREENSHOTS")?.let(::File) ?: return
                val frame = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
                try {
                    view.draw(Canvas(frame))
                    check(dir.mkdirs() || dir.isDirectory)
                    File(dir, "360x640-$name.png").outputStream().use {
                        check(frame.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                } finally {
                    frame.recycle()
                }
            }
            fun down(): Long = SystemClock.uptimeMillis().also {
                touch(MotionEvent.ACTION_DOWN, it, 70f)
                repeat(48) {
                    frame(32)
                    Thread.sleep(16)
                }
            }
            repeat(16) { frame(33); Thread.sleep(16) }
            var started = down()
            record("collage-hold-before-release")
            touch(MotionEvent.ACTION_UP, started, 70f)
            assertEquals(listOf("first"), selected)
            assertTrue(drops.isEmpty())

            started = down()
            record("collage-grip")
            touch(MotionEvent.ACTION_MOVE, started, 270f)
            record("collage-insertion")
            touch(MotionEvent.ACTION_UP, started, 270f)
            assertEquals(listOf("first" to "second"), drops.map { it.source to it.target })

            started = down()
            touch(MotionEvent.ACTION_MOVE, started, 185f) // the gap is not a slot
            touch(MotionEvent.ACTION_UP, started, 185f)
            started = down()
            touch(MotionEvent.ACTION_MOVE, started, 270f)
            touch(MotionEvent.ACTION_CANCEL, started, 270f)
            started = down()
            touch(MotionEvent.ACTION_MOVE, started, 270f)
            secondFinger(started)
            touch(MotionEvent.ACTION_UP, started, 270f)
            assertEquals("Gap, cancellation and multi-touch must not commit", 1, drops.size)
        }
    }
}
