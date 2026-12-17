package com.watermark.camera.ui.markup

import kotlin.math.abs
import kotlin.math.hypot

internal enum class MarkTool(val label: String) { ARROW("箭头"), RECTANGLE("矩形") }
internal data class MarkPoint(val x: Float, val y: Float)
internal data class MarkStroke(val tool: MarkTool, val start: MarkPoint, val end: MarkPoint, val color: Int)

internal data class MarkRect(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun normalized(x: Float, y: Float, clamp: Boolean): MarkPoint? {
        if (width <= 0f || height <= 0f || !x.isFinite() || !y.isFinite()) return null
        val nx = (x - left) / width
        val ny = (y - top) / height
        if (!clamp && (nx !in 0f..1f || ny !in 0f..1f)) return null
        return MarkPoint(nx.coerceIn(0f, 1f), ny.coerceIn(0f, 1f))
    }

    fun meaningful(stroke: MarkStroke, minimum: Float): Boolean {
        val dx = abs(stroke.start.x - stroke.end.x) * width
        val dy = abs(stroke.start.y - stroke.end.y) * height
        return when (stroke.tool) {
            MarkTool.ARROW -> hypot(dx, dy) >= minimum
            MarkTool.RECTANGLE -> dx >= minimum && dy >= minimum
        }
    }
}

internal fun fitMarkRect(containerWidth: Float, containerHeight: Float, imageWidth: Int, imageHeight: Int): MarkRect {
    if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) return MarkRect(0f, 0f, 0f, 0f)
    val scale = minOf(containerWidth / imageWidth, containerHeight / imageHeight)
    val width = imageWidth * scale
    val height = imageHeight * scale
    return MarkRect((containerWidth - width) / 2f, (containerHeight - height) / 2f, width, height)
}

internal fun markupSampleSize(width: Int, height: Int, maxPixels: Long, maxSide: Int): Int {
    require(width > 0 && height > 0 && maxPixels > 0 && maxSide > 0)
    var sample = 1
    fun sampled(side: Int) = (side.toLong() + sample - 1L) / sample
    while (sampled(width) * sampled(height) > maxPixels || maxOf(sampled(width), sampled(height)) > maxSide) {
        sample *= 2
    }
    return sample
}
