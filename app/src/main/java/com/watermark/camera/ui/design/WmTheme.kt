package com.watermark.camera.ui.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.a11y.WmAnnouncer
import com.watermark.camera.ui.design.a11y.rememberWmAnnouncer
import com.watermark.camera.ui.design.motion.WmMotionSpecs
import com.watermark.camera.ui.design.motion.rememberWmMotionSpecs
import com.watermark.camera.ui.design.tokens.WmColors
import com.watermark.camera.ui.design.tokens.WmPalette
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmTypography
import com.watermark.camera.ui.design.tokens.toColorScheme

private val LocalWmColors = staticCompositionLocalOf { WmPalette.Light }
private val LocalWmMotion = staticCompositionLocalOf { WmMotionSpecs(0, 0, 0, 0) }
private val LocalWmAnnouncer = staticCompositionLocalOf<WmAnnouncer> {
    error("WmAnnouncer 只能在 WmTheme 内使用")
}

private val WmShapes = Shapes(
    extraSmall = RoundedCornerShape(WmRadius.small),
    small = RoundedCornerShape(WmRadius.small),
    medium = RoundedCornerShape(WmRadius.medium),
    large = RoundedCornerShape(WmRadius.large),
    extraLarge = RoundedCornerShape(WmRadius.xlarge),
)

object WmTheme {
    val colors: WmColors
        @Composable @ReadOnlyComposable get() = LocalWmColors.current

    val motion: WmMotionSpecs
        @Composable @ReadOnlyComposable get() = LocalWmMotion.current

    val announcer: WmAnnouncer
        @Composable @ReadOnlyComposable get() = LocalWmAnnouncer.current
}

/**
 * 全局主题。
 *
 * 明暗由 UiPrefs（AppCompatDelegate）在 Activity 创建前决定，
 * 因此这里只跟随 isSystemInDarkTheme()，不再重复读偏好。
 */
@Composable
fun WmTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) WmPalette.Dark else WmPalette.Light
    val motion = rememberWmMotionSpecs()
    val announcer = rememberWmAnnouncer()

    CompositionLocalProvider(
        LocalWmColors provides colors,
        LocalWmMotion provides motion,
        LocalWmAnnouncer provides announcer,
    ) {
        MaterialTheme(
            colorScheme = colors.toColorScheme(darkTheme),
            typography = WmTypography,
            shapes = WmShapes,
            content = { CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = content) },
        )
    }
}

/** 取景器内固定使用的深色令牌（不随系统明暗变化）。 */
val WmViewfinderColors: WmColors get() = WmPalette.Dark

/** 供面板/卡片复用的标准内边距。 */
val WmScreenPadding = 16.dp
