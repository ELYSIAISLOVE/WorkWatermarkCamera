package com.watermark.camera.ui.markup

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.exifinterface.media.ExifInterface
import kotlin.math.hypot

internal const val MARKUP_MAX_PIXELS = 4_200_000L
internal const val MARKUP_MAX_SIDE = 4096

internal class MarkPhoto(val bitmap: Bitmap, val orientation: Int, val sampled: Boolean) {
    private val swapped = orientation in 5..8
    val width = if (swapped) bitmap.height else bitmap.width
    val height = if (swapped) bitmap.width else bitmap.height
}

internal fun decodeMarkupPhoto(path: String, maxPixels: Long, maxSide: Int): MarkPhoto {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    check(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取原照片" }
    val sample = markupSampleSize(bounds.outWidth, bounds.outHeight, maxPixels, maxSide)
    val orientation = runCatching {
        ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    val bitmap = BitmapFactory.decodeFile(path, options) ?: error("无法读取原照片")
    return MarkPhoto(bitmap, orientation, sample > 1)
}

internal fun sourceNeedsMarkupResize(path: String): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    return bounds.outWidth > 0 && bounds.outHeight > 0 &&
        markupSampleSize(bounds.outWidth, bounds.outHeight, MARKUP_MAX_PIXELS, MARKUP_MAX_SIDE) > 1
}

/** Image coordinates are EXIF-upright in both preview and export. Draw onto a new canvas, never the input. */
internal class MarkupRenderer {
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val arrow = Path()
    private val matrix = Matrix()

    fun drawPhoto(canvas: Canvas, photo: MarkPhoto, rect: MarkRect) {
        val l = rect.left
        val t = rect.top
        val r = l + rect.width
        val b = t + rect.height
        val destination = when (photo.orientation) {
            2 -> floatArrayOf(r, t, l, t, r, b)
            3 -> floatArrayOf(r, b, l, b, r, t)
            4 -> floatArrayOf(l, b, r, b, l, t)
            5 -> floatArrayOf(l, t, l, b, r, t)
            6 -> floatArrayOf(r, t, r, b, l, t)
            7 -> floatArrayOf(r, b, r, t, l, b)
            8 -> floatArrayOf(l, b, l, t, r, b)
            else -> floatArrayOf(l, t, r, t, l, b)
        }
        matrix.setPolyToPoly(
            floatArrayOf(0f, 0f, photo.bitmap.width.toFloat(), 0f, 0f, photo.bitmap.height.toFloat()),
            0, destination, 0, 3,
        )
        canvas.drawBitmap(photo.bitmap, matrix, imagePaint)
    }

    fun drawStrokes(canvas: Canvas, strokes: List<MarkStroke>, pending: MarkStroke?, rect: MarkRect) {
        val save = canvas.save()
        canvas.clipRect(rect.left, rect.top, rect.left + rect.width, rect.top + rect.height)
        val thickness = maxOf(1.25f, minOf(rect.width, rect.height) * 0.007f)
        strokes.forEach { drawStroke(canvas, it, rect, thickness) }
        pending?.let { drawStroke(canvas, it, rect, thickness) }
        canvas.restoreToCount(save)
    }

    private fun drawStroke(canvas: Canvas, stroke: MarkStroke, rect: MarkRect, thickness: Float) {
        val sx = rect.left + stroke.start.x * rect.width
        val sy = rect.top + stroke.start.y * rect.height
        val ex = rect.left + stroke.end.x * rect.width
        val ey = rect.top + stroke.end.y * rect.height
        if (stroke.tool == MarkTool.ARROW) {
            val len = hypot(ex - sx, ey - sy)
            if (len < 0.01f) return
            val ux = (ex - sx) / len
            val uy = (ey - sy) / len
            val head = minOf(thickness * 5.0f, len * 0.40f)
            val wx = ex - ux * head
            val wy = ey - uy * head
            val tip = head * 0.60f
            arrow.rewind()
            arrow.moveTo(sx, sy)
            arrow.lineTo(ex, ey)
            arrow.moveTo(wx - uy * tip, wy + ux * tip)
            arrow.lineTo(ex, ey)
            arrow.lineTo(wx + uy * tip, wy - ux * tip)
        }
        for (outline in 0..1) {
            paint.color = if (outline == 0) Color.BLACK else stroke.color
            paint.strokeWidth = if (outline == 0) thickness * 1.55f else thickness
            if (stroke.tool == MarkTool.ARROW) canvas.drawPath(arrow, paint)
            else canvas.drawRect(minOf(sx, ex), minOf(sy, ey), maxOf(sx, ex), maxOf(sy, ey), paint)
        }
    }
}
