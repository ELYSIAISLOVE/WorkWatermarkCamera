package com.watermark.camera.data.collage

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/**
 * Pigment and cut stock for collage only. Texture is a fixed 128px transparent tile;
 * all light and thickness cues come from vector strokes, not a sheet-size bitmap.
 * The photo pass always draws after this pass.
 */
internal object CollageStock {
    private const val TILE = 128
    private fun grain(woven: Boolean): Bitmap {
        val pixels = IntArray(TILE * TILE) { i ->
            val x = i % TILE
            val y = i / TILE
            var seed = x * 92_837_111 + y * 689_287_499 + 97
            seed = (seed xor (seed ushr 15)) * 1_274_126_177
            val noise = ((seed xor (seed ushr 13)) ushr 24) - 128
            val crossing = if (woven) when {
                x % 4 == 0 && y % 4 != 0 -> 10
                y % 4 == 0 && x % 4 != 0 -> -11
                else -> 0
            } else 0
            val signed = noise / (if (woven) 17 else 22) + crossing
            val ink = if (signed >= 0) 0xFFFFFF else 0x273443
            (kotlin.math.abs(signed) shl 24) or ink
        }
        // Fine, locally varied cellulose fibres. Primarily visible on zoom.
        if (!woven) for (i in 0 until 93) {
            val x = (i * 73 + i * i * 13) % TILE
            val y = (i * 37 + i * i * 3) % TILE
            for (s in 0..(4 + i % 8)) {
                val alpha = if (s == 0 || s == 4 + i % 8) 4 else 9 + i % 6
                pixels[((y + s / 4) % TILE) * TILE + (x + s) % TILE] =
                    (alpha shl 24) or (if (i % 3 == 0) 0xFFFFFF else 0x8D775A)
            }
        }
        return Bitmap.createBitmap(pixels, TILE, TILE, Bitmap.Config.ARGB_8888)
    }
    private val fibres by lazy { grain(false) }
    private val linen by lazy { grain(true) }

    fun band(canvas: Canvas, p: Paint, bound: RectF, colors: IntArray, radius: Float) {
        if (bound.isEmpty) return
        p.color = -1
        p.shader = LinearGradient(bound.left, bound.top, bound.left, bound.bottom, colors, null, Shader.TileMode.CLAMP)
        if (radius > 0) canvas.drawRoundRect(bound, radius, radius, p) else canvas.drawRect(bound, p)
        p.shader = null
    }

    fun texture(canvas: Canvas, p: Paint, bound: RectF, scale: Float, woven: Boolean = false, radius: Float = 0f) {
        if (bound.isEmpty) return
        p.color = -1
        p.shader = BitmapShader(if (woven) linen else fibres, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(scale, scale) })
        }
        if (radius > 0) canvas.drawRoundRect(bound, radius, radius, p) else canvas.drawRect(bound, p)
        p.shader = null
    }

    fun stacked(canvas: Canvas, p: Paint, w: Float, h: Float, pad: Float, head: Float, radius: Float, cool: Boolean) {
        val edge = if (cool) 0xFFA9B8C7.toInt() else 0xFFB6A084.toInt()
        val stock = if (cool) 0xFFD0DCE5.toInt() else 0xFFD2BE9F.toInt()
        val inner = if (cool) 0xFFF0F4F9.toInt() else 0xFFF6EBD7.toInt()
        val light = if (cool) 0xFFFCFDFF.toInt() else 0xFFFFF9EE.toInt()
        val deep = if (cool) 0xFFE4ECF4.toInt() else 0xFFEDDFCA.toInt()
        val paperRadius = radius.coerceAtLeast(6f)
        // Two offset leaves show at the right and bottom without narrowing photo content.
        p.color = stock
        canvas.drawRoundRect(8f, 10f, w, h - 2f, paperRadius, paperRadius, p)
        p.color = if (cool) 0xFFDEE6ED.toInt() else 0xFFE6D5BA.toInt()
        canvas.drawRoundRect(4f, 5f, w - 6f, h - 8f, paperRadius, paperRadius, p)
        val face = RectF(0f, 0f, w - 15f, h - 19f)
        p.color = inner
        canvas.drawRoundRect(face, paperRadius, paperRadius, p)
        val clip = android.graphics.Path().apply { addRoundRect(face, paperRadius, paperRadius, android.graphics.Path.Direction.CW) }
        val saved = canvas.save()
        canvas.clipPath(clip)
        val top = (head + pad).coerceAtMost(face.bottom)
        // A broad matte tonal transition and narrow cut edges survive phone-fit/JPEG.
        band(canvas, p, RectF(0f, 0f, face.right, top), intArrayOf(deep, light, inner), 0f)
        texture(canvas, p, RectF(0f, 0f, face.right, top), if (cool) 2.0f else 2.65f)
        band(canvas, p, RectF(0f, face.bottom - 24f, face.right, face.bottom),
            if (cool) intArrayOf(inner, 0xFFDCE5EE.toInt()) else intArrayOf(inner, 0xFFE6D6B9.toInt()), 0f)
        p.color = light
        canvas.drawRect(5f, 2f, face.right - 5f, 5f, p)
        canvas.restoreToCount(saved)
        p.color = edge
        p.strokeWidth = 2.5f
        canvas.drawLine(pad * .55f, face.bottom + 1f, face.right - pad * .35f, face.bottom + 1f, p)
        p.strokeWidth = 2f
        canvas.drawLine(pad * .55f + 6f, h - 8f, w - pad * .42f, h - 8f, p)
    }

    fun flat(canvas: Canvas, p: Paint, formal: Boolean, w: Float, h: Float, pad: Float, head: Float, radius: Float) {
        val face = RectF(0f, 0f, w, h)
        p.color = if (formal) 0xFFF6F7F4.toInt() else 0xFFFCFAF4.toInt()
        canvas.drawRoundRect(face, radius, radius, p)
        val saved = canvas.save()
        canvas.clipPath(android.graphics.Path().apply { addRoundRect(face, radius, radius, android.graphics.Path.Direction.CW) })
        val header = RectF(0f, 0f, w, pad + head)
        band(canvas, p, header,
            if (formal) intArrayOf(0xFFDFE6DE.toInt(), 0xFFFDFFFA.toInt(), 0xFFF2F5EE.toInt())
            else intArrayOf(0xFFEDE4D2.toInt(), 0xFFFFFCF6.toInt(), 0xFFF7EFDE.toInt()), 0f)
        texture(canvas, p, header, 2.0f)
        if (formal) {
            val cover = RectF(0f, 0f, w, pad + 85f)
            band(canvas, p, cover, intArrayOf(0xFF31564B.toInt(), 0xFF25473E.toInt(), 0xFF132F28.toInt()), 0f)
            texture(canvas, p, cover, 1.65f, woven = true)
            p.color = 0x718AB8A5
            canvas.drawRect(0f, 3f, w, 7f, p)
            p.color = 0xFF768F7D.toInt()
            canvas.drawRect(0f, cover.bottom - 5f, w, cover.bottom - 1f, p)
        } else {
            p.color = 0xFFE2C8A3.toInt()
            canvas.drawRect(0f, 0f, 13f, header.bottom, p)
            p.color = 0x80FFFEF5.toInt()
            canvas.drawRect(13f, 0f, 19f, header.bottom, p)
        }
        // Footer is within the pre-existing photo padding; no layout change.
        band(canvas, p, RectF(0f, h - 17f, w, h),
            if (formal) intArrayOf(0x00ABB9AB, 0xFFABB9AB.toInt()) else intArrayOf(0x00CCBFA6, 0xFFCCBFA6.toInt()), 0f)
        canvas.restoreToCount(saved)
    }
}
