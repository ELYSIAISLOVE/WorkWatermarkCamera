package com.watermark.camera.ui.collage

import com.watermark.camera.ui.MainActivity

import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.os.Handler
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.watermark.camera.WatermarkCameraApp
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.util.UiPrefs
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.After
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
@Config(sdk = [27], application = WatermarkCameraApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class CollageGuideHostBase {
    data class Screen(val w: Int, val h: Int, val density: Float, val font: Float, val dark: Boolean)
    @Before fun correctUiLooper() {
        Dispatchers.setMain(Handler(Looper.getMainLooper()).asCoroutineDispatcher("app-qa-main"))
    }
    @After fun restoreUiLooper() { Dispatchers.resetMain() }

    protected fun exercise(screen: Screen, populated: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        val prefs = UiPrefs.get(app)
        prefs.edit().remove(COLLAGE_GUIDE_SEEN).commit()
        app.getSharedPreferences("collage_draft", 0).edit().clear().commit()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        if (populated) {
            CollageHandoff.put((1..2).map { index ->
                val file = File(app.cacheDir, "guide-photo-$index.jpg")
                val photo = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
                photo.eraseColor(if (index == 1) Color.CYAN else Color.BLUE)
                file.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                photo.recycle()
                Uri.fromFile(file).toString()
            })
        }
        Robolectric.buildActivity(MainActivity::class.java).create().use { holder ->
            val activity = holder.get()
            val testContext = ContextWrapper(activity)
            val viewport = Configuration(activity.resources.configuration).apply {
                screenWidthDp = (screen.w / screen.density).toInt()
                screenHeightDp = (screen.h / screen.density).toInt()
                orientation = if (screen.w > screen.h) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                fontScale = screen.font
            }
            var saves = 0
            activity.setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(screen.density, screen.font),
                    LocalConfiguration provides viewport,
                    LocalContext provides testContext,
                ) { WmTheme(darkTheme = screen.dark) { CollageScreen(onBack = {}, onOpenResult = { saves++ }) } }
            }
            holder.start().resume().visible()
            val view = activity.window.decorView
            fun click(label: String) {
                val node = requireShown(view, screen, label, clickable = true)
                assertTrue(node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true)
            }
            CollageGuideStep.entries.forEach { step ->
                requireShown(view, screen, step.progressLabel)
                requireShown(view, screen, "指引：${step.target}", clickable = true)
                record(view, screen, "collage-guide-${step.ordinal + 1}")
                if (step == CollageGuideStep.ADD) click("指引：添加")
                else click(if (step.isLast) "完成" else "下一步")
            }
            requireShown(view, screen, "引导", clickable = true)
            assertTrue(prefs.getBoolean(COLLAGE_GUIDE_SEEN, false))
            assertNull("Guide must not start a picker", shadowOf(activity).nextStartedActivityForResult)
            assertEquals(0, saves)

            click("引导")
            requireShown(view, screen, CollageGuideStep.ADD.progressLabel)
            click("跳过")
            requireShown(view, screen, "引导", clickable = true)
            assertTrue(prefs.getBoolean(COLLAGE_GUIDE_SEEN, false))
        }
    }

    private fun requireShown(view: View, screen: Screen, label: String, clickable: Boolean = false): SemanticsNode {
        repeat(90) {
            view.measure(View.MeasureSpec.makeMeasureSpec(screen.w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screen.h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, screen.w, screen.h)
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.MILLISECONDS)
            Thread.sleep(16)
            val picked = visibleNodes(view).filter {
                it.caption().any { value -> value.contains(label) } &&
                    (!clickable || it.config.getOrNull(SemanticsActions.OnClick) != null)
            }.minWithOrNull(compareBy<SemanticsNode>({ if (label in it.caption()) 0 else 1 },
                { it.boundsInRoot.width * it.boundsInRoot.height }))
            if (picked != null) {
                val r = picked.boundsInRoot
                assertTrue("$label outside $screen: $r", r.width > 0f && r.height > 0f &&
                    r.center.x in 0f..screen.w.toFloat() && r.center.y in 0f..screen.h.toFloat())
                println("${screen.w}x${screen.h} font=${screen.font} $label bounds=$r")
                return picked
            }
        }
        error("Missing $label for $screen: " + visibleNodes(view).flatMap { it.caption() })
    }

    private fun record(view: View, screen: Screen, name: String) {
        val directory = System.getenv("WM_QA_SCREENSHOTS")?.let(::File) ?: return
        val width = if (screen.w > screen.h) 480 else 280
        val ratio = width.toFloat() / screen.w
        val bitmap = Bitmap.createBitmap(width, (screen.h * ratio).toInt(), Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.scale(ratio, ratio)
            view.draw(canvas)
            directory.mkdirs()
            File(directory, "${screen.w}x${screen.h}-$name.png").outputStream()
                .use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
        } finally { bitmap.recycle() }
    }

    private fun visibleNodes(view: View): List<SemanticsNode> {
        fun descendants(node: SemanticsNode): List<SemanticsNode> =
            listOf(node) + node.children.flatMap(::descendants)
        val nodes = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode?.let(::descendants).orEmpty()
        return nodes.filter { it.boundsInRoot.width > 1f && it.boundsInRoot.height > 1f } +
            if (view is ViewGroup) (0 until view.childCount).flatMap { visibleNodes(view.getChildAt(it)) } else emptyList()
    }
    private fun SemanticsNode.caption(): List<String> =
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
}

@Config(sdk = [27], application = WatermarkCameraApp::class, qualifiers = "w320dp-h640dp-port-mdpi")
class CollageGuideCompactHostTest : CollageGuideHostBase() {
    @Test fun emptyCompactPortraitAndLargeText() = exercise(Screen(320, 640, 1f, 1.5f, false), false)
}

@Config(sdk = [27], application = WatermarkCameraApp::class, qualifiers = "w349dp-h775dp-port-560dpi")
class CollageGuideTallHostTest : CollageGuideHostBase() {
    @Test fun populatedTallHighResolution() = exercise(Screen(1220, 2712, 3.5f, 1f, true), true)
}

@Config(sdk = [27], application = WatermarkCameraApp::class, qualifiers = "w800dp-h360dp-land-640dpi")
class CollageGuideWideHostTest : CollageGuideHostBase() {
    @Test fun populatedWideHighResolution() = exercise(Screen(3200, 1440, 4f, 1.35f, false), true)
}
