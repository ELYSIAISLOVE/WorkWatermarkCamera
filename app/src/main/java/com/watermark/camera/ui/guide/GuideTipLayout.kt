package com.watermark.camera.ui.guide

internal data class GuideArea(val left: Float, val top: Float, val right: Float, val bottom: Float)
internal enum class GuideTipSide { Above, Below, Left, Right }
internal data class GuideTipLayout(val side: GuideTipSide, val width: Float, val height: Float)

/** Inputs use dp within the same inset-safe viewport. Width and height are upper bounds. */
internal fun guideTipLayout(width: Float, height: Float, target: GuideArea?): GuideTipLayout {
    val boxWidth = width.coerceAtLeast(0f)
    val boxHeight = height.coerceAtLeast(0f)
    val maxWidth = minOf(400f, boxWidth)
    if (target == null) return GuideTipLayout(GuideTipSide.Above, maxWidth, boxHeight)
    val gap = 10f // Keeps the card clear of the highlighted outline.
    val left = (target.left - gap).coerceIn(0f, boxWidth)
    val right = (boxWidth - target.right - gap).coerceIn(0f, boxWidth)
    val above = (target.top - gap).coerceIn(0f, boxHeight)
    val below = (boxHeight - target.bottom - gap).coerceIn(0f, boxHeight)
    if (maxOf(left, right) >= 230f && (boxWidth >= boxHeight * 1.15f || maxOf(above, below) < 150f)) {
        val side = if (left >= right) GuideTipSide.Left else GuideTipSide.Right
        return GuideTipLayout(side, minOf(350f, maxOf(left, right)), boxHeight)
    }
    val side = if (above >= below) GuideTipSide.Above else GuideTipSide.Below
    // If both lanes are tiny in split screen, controls remain reachable by scrolling
    // the whole card. Keep the clear lane unless none is tall enough for one control.
    val lane = maxOf(above, below)
    return GuideTipLayout(side, maxWidth, if (lane >= 64f) lane else boxHeight)
}
