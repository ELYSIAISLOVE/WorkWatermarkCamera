package com.watermark.camera.ui.camera

internal const val CAMERA_FRAME_LONG_TO_SHORT = 4f / 3f

internal data class CameraFrameBounds(val width: Float, val height: Float)

/** Fits the same 4:3 frame in both directions; controls never subtract from the frame. */
internal fun cameraFrameBounds(availableWidth: Float, availableHeight: Float, landscape: Boolean): CameraFrameBounds {
    val shortAxis = if (landscape) availableHeight else availableWidth
    val longAxis = if (landscape) availableWidth else availableHeight
    val short = minOf(shortAxis, longAxis / CAMERA_FRAME_LONG_TO_SHORT).coerceAtLeast(0f)
    val long = short * CAMERA_FRAME_LONG_TO_SHORT
    return if (landscape) CameraFrameBounds(long, short) else CameraFrameBounds(short, long)
}

internal data class CameraChromeBounds(val toolStrip: Float, val shutterStrip: Float)

internal fun cameraChromeBounds(
    availableWidth: Float, availableHeight: Float, landscape: Boolean, toolsMin: Float, shutterMin: Float,
): CameraChromeBounds {
    val longAxis = if (landscape) availableWidth else availableHeight
    val shortAxis = if (landscape) availableHeight else availableWidth
    val free = maxOf(toolsMin + shutterMin, longAxis - shortAxis * CAMERA_FRAME_LONG_TO_SHORT)
    // Target the native camera's approximately 1:2 black strips without sacrificing controls.
    val tools = (free / 3f).coerceIn(toolsMin, maxOf(toolsMin, free - shutterMin))
    return CameraChromeBounds(tools, free - tools)
}

internal data class ZoomFaceBounds(val span: Float, val depth: Float)

/** This is a single dial rotated by 90° in landscape; its span follows the frame edge. */
internal fun zoomFaceBounds(spanAvailable: Float, depthAvailable: Float): ZoomFaceBounds {
    val span = spanAvailable.coerceAtLeast(0f)
    return ZoomFaceBounds(span, minOf(span * 0.32f, depthAvailable.coerceAtLeast(0f)))
}

internal fun landscapeShutterTouch(availableHeight: Float, regularSize: Float): Float =
    captureShutterTouch(availableHeight, regularSize, 56f)

internal fun captureShutterTouch(availableSpan: Float, regularSize: Float, edgeTarget: Float): Float =
    (availableSpan - edgeTarget * 2f).coerceIn(48f, regularSize.coerceAtLeast(48f))
