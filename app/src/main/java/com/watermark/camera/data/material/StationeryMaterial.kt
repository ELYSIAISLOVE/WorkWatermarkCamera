package com.watermark.camera.data.material

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader

/** Canonical stationery colors and fixed, bounded texture; no user data or image decoding. */
internal object StationeryMaterial {
    val blueInk = 0xFF234F88.toInt()
    val coolPaper = 0xFFF4F7FC.toInt()
    private const val TILE = 192

    // A full tile is about 144 KiB; all renderers share these immutable pixels, not mutable shaders.
    private val stampTile by lazy { fibreBitmap(0xFFF2E9D8.toInt(), strength = 5) }
    private val reportTile by lazy { fibreBitmap(0xFFFBF4E6.toInt(), strength = 4) }

    private fun fibreBitmap(base: Int, strength: Int): Bitmap {
        fun hash(x: Int, y: Int): Int {
            var h = (x and 0xffff) * 374_761_393 + (y and 0xffff) * 668_265_263
            h = (h xor (h ushr 13)) * 1_274_126_177
            return (h xor (h ushr 16)) and 255
        }
        val tones = IntArray(TILE * TILE) { i -> hash(i % TILE, i / TILE) / 85 - 1 }
        for (y in 0 until TILE) for (x in 0 until TILE) {
            val h = hash(x + 17, y + 79)
            if (h >= 4) continue
            val length = 2 + (hash(x + 37, y + 3) % 10)
            val shade = if (h == 0) strength / 2 else -strength
            for (step in 0 until length) {
                val xx = (x + step) % TILE
                val yy = (y + step / 5) % TILE
                val edge = if (step == 0 || step == length - 1) 2 else 1
                val i = yy * TILE + xx
                tones[i] = (tones[i] + shade / edge).coerceIn(-strength - 2, strength)
            }
        }
        fun channel(shift: Int, tone: Int) = (((base ushr shift) and 255) + tone).coerceIn(0, 255)
        val pixels = IntArray(tones.size) { i ->
            val tone = tones[i]
            (0xFF shl 24) or (channel(16, tone) shl 16) or (channel(8, tone) shl 8) or channel(0, tone)
        }
        return Bitmap.createBitmap(pixels, TILE, TILE, Bitmap.Config.ARGB_8888)
    }

    fun warmPaper(stamp: Boolean, scale: Float = 1f): BitmapShader = BitmapShader(
        if (stamp) stampTile else reportTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT
    ).apply {
        if (scale != 1f) setLocalMatrix(Matrix().apply { setScale(scale, scale) })
    }

    /**
     * Draw entirely inside the caller's clipped paper. Broad light establishes direction;
     * the short warm-gray lower edge reads as thickness after downsampling, not an outline.
     */
    fun drawPaperEdges(canvas: Canvas, paint: Paint, bounds: RectF, strength: Int) {
        if (bounds.width() <= 0f || bounds.height() <= 0f) return
        val w = bounds.width()
        val h = bounds.height()
        val weight = strength.coerceIn(0, 255)
        val edge = minOf(w, h) * .033f
        fun wash(x: Float, y: Float, toX: Float, toY: Float, start: Int, end: Int, area: RectF) {
            paint.color = -1
            paint.alpha = weight
            paint.shader = LinearGradient(x, y, toX, toY, start, end, Shader.TileMode.CLAMP)
            canvas.drawRect(area, paint)
        }
        wash(bounds.left, bounds.top, bounds.left, bounds.top + h * .33f,
            0x59FFFDF6, 0x00FFFDF6, bounds)
        wash(bounds.left, bounds.top, bounds.left + w * .20f, bounds.top,
            0x28FFFEF6, 0x00FFFEF6, bounds)
        wash(bounds.left, bounds.bottom - edge * 2.4f, bounds.left, bounds.bottom,
            0x00977149, 0x48977149, bounds)
        val cutEdge = RectF(bounds.left, bounds.bottom - edge * .62f, bounds.right, bounds.bottom)
        wash(cutEdge.left, cutEdge.top, cutEdge.left, cutEdge.bottom,
            0x2B806344, 0x5E806344, cutEdge)
        paint.shader = null
        paint.alpha = 255
    }

    /** A small top-side satin highlight. Cool document styles intentionally have no grain. */
    fun bluePaper(width: Float, height: Float): LinearGradient = LinearGradient(
        width * .12f, 0f, width * .26f, height.coerceAtLeast(1f),
        intArrayOf(0xFFF6F9FF.toInt(), 0xFFFEFEFF.toInt(), coolPaper),
        floatArrayOf(0f, .28f, 1f), Shader.TileMode.CLAMP,
    )
}
