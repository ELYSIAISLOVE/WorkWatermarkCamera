package com.watermark.camera.ui.design.motion

import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.watermark.camera.ui.design.WmTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

private class BackSettling { var job: Job? = null }

internal val LocalWmInteractiveBackCommit = staticCompositionLocalOf<() -> Unit> { {} }

internal fun supportsWmBackProgress(sdk: Int, animationMs: Int): Boolean =
    sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && animationMs > 0

internal fun signedBackProgress(progress: Float, fromRight: Boolean): Float =
    (progress.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f) * if (fromRight) -1f else 1f

/**
 * The same flow collector drives Compose and the deterministic event tests.
 * Loss of eligibility (e.g. a dialog opening) stays latched until the next gesture.
 */
internal suspend fun dispatchWmBackProgress(
    events: Flow<BackEventCompat>,
    eligible: () -> Boolean,
    onProgress: (Float) -> Unit,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
) {
    var canPreview = eligible()
    try {
        events.collect { event ->
            canPreview = canPreview && eligible()
            onProgress(if (canPreview) signedBackProgress(
                event.progress, event.swipeEdge == BackEventCompat.EDGE_RIGHT,
            ) else 0f)
        }
    } catch (_: CancellationException) {
        onCancel()
        return
    }
    onCommit()
}

/**
 * Preview the currently visible page from the system's real gesture stream. Do not compose
 * the previous route early: returning towards the camera must not start a second CameraX
 * binding. The owning screen's actual back callback still decides what commits.
 */
// AndroidX's detector only recognizes a collect() in the UI lambda. The flow is
// consumed by dispatchWmBackProgress, shared with the cancellation/commit tests.
@SuppressLint("NoCollectCallFound")
@Composable
internal fun rememberWmBackMotion(
    enabled: Boolean = true,
    preview: Boolean = true,
    onBack: () -> Unit,
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        BackHandler(enabled = enabled, onBack = onBack)
        return Modifier
    }
    val short = WmTheme.motion.short
    val imeUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val predictive = supportsWmBackProgress(Build.VERSION.SDK_INT, short)
    val allowPreview by rememberUpdatedState(enabled && preview && !imeUp)
    val checkedEnabled by rememberUpdatedState(enabled)
    val actualBack by rememberUpdatedState(onBack)
    val noteCommit by rememberUpdatedState(LocalWmInteractiveBackCommit.current)
    val scope = rememberCoroutineScope()
    var drag by remember { mutableFloatStateOf(0f) }
    val returnMotion = remember { BackSettling() }

    // Read the refreshed callback only on a committed gesture. Reading it while
    // composing would re-invalidate this scope whenever a caller recreates a lambda.
    BackHandler(enabled = enabled && !predictive, onBack = onBack)
    PredictiveBackHandler(enabled = enabled && predictive) { events ->
        returnMotion.job?.cancelAndJoin()
        drag = 0f
        dispatchWmBackProgress(
            events = events, eligible = { allowPreview }, onProgress = { drag = it },
            onCancel = {
                val position = drag
                returnMotion.job = scope.launch {
                    try {
                        Animatable(position).animateTo(0f, tween(short, easing = FastOutSlowInEasing)) {
                            drag = value
                        }
                    } finally { drag = 0f }
                }
            },
            onCommit = {
                if (checkedEnabled) {
                    if (drag != 0f && allowPreview) noteCommit()
                    actualBack()
                }
                // Concurrent focus/modal state can consume the action without leaving
                // this page; don't leave its layer permanently translated.
                returnMotion.job = scope.launch {
                    delay(270)
                    drag = 0f
                }
            },
        )
    }
    return if (predictive) Modifier.graphicsLayer {
        translationX = size.width * .16f * drag
        alpha = 1f - kotlin.math.abs(drag) * .20f
    } else Modifier
}
