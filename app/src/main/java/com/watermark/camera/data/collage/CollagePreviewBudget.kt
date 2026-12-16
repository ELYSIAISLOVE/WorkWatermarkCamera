package com.watermark.camera.data.collage

import android.app.ActivityManager
import android.content.Context
import kotlin.math.min
import kotlin.math.sqrt

internal data class PreviewBudget(
    val widthPx: Int, val longEdgePx: Int, val pixels: Int, val sourceEdgePx: Int,
) {
    fun scale(width: Float, height: Float): Float = minOf(
        1f, widthPx / width, longEdgePx / height, sqrt(pixels.toFloat() / (width * height)),
    )
    companion object {
        val Legacy = PreviewBudget(691, 2400, 1_500_000, 420)
        val Recovery = PreviewBudget(520, 1500, 520_000, 360)
    }
}

internal data class PreviewResources(
    val lowRam: Boolean,
    val lowMemory: Boolean,
    val memoryClassMiB: Int,
    val heapFree: Long,
    val systemFreeAboveThreshold: Long,
)

private const val MiB = 1024L * 1024
private const val SOFT_PORTRAIT_FLOOR = 360

internal fun collagePreviewBudget(viewportWidthPx: Int, r: PreviewResources): PreviewBudget {
    val viewWidth = viewportWidthPx.coerceIn(SOFT_PORTRAIT_FLOOR, 1800)
    val tier = when {
        r.lowRam || r.lowMemory || r.heapFree < 40 * MiB ||
            r.systemFreeAboveThreshold < 72 * MiB -> PreviewBudget(730, 2000, 1_050_000, 480)
        r.memoryClassMiB < 256 || r.heapFree < 105 * MiB ||
            r.systemFreeAboveThreshold < 400 * MiB -> PreviewBudget(1080, 3400, 2_450_000, 820)
        else -> PreviewBudget(1440, 5100, 4_650_000, 1250)
    }
    // Bitmap + old preview + texture upload + decoded/rotated tile; keep a conservative margin.
    val fromHeap = (r.heapFree / 36L).coerceIn(400_000, 4_650_000).toInt()
    val fromSystem = (r.systemFreeAboveThreshold / 90L).coerceIn(400_000, 4_650_000).toInt()
    val pixels = minOf(tier.pixels, fromHeap, fromSystem)
    return tier.copy(widthPx = min(tier.widthPx, viewWidth + viewWidth / 10), pixels = pixels)
}

internal fun samplePreviewResources(context: Context): PreviewResources {
    val runtime = Runtime.getRuntime()
    val heapFree = (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())).coerceAtLeast(0)
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val info = ActivityManager.MemoryInfo()
    if (manager == null) return PreviewResources(true, true, 96, heapFree, 32 * MiB)
    manager.getMemoryInfo(info)
    return PreviewResources(manager.isLowRamDevice, info.lowMemory, manager.memoryClass,
        heapFree, (info.availMem - info.threshold).coerceAtLeast(0))
}

internal fun validCollageImageSize(width: Int, height: Int): Boolean =
    width in 1..24_576 && height in 1..24_576 && width.toLong() * height <= 240_000_000L
