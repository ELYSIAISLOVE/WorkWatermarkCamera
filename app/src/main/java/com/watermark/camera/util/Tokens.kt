package com.watermark.camera.util

import android.content.Context
import androidx.annotation.ColorRes
import androidx.annotation.DimenRes
import androidx.annotation.IntegerRes
import androidx.core.content.ContextCompat

/**
 * 设计令牌访问（规范 §0 R-04）。
 *
 * 代码里不写 dp / sp / 色值字面量，统一从这里读取 dimens / colors。
 */
fun Context.dimenPx(@DimenRes id: Int): Int = resources.getDimensionPixelSize(id)

fun Context.dimenF(@DimenRes id: Int): Float = resources.getDimension(id)

/**
 * 百分比型整数令牌（103 → 1.03 倍）。
 *
 * 比例系数不能用 `<dimen>1.03</dimen>` 表达：无单位小数在资源表里是 float，
 * `getDimension` 会抛 NotFoundException，而 `Resources.getFloat` 需要 API 29（minSdk 24）。
 */
fun Context.percentRes(@IntegerRes id: Int): Float = resources.getInteger(id) / PERCENT_BASE

private const val PERCENT_BASE = 100f

@androidx.annotation.ColorInt
fun Context.color(@ColorRes id: Int): Int = ContextCompat.getColor(this, id)

fun Context.pxOfDp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

/** 24 小时制时间，界面与预览统一使用。 */
fun formatTimeHm(ms: Long): String =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA).format(java.util.Date(ms))

/** 水印与相册统一日期：2026年11月28日。 */
fun formatDateCn(ms: Long): String =
    java.text.SimpleDateFormat("yyyy年M月d日", java.util.Locale.CHINA).format(java.util.Date(ms))

/** 水印查看标题：2026年11月28日 周六 06:11 */
fun formatDateTimeCn(ms: Long): String =
    java.text.SimpleDateFormat("yyyy年M月d日 EEE HH:mm", java.util.Locale.CHINA)
        .format(java.util.Date(ms))
