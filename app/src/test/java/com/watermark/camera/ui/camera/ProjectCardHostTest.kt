package com.watermark.camera.ui.camera

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.watermark.camera.ui.design.WmTheme
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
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
class ProjectCardHostTest {
    @Test fun projectCardLongActionOpensManagementWithoutSwitchingInTwoWindowSizes() {
        for ((w, h, dark) in listOf(Triple(320, 640, false), Triple(720, 280, true))) {
            Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
                val activity = controller.get()
                var opened = 0
                var managed = 0
                activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, 1.4f)) {
                        WmTheme(darkTheme = dark) {
                            ProjectCard(
                                "一号楼北区消防阀门复查项目",
                                "蓝边工单 · 地下一层西侧通道",
                                active = true,
                                onClick = { opened++ },
                                onManage = { managed++ },
                            )
                        }
                    }
                }
                val view = activity.window.decorView
                repeat(12) {
                    view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, w, h)
                    shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.MILLISECONDS)
                }
                val action = nodes(view).firstNotNullOfOrNull { it.config.getOrNull(SemanticsActions.OnLongClick) }
                assertEquals("管理项目", action?.label)
                assertTrue(action?.action?.invoke() == true)
                assertEquals("management at ${w}x$h", 1, managed)
                assertEquals("no switch after long action at ${w}x$h", 0, opened)
            }
        }
    }

    private fun nodes(view: View): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        val current = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode?.let(::walk).orEmpty()
        return current + if (view is ViewGroup) (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
    }
}
