package com.watermark.camera.ui.design.motion

import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.watermark.camera.WatermarkCameraApp
import com.watermark.camera.ui.design.WmTheme
import java.time.Duration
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
import org.robolectric.shadows.ShadowTrace
import org.robolectric.shadows.ShadowChoreographer

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = WatermarkCameraApp::class, qualifiers = "w360dp-h640dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PredictiveBackHostTest {
    @Test fun dispatchCancelCommitAndNonNavigatingActionThroughActivity() {
        val app = RuntimeEnvironment.getApplication()
        val loop = Looper.getMainLooper()
        Dispatchers.setMain(Handler(loop).asCoroutineDispatcher("back-qa-main"))
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ShadowTrace.setEnabled(false)
        try {
            Robolectric.buildActivity(ComponentActivity::class.java).create().use { host ->
                val act = host.get()
                var preview by mutableStateOf(true)
                var commits = 0
                var actions = 0
                var coordinates: LayoutCoordinates? = null
                act.setContent {
                    WmTheme {
                        CompositionLocalProvider(LocalWmInteractiveBackCommit provides { commits++ }) {
                            val motion = rememberWmBackMotion(preview = preview) { actions++ }
                            Box(Modifier.fillMaxSize().background(Color.White)) {
                                Box(Modifier.fillMaxSize().then(motion)
                                    .onGloballyPositioned { coordinates = it }.background(Color.Blue))
                            }
                        }
                    }
                }
                host.start().resume().visible()
                // Robolectric's Trace shadow retains every completed frame section.
                // Disable recording in this fixture without changing gesture dispatch.
                ShadowTrace.setEnabled(false)
                val view = act.window.decorView
                fun frame(count: Int = 5) = repeat(count) {
                    view.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, 360, 640)
                    Snapshot.sendApplyNotifications()
                    ShadowTrace.setEnabled(false)
                    shadowOf(loop).idleFor(20, MILLISECONDS)
                    Thread.sleep(12)
                }
                fun pageX(): Float = requireNotNull(coordinates).localToRoot(Offset.Zero).x
                fun gesture(edge: Int) {
                    val d = act.onBackPressedDispatcher
                    d.dispatchOnBackStarted(BackEventCompat(0f, 320f, 0f, edge))
                    frame()
                    d.dispatchOnBackProgressed(BackEventCompat(120f, 320f, .65f, edge))
                    frame()
                }
                frame(16)
                val home = pageX()
                gesture(BackEventCompat.EDGE_LEFT)
                assertTrue("Left-edge preview must move towards the right", pageX() - home > 10f)
                act.onBackPressedDispatcher.dispatchOnBackCancelled()
                frame(18)
                assertEquals(0, actions)
                assertEquals(0, commits)
                assertEquals(home, pageX(), 1f)
                gesture(BackEventCompat.EDGE_RIGHT)
                assertTrue("Right-edge preview must move to the left", home - pageX() > 10f)
                act.onBackPressedDispatcher.onBackPressed()
                frame()
                assertEquals(1, actions)
                assertEquals(1, commits)
                frame(18)
                preview = false
                frame()
                gesture(BackEventCompat.EDGE_LEFT)
                assertEquals("Selection and modal guards leave the page in place", home, pageX(), 1f)
                act.onBackPressedDispatcher.onBackPressed()
                frame()
                assertEquals(2, actions)
                assertEquals(1, commits)
            }
        } finally {
            Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            Dispatchers.resetMain()
        }
    }
}
