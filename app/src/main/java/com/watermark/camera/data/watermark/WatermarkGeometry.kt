package com.watermark.camera.data.watermark

import com.watermark.camera.data.model.WatermarkPosition

/** Pixel-independent placement shared by camera hit testing and photo rasterization. */
internal object WatermarkGeometry {
    const val REFERENCE_SHORT = 1080f
    private const val EDGE_RATIO = 0.0333f
    private const val DEFAULT_BOTTOM_RATIO = 0.1667f

    data class Point(val x: Float, val y: Float)
    data class Bounds(val left: Float, val top: Float, val width: Float, val height: Float) {
        val centerX get() = left + width / 2f
        val centerY get() = top + height / 2f
        fun contains(x: Float, y: Float) = x in left..left + width && y in top..top + height
    }

    fun edge(width: Float, height: Float) = minOf(width, height) * EDGE_RATIO

    fun ranges(width: Float, height: Float, cardWidth: Float, cardHeight: Float): Point {
        val margin = edge(width, height)
        return Point(
            (width - cardWidth - margin * 2f).coerceAtLeast(0f),
            (height - cardHeight - margin * 2f).coerceAtLeast(0f),
        )
    }

    fun origin(
        width: Float, height: Float, cardWidth: Float, cardHeight: Float,
        position: WatermarkPosition, customX: Float?, customY: Float?,
    ): Point {
        val e = edge(width, height)
        val travel = ranges(width, height, cardWidth, cardHeight)
        if (customX != null && customY != null && customX.isFinite() && customY.isFinite()) {
            return Point(e + customX.coerceIn(0f, 1f) * travel.x, e + customY.coerceIn(0f, 1f) * travel.y)
        }
        return when (position) {
            WatermarkPosition.TOP_LEFT -> Point(e, e)
            WatermarkPosition.TOP_RIGHT -> Point(e + travel.x, e)
            WatermarkPosition.BOTTOM_RIGHT -> Point(e + travel.x, e + travel.y)
            WatermarkPosition.CENTER -> Point(e + travel.x / 2f, e + travel.y / 2f)
            // Leave room for the zoom strip at the initial/default anchor; user drags use all four corners.
            WatermarkPosition.BOTTOM_LEFT ->
                Point(e, (height - cardHeight - minOf(width, height) * DEFAULT_BOTTOM_RATIO).coerceAtLeast(e))
        }
    }

    /** Degrees map the upright authoring plane to the displayed view. */
    data class Plane(val width: Float, val height: Float, val degrees: Int) {
        val swapped = degrees == 90 || degrees == 270
        val logicalWidth = if (swapped) height else width
        val logicalHeight = if (swapped) width else height

        fun screenToLogical(x: Float, y: Float) = when (degrees) {
            90 -> Point(y, width - x)
            180 -> Point(width - x, height - y)
            270 -> Point(height - y, x)
            else -> Point(x, y)
        }

        fun logicalToScreen(x: Float, y: Float) = when (degrees) {
            90 -> Point(width - y, x)
            180 -> Point(width - x, height - y)
            270 -> Point(y, height - x)
            else -> Point(x, y)
        }

        fun screenBounds(rect: Bounds): Bounds {
            val a = logicalToScreen(rect.left, rect.top)
            val b = logicalToScreen(rect.left + rect.width, rect.top + rect.height)
            return Bounds(minOf(a.x, b.x), minOf(a.y, b.y), kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y))
        }
    }
}

internal fun fitsInline(clockWidth: Float, gap: Float, dateAndWeekdayWidth: Float, textWidth: Float): Boolean =
    clockWidth + gap + dateAndWeekdayWidth <= textWidth + .01f
