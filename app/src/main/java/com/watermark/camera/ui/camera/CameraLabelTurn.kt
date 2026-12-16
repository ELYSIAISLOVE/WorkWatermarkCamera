package com.watermark.camera.ui.camera

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.watermark.camera.ui.design.WmTheme

internal val LocalCameraLabelAngle = staticCompositionLocalOf<() -> Float> { { 0f } }

/**
 * The window and hit areas jump to their new positions. Only text is drawn briefly
 * in the old orientation and eases to upright. Remember the old display rotation
 * across an Activity recreation, as portrait ⇄ landscape can recreate the host.
 */
@Composable
internal fun CameraLabelTurn(rotation: Int, content: @Composable () -> Unit) {
    val previousRotation = rememberSaveable { mutableIntStateOf(rotation) }
    val labelAngle = remember { Animatable(0f) }
    val duration = WmTheme.motion.medium
    LaunchedEffect(rotation, duration) {
        val delta = cameraLabelStartAngle(previousRotation.intValue, rotation)
        if (delta != 0f) {
            previousRotation.intValue = rotation
            if (duration > 0) {
                val shortest = (labelAngle.value + delta + 540f) % 360f - 180f
                labelAngle.snapTo(shortest)
                labelAngle.animateTo(0f, tween(duration))
            } else {
                labelAngle.snapTo(0f)
            }
        } else if (labelAngle.value != 0f) {
            labelAngle.snapTo(0f)
        }
    }
    val angle: () -> Float = remember(labelAngle) { { labelAngle.value } }
    CompositionLocalProvider(LocalCameraLabelAngle provides angle, content = content)
}

@Composable
internal fun Modifier.cameraLabelTurn(): Modifier {
    val angle = LocalCameraLabelAngle.current
    return graphicsLayer { rotationZ = angle() }
}
