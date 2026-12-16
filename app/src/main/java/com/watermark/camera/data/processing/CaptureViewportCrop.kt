package com.watermark.camera.data.processing

import kotlin.math.abs
import kotlin.math.roundToInt

internal data class CaptureCrop(
    val left: Int, val top: Int, val right: Int, val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Map the CameraX sensor-buffer rectangle onto the sampled JPEG. Some vendors
 * supply a JPEG whose shape doesn't match proxy metadata; don't apply coordinates
 * from a mismatched space. Instead use the largest centered 4:3 rectangle, like
 * PreviewView's FILL_CENTER. This applies only to live camera captures.
 */
internal fun captureViewportCrop(
    bitmapWidth: Int,
    bitmapHeight: Int,
    proxyWidth: Int,
    proxyHeight: Int,
    proxyCrop: CaptureCrop,
): CaptureCrop {
    require(bitmapWidth > 0 && bitmapHeight > 0)
    val full = CaptureCrop(0, 0, bitmapWidth, bitmapHeight)
    if (proxyWidth > 0 && proxyHeight > 0 &&
        aspectPixelError(bitmapWidth, bitmapHeight, proxyWidth, proxyHeight) <= 2.0 &&
        proxyCrop.left >= 0 && proxyCrop.top >= 0 &&
        proxyCrop.right <= proxyWidth && proxyCrop.bottom <= proxyHeight &&
        proxyCrop.width > 0 && proxyCrop.height > 0
    ) {
        val sampleX = bitmapWidth.toDouble() / proxyWidth
        val sampleY = bitmapHeight.toDouble() / proxyHeight
        val sampled = CaptureCrop(
            (proxyCrop.left * sampleX).roundToInt(), (proxyCrop.top * sampleY).roundToInt(),
            (proxyCrop.right * sampleX).roundToInt(), (proxyCrop.bottom * sampleY).roundToInt(),
        )
        if (sampled.width > 0 && sampled.height > 0 && isNearFourThree(sampled.width, sampled.height)) {
            return sampled
        }
    }
    if (isNearFourThree(bitmapWidth, bitmapHeight)) return full
    val landscape = bitmapWidth >= bitmapHeight
    val ratio = if (landscape) 4.0 / 3.0 else 3.0 / 4.0
    val width = minOf(bitmapWidth, (bitmapHeight * ratio).roundToInt()).coerceAtLeast(1)
    val height = minOf(bitmapHeight, (bitmapWidth / ratio).roundToInt()).coerceAtLeast(1)
    val left = (bitmapWidth - width) / 2
    val top = (bitmapHeight - height) / 2
    return CaptureCrop(left, top, left + width, top + height)
}

private fun isNearFourThree(width: Int, height: Int): Boolean =
    if (width >= height) aspectPixelError(width, height, 4, 3) <= 2.0
    else aspectPixelError(width, height, 3, 4) <= 2.0

private fun aspectPixelError(width: Int, height: Int, referenceWidth: Int, referenceHeight: Int): Double =
    minOf(
        abs(width.toDouble() - height.toDouble() * referenceWidth / referenceHeight),
        abs(height.toDouble() - width.toDouble() * referenceHeight / referenceWidth),
    )
