package com.watermark.camera.ui.camera

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.watermark.camera.WatermarkCameraApp
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.ui.MainActivity
import com.watermark.camera.ui.design.WmTheme
import java.io.File
import java.util.concurrent.TimeUnit.MILLISECONDS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class CameraMotionPickerHostBase {
    protected fun exercise(scale: Float, width: Int, height: Int, font: Float, dark: Boolean) {
        val looper = Looper.getMainLooper()
        Dispatchers.setMain(Handler(looper).asCoroutineDispatcher("camera-motion-host"))
        val app = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        val first = WatermarkTemplate.menuEntries().first()
        val second = WatermarkTemplate.menuEntries()[1]
        var shutterClicks = 0
        val selected = mutableListOf<WatermarkTemplate>()
        try {
            Robolectric.buildActivity(MainActivity::class.java).create().use { holder ->
                val activity = holder.get()
                val testContext = ContextWrapper(activity)
                activity.setContent {
                    var style by remember { mutableStateOf(first) }
                    CompositionLocalProvider(
                        LocalContext provides testContext,
                        LocalDensity provides Density(1f, font),
                    ) {
                        WmTheme(darkTheme = dark) {
                            Column(Modifier.fillMaxWidth()) {
                                WatermarkTemplatePicker(style) { style = it; selected.add(it) }
                                ShutterButton(true, { shutterClicks++ })
                            }
                        }
                    }
                }
                holder.start().resume().visible()
                val view = activity.window.decorView
                fun tick(ms: Long = 20) {
                    view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, width, height)
                    Snapshot.sendApplyNotifications()
                    shadowOf(looper).idleFor(ms, MILLISECONDS)
                }
                fun clickable(label: String, selected: Boolean? = null): SemanticsNode {
                    repeat(60) {
                        tick()
                        allNodes(view).firstOrNull { node ->
                            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                                node.boundsInRoot.width > 0 &&
                                (selected == null || node.config.getOrNull(SemanticsProperties.Selected) == selected) &&
                                (node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                                    label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty())
                        }?.let { return it }
                        Thread.sleep(8)
                    }
                    error("Missing action: $label (selected=$selected)")
                }
                fun click(label: String) {
                    assertTrue(clickable(label).config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
                }

                clickable(first.displayName, selected = true)
                record(view, width, height, "picker-start")
                click(second.displayName)
                // Reverse immediately without waiting for the first border transition to end.
                click(first.displayName)
                click(second.displayName)
                assertEquals(listOf(second, first, second), selected)
                clickable(second.displayName, selected = true)
                clickable(first.displayName, selected = false)
                click("拍摄")
                assertEquals(1, shutterClicks)
                repeat(15) { tick() }
                record(view, width, height, "picker-end")
            }
        } finally {
            Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            Dispatchers.resetMain()
        }
    }

    private fun allNodes(view: View): List<SemanticsNode> {
        fun descendants(node: SemanticsNode): List<SemanticsNode> =
            listOf(node) + node.children.flatMap(::descendants)
        val own = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode?.let(::descendants).orEmpty()
        return own + if (view is ViewGroup) (0 until view.childCount).flatMap { allNodes(view.getChildAt(it)) } else emptyList()
    }

    private fun record(view: View, w: Int, h: Int, name: String) {
        val dir = System.getenv("WM_MOTION_QA")?.let(::File) ?: return
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bitmap))
            dir.mkdirs()
            File(dir, "${w}x${h}-$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally { bitmap.recycle() }
    }
}

@Config(sdk = [27], application = WatermarkCameraApp::class, qualifiers = "w360dp-h640dp-port-mdpi")
class CameraMotionPickerHostTest : CameraMotionPickerHostBase() {
    @Test fun rapidSelectionAndImmediateCaptureWithStandardMotion() = exercise(1f, 360, 640, 1f, false)
}

@Config(sdk = [27], application = WatermarkCameraApp::class, qualifiers = "w320dp-h580dp-port-mdpi")
class CameraMotionCompactHostTest : CameraMotionPickerHostBase() {
    @Test fun largeTextCompactPickerWithSystemMotionOff() = exercise(0f, 320, 580, 1.5f, true)
}
