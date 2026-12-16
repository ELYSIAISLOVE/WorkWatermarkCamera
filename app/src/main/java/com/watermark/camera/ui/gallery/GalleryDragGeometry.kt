package com.watermark.camera.ui.gallery

/** Where the drag segment first intersects the tile; null if it misses (including grid gaps). */
internal fun galleryTileEntry(
    ax: Float, ay: Float, bx: Float, by: Float,
    left: Float, top: Float, right: Float, bottom: Float,
): Float? {
    var enter = 0f
    var leave = 1f
    fun clip(start: Float, delta: Float, low: Float, high: Float): Boolean {
        if (delta == 0f) return start >= low && start < high
        val a = (low - start) / delta
        val b = (high - start) / delta
        enter = maxOf(enter, minOf(a, b))
        leave = minOf(leave, maxOf(a, b))
        return enter <= leave
    }
    if (!clip(ax, bx - ax, left, right) || !clip(ay, by - ay, top, bottom)) return null
    return enter
}

/** A held drag covers anchor..finger and leaves pre-existing selections intact on reversal. */
internal class GalleryRange(private val original: Set<String>) {
    private var previous = IntRange.EMPTY
    private val selected = LinkedHashSet(original)
    private var snapshot: Set<String> = original

    fun move(anchor: Int, target: Int, size: Int, uriAt: (Int) -> String): Set<String> {
        if (anchor !in 0 until size || target !in 0 until size) return snapshot
        val next = minOf(anchor, target)..maxOf(anchor, target)
        if (next == previous) return snapshot
        if (!previous.isEmpty()) {
            val first = previous.first.coerceAtMost(size)
            val last = previous.last.coerceAtMost(size - 1)
            for (i in first..minOf(last, next.first - 1)) {
                val uri = uriAt(i)
                if (uri !in original) selected.remove(uri)
            }
            for (i in maxOf(first, next.last + 1)..last) {
                val uri = uriAt(i)
                if (uri !in original) selected.remove(uri)
            }
        }
        val steps = if (anchor <= target) next else next.last downTo next.first
        for (i in steps) {
            if (i !in previous) selected.add(uriAt(i))
        }
        previous = next
        return selected.toSet().also { snapshot = it }
    }
}
