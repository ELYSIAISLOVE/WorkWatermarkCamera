package com.watermark.camera.data.collage

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.random.Random

/** Native decoration stays in the frame; never clips photo pixels or requires network assets. */
internal fun drawPaperCollageFrame(
    canvas: Canvas,
    paint: Paint,
    frame: CollageFrame,
    heading: CollageHeading,
    details: List<String>,
    date: String,
    width: Float,
    total: Float,
    pad: Float,
    header: Float,
    photoCount: Int,
    corner: Float,
) {
    val notebook = frame == CollageFrame.SPIRAL_NOTEBOOK
    val blue = frame == CollageFrame.BLUE_DOCUMENT
    val ink = when (frame) {
        CollageFrame.BLUE_DOCUMENT -> 0xFF20528E.toInt()
        CollageFrame.SPIRAL_NOTEBOOK -> 0xFF375D6B.toInt()
        else -> 0xFF504932.toInt()
    }
    val paper = when (frame) {
        CollageFrame.BLUE_DOCUMENT -> 0xFFFFFEFA.toInt()
        CollageFrame.SPIRAL_NOTEBOOK -> 0xFFFAF7EA.toInt()
        else -> 0xFFF4EBD7.toInt()
    }
    val muted = when {
        blue -> 0xFF7792AD.toInt()
        notebook -> 0xFFB5C8CA.toInt()
        else -> 0xFFA99B7A.toInt()
    }
    val radius = corner.coerceIn(0f, 24f) * 2f
    val floor = total - 62f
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
        paint.typeface = if (bold) Typeface.create("serif", Typeface.BOLD) else Typeface.DEFAULT
        canvas.drawText(ellipsize(line, width - 2f * pad - 16f, paint), x, y, paint)
        paint.textAlign = Paint.Align.LEFT
    }
    paint.color = paper
    if (notebook) {
        paint.color = 0xFFE4DCC1.toInt()
        canvas.drawRoundRect(11f, 34f, width - 11f, total - 6f, radius, radius, paint)
        paint.color = 0xFFF1E8D4.toInt()
        canvas.drawRoundRect(4f, 30f, width - 4f, total - 13f, radius, radius, paint)
        paint.color = paper
        canvas.drawRoundRect(0f, 25f, width, total - 20f, radius, radius, paint)
        // Square ruling only in the header and the footer, never on photos.
        val headerEnd = pad + header - 9f
        paint.color = 0x187B9AA5
        paint.strokeWidth = 1.5f
        for (x in 24..width.toInt() step 41) canvas.drawLine(x.toFloat(), 50f, x.toFloat(), headerEnd, paint)
        for (y in 54..headerEnd.toInt() step 41) canvas.drawLine(14f, y.toFloat(), width - 14f, y.toFloat(), paint)
        for (i in 0 until 8) {
            val x = pad + (i + .5f) * (width - 2f * pad) / 8f
            paint.color = 0xFFA3987C.toInt()
            canvas.drawOval(x - 17f, 40f, x + 17f, 62f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            paint.color = 0xFF3C535A.toInt()
            canvas.drawRoundRect(x - 12f, 6f, x + 12f, 54f, 12f, 12f, paint)
            paint.color = 0xFFADBDC2.toInt()
            paint.strokeWidth = 2f
            canvas.drawRoundRect(x - 9f, 7f, x + 9f, 52f, 9f, 9f, paint)
            paint.style = Paint.Style.FILL
        }
    } else {
        canvas.drawRoundRect(0f, 0f, width, total, radius, radius, paint)
        if (!blue) {
            // Fixed faint fibers around the frame for an understated paper effect.
            val grain = Random(1974)
            paint.color = 0x239A865A
            paint.strokeWidth = 1f
            repeat(360) {
                val x = grain.nextFloat() * width
                val y = if (x < pad || x > width - pad) grain.nextFloat() * total else grain.nextFloat() * (pad + header)
                canvas.drawLine(x, y, x + 2f + grain.nextFloat() * 6f, y + 1f, paint)
            }
            paint.color = muted
            paint.strokeWidth = 2f
            paint.style = Paint.Style.STROKE
            canvas.drawRect(pad / 2f, 31f, width - pad / 2f, total - 33f, paint)
            paint.style = Paint.Style.FILL
        }
    }
    val title = heading.title.ifBlank {
        when {
            blue -> "现场巡检报告"
            notebook -> "现场手记"
            else -> "巡检记录"
        }
    }
    when {
        blue -> {
            rule(62f, ink, 6f); rule(74f, ink, 2f)
            text(title, width / 2f, 164f, 78f, true, Paint.Align.CENTER)
            rule(194f, ink, 3f); rule(203f, ink, 2f)
        }
        notebook -> {
            text(title, pad + 9f, 165f, 67f, true)
            rule(203f, ink, 2f)
        }
        else -> {
            text(title, width / 2f, 163f, 70f, true, Paint.Align.CENTER)
            rule(203f)
        }
    }
    text(date, pad + 8f, 250f, 34f)
    rule(269f)
    details.forEachIndexed { i, line ->
        text(line, pad + 8f, 309f + i * 48f, 34f)
        rule(319f + i * 48f)
    }
    rule(floor, if (blue) ink else muted, if (blue) 4f else 2f)
    text("巡检影像 · $photoCount 张照片", pad + 8f, floor + 37f, 30f)
    if (blue) rule(total - 17f, ink, 2f)
    paint.style = Paint.Style.FILL
    paint.textAlign = Paint.Align.LEFT
}
