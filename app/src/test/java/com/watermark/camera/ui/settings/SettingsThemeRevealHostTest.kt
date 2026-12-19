package com.watermark.camera.ui.settings

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.util.UiPrefs
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], application = Application::class)
class SettingsThemeRevealHostTest {
    @Test fun settings_theme_choices_stay_in_place_when_the_palette_changes() {
        val labels = listOf("深色", "浅色", "跟随系统")
        for ((w, h) in listOf(320 to 640, 720 to 280)) {
            Robolectric.buildActivity(ComponentActivity::class.java).create().use { controller ->
                val activity = controller.get()
                var flips = 0
                activity.setContent {
                    var mode by remember { mutableStateOf(UiPrefs.THEME_LIGHT) }
                    CompositionLocalProvider(LocalDensity provides Density(1f, 1.4f)) {
                        WmTheme(darkTheme = mode == UiPrefs.THEME_DARK) {
                            SettingsContent(SettingsUiState(themeMode = mode), {}, {
                                mode = it
                                flips++
                            }, {}, {}, {}, {})
                        }
                    }
                }
                controller.start().resume().visible()
                val view = activity.window.decorView
                fun layout() {
                    view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, w, h)
                    Snapshot.sendApplyNotifications()
                    shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.MILLISECONDS)
                }
                fun button(label: String): SemanticsNode? = nodes(view).firstOrNull { n ->
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true &&
                        n.config.getOrNull(SemanticsActions.OnClick) != null
                }
                fun awaitFrame(description: String, predicate: () -> Boolean) {
                    repeat(150) {
                        layout()
                        if (predicate()) return
                        // The host Compose frame executor also needs a real scheduling turn.
                        // Advancing only Robolectric's virtual clock can starve it on CI.
                        Thread.sleep(8)
                    }
                    throw AssertionError("${w}x$h did not render $description")
                }
                fun selected(label: String) = button(label)?.config?.getOrNull(SemanticsProperties.Selected)
                awaitFrame("settings before the theme change") {
                    selected("浅色") == true && labels.all { (button(it)?.boundsInRoot?.width ?: 0f) > 0f }
                }
                val before = labels.associateWith { button(it)?.boundsInRoot }
                before.values.forEach { assertNotNull(it) }
                fun assertHitBounds() {
                    for ((label, bounds) in before) assertEquals("${w}x$h $label", bounds, button(label)?.boundsInRoot)
                }
                val click = button(labels.first())?.config?.getOrNull(SemanticsActions.OnClick)?.action
                assertTrue(click?.invoke() == true)
                awaitFrame("the dark selection") {
                    assertHitBounds()
                    selected("深色") == true && selected("浅色") == false
                }
                repeat(12) {
                    layout()
                    assertHitBounds()
                }
                assertEquals(1, flips)
                assertEquals("${w}x$h dark selection", true, button("深色")?.config?.getOrNull(SemanticsProperties.Selected))
                assertEquals(false, button("浅色")?.config?.getOrNull(SemanticsProperties.Selected))
                val visibleLabels = nodes(view).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                assertTrue(visibleLabels.none { it.text in listOf("关于水印相机", "这个应用做什么", "版本", "清除相册记录") })
            }
        }
    }

    private fun nodes(view: View): List<SemanticsNode> {
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        val current = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode?.let(::walk).orEmpty()
        return current + if (view is ViewGroup) (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
    }
}
