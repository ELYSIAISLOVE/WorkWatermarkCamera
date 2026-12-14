package com.watermark.camera.ui.design.tokens

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 语义色板（docs/16 §3.1 第一层）。
 *
 * 取值直接对齐 res/values/colors.xml 与 res/values-night/colors.xml，
 * 这样遗留 View（WatermarkOverlayView）与 Compose 界面永远同色。
 * 取景器相关颜色恒为深色，属 docs/16 §8.1 记录的有意偏离。
 */
@Immutable
data class WmColors(
    val bg: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceVariant: Color,
    val outline: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceDisabled: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryText: Color,
    val primaryContainer: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val scrim: Color,
    // —— 取景器与覆盖层（不随明暗切换） ——
    val viewfinderBg: Color,
    val overlayOn: Color,
    val overlayOnSecondary: Color,
    val overlayOutline: Color,
    val focusAccent: Color,
    val watermarkPreviewStart: Color,
    val watermarkPreviewEnd: Color,
)

object WmPalette {

    val Light = WmColors(
        bg = Color(0xFFF6F7F9),
        surface = Color(0xFFFFFFFF),
        surfaceRaised = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFEEF0F4),
        outline = Color(0xFFD8DCE3),
        onSurface = Color(0xFF14171C),
        onSurfaceVariant = Color(0xFF5B6472),
        onSurfaceDisabled = Color(0x6114171C),
        primary = Color(0xFF2B6AFF),
        onPrimary = Color(0xFFFFFFFF),
        primaryText = Color(0xFF1F57E0),
        primaryContainer = Color(0xFFE6EEFF),
        success = Color(0xFF17803A),
        warning = Color(0xFF9A5B00),
        error = Color(0xFFD1313A),
        scrim = Color(0x66000000),
        viewfinderBg = Color(0xFF000000),
        overlayOn = Color(0xFFFFFFFF),
        overlayOnSecondary = Color(0x80FFFFFF),
        overlayOutline = Color(0x33FFFFFF),
        focusAccent = Color(0xFFFFD700),
        watermarkPreviewStart = Color(0xFF9EABB8),
        watermarkPreviewEnd = Color(0xFF5B6570),
    )

    val Dark = WmColors(
        bg = Color(0xFF0E1013),
        surface = Color(0xFF171A1F),
        surfaceRaised = Color(0xFF20242B),
        surfaceVariant = Color(0xFF262B33),
        outline = Color(0xFF333944),
        onSurface = Color(0xFFF2F4F7),
        onSurfaceVariant = Color(0xFFA3ABB8),
        onSurfaceDisabled = Color(0x61F2F4F7),
        primary = Color(0xFF3D7BFF),
        onPrimary = Color(0xFFFFFFFF),
        primaryText = Color(0xFF7FA8FF),
        primaryContainer = Color(0xFF1B2B52),
        success = Color(0xFF5AD37A),
        warning = Color(0xFFFFC24D),
        error = Color(0xFFFF6B72),
        scrim = Color(0x99000000),
        viewfinderBg = Color(0xFF000000),
        overlayOn = Color(0xFFFFFFFF),
        overlayOnSecondary = Color(0x80FFFFFF),
        overlayOutline = Color(0x33FFFFFF),
        focusAccent = Color(0xFFFFD700),
        watermarkPreviewStart = Color(0xFF3A4149),
        watermarkPreviewEnd = Color(0xFF20242B),
    )
}

internal fun WmColors.toColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = primaryText,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = primaryText,
        tertiary = primary,
        onTertiary = onPrimary,
        background = bg,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline,
        outlineVariant = outline,
        error = error,
        onError = onPrimary,
        errorContainer = error.copy(alpha = 0.12f),
        onErrorContainer = error,
        scrim = scrim,
        inverseSurface = onSurface,
        inverseOnSurface = surface,
        inversePrimary = primaryText,
    )
}
