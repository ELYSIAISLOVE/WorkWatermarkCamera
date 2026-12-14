package com.watermark.camera.ui.design.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.platform.LocalContext
import com.watermark.camera.R
import com.watermark.camera.util.Motion

/**
 * 动效令牌（docs/16 §3.5）。
 *
 * 全项目时长只有一个来源：util/Motion.kt + res/values/integers.xml。
 * 系统关闭动画时 Motion 返回 0，这里统一退化为瞬时切换，杜绝"关动画还有动画"。
 */
@Immutable
data class WmMotionSpecs(
    val instant: Int,
    val short: Int,
    val medium: Int,
    val long: Int,
) {
    /** 返回可直接给 animate*AsState 的规格；时长为 0 时用 snap。 */
    fun <T> spec(durationMs: Int): AnimationSpec<T> =
        if (durationMs <= 0) snap() else tween(durationMs)

    val press: Int get() = instant
    val enter: Int get() = medium
    val exit: Int get() = short
}

@Composable
fun rememberWmMotionSpecs(): WmMotionSpecs {
    val context = LocalContext.current
    return WmMotionSpecs(
        instant = Motion.duration(context, R.integer.motion_instant).toInt(),
        short = Motion.duration(context, R.integer.motion_short).toInt(),
        medium = Motion.duration(context, R.integer.motion_medium).toInt(),
        long = Motion.duration(context, R.integer.motion_long).toInt(),
    )
}

/**
 * 高频交互不做动画（HIG：hover/press 之类不加动效），
 * 因此按下缩放只在 instant 档内完成，且关动画时完全不动。
 */
@Composable
fun wmFloatAsState(target: Float, durationMs: Int, label: String): State<Float> =
    animateFloatAsState(
        targetValue = target,
        animationSpec = if (durationMs <= 0) snap() else tween(durationMs),
        label = label,
    )
