package com.watermark.camera.data.collage

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.watermark.camera.data.material.StationeryMaterial

/** Native decoration stays in the frame; never clips photo pixels or requires network assets. */
internal fun drawPaperCollageFrame(
    canvas: Canvas,
    paint: Paint,
    frame: CollageFrame,
    heading: CollageHeadingLayout,
    width: Float,
    total: Float,
    pad: Float,
    corner: Float,
) {
    val notebook = frame == CollageFrame.SPIRAL_NOTEBOOK
    val blue = frame == CollageFrame.BLUE_DOCUMENT
    val ink = when (frame) {
        CollageFrame.BLUE_DOCUMENT -> StationeryMaterial.blueInk
        CollageFrame.SPIRAL_NOTEBOOK -> 0xFF365760.toInt()
        else -> 0xFF544735.toInt()
    }
    val muted = when {
        blue -> 0xFFB6C4D4.toInt()
        notebook -> 0xFFB5C8CA.toInt()
        else -> 0xFFD4C2A3.toInt()
    }
    val radius = corner.coerceIn(0f, 24f) * 2f
    val floor = total - 60f
    fun rule(y: Float, color: Int = muted, thick: Float = 2f) {
        paint.color = color
        paint.strokeWidth = thick
        canvas.drawLine(pad, y, width - pad, y, paint)
    }
    fun text(line: String, x: Float, y: Float, size: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        if (line.isBlank()) return
        paint.color = ink
        paint.textSize = size
        paint.textAlign = align
        paint.typeface = if (bold) collageHeadingTypeface(frame) else Typeface.DEFAULT
        canvas.drawText(line, x, y, paint)
        paint.textAlign = Paint.Align.LEFT
    }
    paint.color = -1
    if (notebook) {
        drawSpiralNotebookStock(canvas, paint, width, total, pad, heading.height, radius)
    } else {
        CollageStock.stacked(canvas, paint, width, total, pad, heading.height, radius, cool = blue)
        val paperRule = if (blue) 0xFFCBD8E4.toInt() else 0xFFBAA587.toInt()
        paint.color = paperRule
        paint.strokeWidth = 2.6f
        canvas.drawLine(pad / 2f, 31f, pad / 2f, total - 45f, paint)
        canvas.drawLine(width - pad / 2f - 7f, 31f, width - pad / 2f - 7f, total - 45f, paint)
        if (!blue) {
            // Debossed cut line, separated from the date and the photo area.
            val y = pad + heading.height - 11f
            rule(y, 0xFFB6A082.toInt(), 3.2f)
            rule(y + 4f, 0xFFFDF7E9.toInt(), 2.4f)
        }
    }

    when {
        blue -> {
            rule(62f, ink, 6f)
            rule(75f, ink, 3f)
            text(heading.title, width / 2f, 164f, heading.titleSize, true, Paint.Align.CENTER)
            rule(194f, ink, 4f)
            rule(205f, ink, 2f)
        }
        notebook -> {
            text(heading.title, pad, 165f, heading.titleSize, true)
            rule(203f, ink, 2f)
        }
        else -> {
            text(heading.title, width / 2f, 163f, heading.titleSize, true, Paint.Align.CENTER)
            rule(203f)
        }
    }
    heading.lines.forEachIndexed { i, line ->
        val y = 250f + i * heading.lineHeight
        text(line, pad, y, heading.lineSize)
        rule(y + 16f)
    }
    rule(floor, if (blue) ink else muted, if (blue) 4f else 2f)
    if (blue) rule(floor + 10f, ink, 2f)
    paint.style = Paint.Style.FILL
    paint.textAlign = Paint.Align.LEFT
}
