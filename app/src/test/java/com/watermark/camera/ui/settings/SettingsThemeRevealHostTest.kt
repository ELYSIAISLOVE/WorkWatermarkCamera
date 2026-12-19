package com.watermark.camera.ui.settings

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Rect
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
    @Test fun theme_choice_persists_and_preserves_control_bounds_when_settings_reopen() {
        val labels = listOf("深色", "浅色", "跟随系统")
        for ((width, height) in listOf(320 to 640, 720 to 280)) {
            val context = org.robolectric.RuntimeEnvironment.getApplication()
            val previous = UiPrefs.themeMode(context)
            try {
                UiPrefs.setThemeMode(context, UiPrefs.THEME_LIGHT)
                val before = render(width, height, UiPrefs.THEME_LIGHT, labels, clickDark = true)
                assertEquals(UiPrefs.THEME_DARK, SettingsViewModel(context).uiState.value.themeMode)
                val after = render(width, height, UiPrefs.THEME_DARK, labels, clickDark = false)
                assertEquals("${width}x$height theme switch hit targets", before, after)
            } finally {
                UiPrefs.setThemeMode(context, previous)
            }
        }
    }

    private fun render(
        width: Int,
        height: Int,
        expectedMode: String,
        labels: List<String>,
        clickDark: Boolean,
    ): Map<String, Rect> {
        Robolectric.buildActivity(ComponentActivity::class.java).create().use { controller ->
            val activity = controller.get()
            val viewModel = SettingsViewModel(activity.applicationContext)
            val state = viewModel.uiState.value
            assertEquals(expectedMode, state.themeMode)
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1.4f)) {
                    WmTheme(darkTheme = state.themeMode == UiPrefs.THEME_DARK) {
                        SettingsContent(state, {}, viewModel::setThemeMode, {}, {}, {}, {})
                    }
                }
            }
            controller.start().resume().visible()
            val view = activity.window.decorView
            fun findButton(label: String): SemanticsNode? = nodes(view).firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } &&
                    node.config.getOrNull(SemanticsActions.OnClick) != null
            }
            var buttons = emptyMap<String, SemanticsNode?>()
            for (frame in 0 until 150) {
                view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, width, height)
                Snapshot.sendApplyNotifications()
                shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.MILLISECONDS)
                buttons = labels.associateWith(::findButton)
                if (buttons.values.all { (it?.boundsInRoot?.width ?: 0f) > 0f }) break
                Thread.sleep(8)
            }
            val expectedLabel = if (expectedMode == UiPrefs.THEME_DARK) "深色" else "浅色"
            val otherLabel = if (expectedLabel == "深色") "浅色" else "深色"
            assertEquals(true, buttons[expectedLabel]?.config?.getOrNull(SemanticsProperties.Selected))
            assertEquals(false, buttons[otherLabel]?.config?.getOrNull(SemanticsProperties.Selected))
            val bounds = buttons.mapValues { (label, node) ->
                assertNotNull("${width}x$height missing $label", node)
                node!!.boundsInRoot.also { assertTrue(it.width > 0f && it.height > 0f) }
            }
            val visibleText = nodes(view).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            assertTrue(visibleText.none { it.text in listOf("关于水印相机", "这个应用做什么", "版本", "清除相册记录") })
            if (clickDark) {
                val click = buttons["深色"]?.config?.getOrNull(SemanticsActions.OnClick)?.action
                assertTrue(click?.invoke() == true)
                assertEquals(UiPrefs.THEME_DARK, viewModel.uiState.value.themeMode)
            }
            return bounds
        }
    }

    private fun nodes(view: View): List<SemanticsNode> {
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        val current = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode?.let(::walk).orEmpty()
        return current + if (view is ViewGroup) (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
    }
}
