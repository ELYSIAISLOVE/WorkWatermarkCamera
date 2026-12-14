package com.watermark.camera.ui.design.tokens

import androidx.compose.ui.unit.dp

/**
 * 尺寸令牌（docs/16 §3.1）。
 *
 * HIG 判据：控件默认 44×44pt、最小 28×28pt，点击区域一律 ≥48dp。
 * 这里只放"不随主题变化"的几何常量；随配置变化的量（字号缩放等）走运行时计算。
 */
object WmSpace {
    val x0_5 = 2.dp
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x8 = 32.dp
    val pageMargin = 16.dp
    val divider = 1.dp
}

object WmSize {
    /** 点击热区下限（HIG ≥48dp）。 */
    val touchTarget = 48.dp

    /** 控件默认视觉尺寸（HIG 44×44pt）。 */
    val control = 44.dp

    /** 控件最小视觉尺寸（HIG 28×28pt）。 */
    val controlMin = 28.dp

    val icon = 24.dp
    val iconSmall = 20.dp
    val iconBadge = 16.dp
    val dot = 8.dp

    val topBar = 56.dp
    val buttonHeight = 50.dp
    val rowMin = 56.dp
    val fieldMin = 48.dp

    // 相机页
    val shutterRing = 72.dp
    val shutterTouch = 88.dp
    val shutterInner = 56.dp
    val thumb = 56.dp
    val controlRow = 96.dp
    val zoomChip = 32.dp
    val zoomChipSelected = 40.dp
    val templateChip = 36.dp
    val templateStrip = 56.dp
    val focusFrame = 72.dp

    // 面板
    val sheetMaxWidth = 640.dp
    val sheetHandleWidth = 32.dp
    val sheetHandleHeight = 4.dp
    val sheetPreview = 132.dp
    val styleCardWidth = 76.dp
    val styleCardHeight = 56.dp
    val positionCell = 56.dp
    val tabHeight = 48.dp

    // 相册
    val galleryCellTarget = 110.dp
    val galleryGap = 2.dp
    val galleryIndexBadge = 24.dp
    val emptyIcon = 96.dp

    // 查看器
    val pullDismiss = 120.dp
}

object WmRadius {
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val xlarge = 20.dp
    val full = 100.dp
}

object WmAlpha {
    const val disabled = 0.38f
    const val secondary = 0.72f
    const val scrim = 0.5f
    const val pressed = 0.12f
}
