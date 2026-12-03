package com.watermark.camera.util

import android.content.Context
import android.provider.Settings
import androidx.annotation.IntegerRes

/**
 * 动效令牌（规范 §12）。
 *
 * 所有动画时长一律从这里读取，代码里不出现毫秒字面量。
 * 系统「移除动画」（动画时长缩放 = 0）时 [enabled] 为 false，
 * 各页面据此跳过位移、缩放、飞行与转场，只保留瞬时状态变化。
 */
object Motion {

    fun enabled(context: Context): Boolean = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) > 0f
    }.getOrDefault(true)

    /** 读取 integers 里的时长（毫秒）。 */
    fun length(context: Context, @IntegerRes id: Int): Long =
        context.resources.getInteger(id).toLong()

    fun instant(context: Context): Long = length(context, com.watermark.camera.R.integer.motion_instant)

    fun short(context: Context): Long = length(context, com.watermark.camera.R.integer.motion_short)

    fun medium(context: Context): Long = length(context, com.watermark.camera.R.integer.motion_medium)

    fun long(context: Context): Long = length(context, com.watermark.camera.R.integer.motion_long)

    /**
     * 动效开关：关闭动画时返回 0，调用方直接 setDuration(0) 或跳过动画。
     */
    fun duration(context: Context, @IntegerRes id: Int): Long =
        if (enabled(context)) length(context, id) else 0L
}