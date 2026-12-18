package com.watermark.camera.ui.design.motion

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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

private class BackSettling { var job: Job? = null }

internal val LocalWmInteractiveBackCommit = staticCompositionLocalOf<() -> Unit> { {} }

internal fun signedBackProgress(progress: Float, fromRight: Boolean): Float =
    (progress.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f) * if (fromRight) -1f else 1f

/**
 * Preview the currently visible page from the system's real gesture stream. Do not compose
 * the previous route early: returning towards the camera must not start a second CameraX
 * binding. The owning screen's actual back callback still decides what commits.
 */
@Composable
internal fun rememberWmBackMotion(
    enabled: Boolean = true,
    preview: Boolean = true,
    onBack: () -> Unit,
): Modifier {
    val short = WmTheme.motion.short
    val imeUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val predictive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && short > 0
    val allowPreview by rememberUpdatedState(enabled && preview && !imeUp)
    val checkedEnabled by rememberUpdatedState(enabled)
    val actualBack by rememberUpdatedState(onBack)
    val noteCommit by rememberUpdatedState(LocalWmInteractiveBackCommit.current)
    val scope = rememberCoroutineScope()
    var drag by remember { mutableFloatStateOf(0f) }
    val returnMotion = remember { BackSettling() }

    BackHandler(enabled = enabled && !predictive, onBack = actualBack)
    PredictiveBackHandler(enabled = enabled && predictive) { events ->
        returnMotion.job?.cancelAndJoin()
        drag = 0f
        // Capture eligibility at the start too: closing a dialog or keyboard mid-gesture
        // must not suddenly turn the ongoing action into a page exit preview.
        val beganEligible = allowPreview
        try {
            events.collect { event ->
                drag = if (beganEligible && allowPreview) signedBackProgress(
                    event.progress, event.swipeEdge == BackEventCompat.EDGE_RIGHT,
                ) else 0f
            }
        } catch (_: CancellationException) {
            val position = drag
            returnMotion.job = scope.launch {
                try {
                    Animatable(position).animateTo(0f, tween(short, easing = FastOutSlowInEasing)) {
                        drag = value
                    }
                } finally { drag = 0f }
            }
            return@PredictiveBackHandler
        }
        if (checkedEnabled) {
            if (drag != 0f && allowPreview) noteCommit()
            actualBack()
        }
        // When a concurrent modal/state change consumes a back instead of navigating,
        // settle the still-mounted page rather than leaving it translated indefinitely.
        returnMotion.job = scope.launch {
            delay(270)
            drag = 0f
        }
    }
    return if (predictive) Modifier.graphicsLayer {
        translationX = size.width * .16f * drag
        alpha = 1f - kotlin.math.abs(drag) * .20f
    } else Modifier
}
