package com.watermark.camera.ui.design.tokens

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/**
 * 字体令牌（docs/16 §3.1）。
 *
 * HIG 档位：largeTitle 34 / title 28·22·20 / headline 17 / body 17 / callout 16 /
 * subhead 15 / footnote 13 / caption 12·11。
 * 项目下限：正文 ≥14sp、最小 ≥12sp；全部使用 sp，跟随系统字号（上限 200%）。
 */
private fun wmStyle(
    size: Int,
    lineHeight: Int,
    weight: FontWeight = FontWeight.Normal,
    tracking: Double = 0.0,
    family: FontFamily = FontFamily.Default,
): TextStyle = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
    ),
)

val WmTypography = Typography(
    // largeTitle 34
    displaySmall = wmStyle(34, 41, FontWeight.Bold, (-0.4)),
    // title1 28
    headlineLarge = wmStyle(28, 34, FontWeight.Bold, (-0.3)),
    // title2 22
    headlineMedium = wmStyle(22, 28, FontWeight.SemiBold, (-0.2)),
    // title3 20
    headlineSmall = wmStyle(20, 25, FontWeight.SemiBold, (-0.2)),
    // 顶栏标题
    titleLarge = wmStyle(20, 25, FontWeight.SemiBold, (-0.2)),
    // headline 17
    titleMedium = wmStyle(17, 22, FontWeight.SemiBold),
    titleSmall = wmStyle(15, 20, FontWeight.SemiBold),
    // body 17 / 15 / 13
    bodyLarge = wmStyle(17, 24),
    bodyMedium = wmStyle(15, 21),
    bodySmall = wmStyle(13, 18),
    // 按钮与标签
    labelLarge = wmStyle(16, 21, FontWeight.Medium),
    labelMedium = wmStyle(13, 17, FontWeight.Medium),
    labelSmall = wmStyle(12, 16, FontWeight.Medium),
)
