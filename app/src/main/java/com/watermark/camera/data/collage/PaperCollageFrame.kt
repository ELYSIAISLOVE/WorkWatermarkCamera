package com.watermark.camera.data.collage

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.Shader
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
        drawSpiralMaterial(canvas, paint, width, total, pad, header, radius)
    } else {
        paint.shader = if (blue) LinearGradient(0f, 0f, width, 470f,
            0xFFF2F5FA.toInt(), 0xFFFFFEFA.toInt(), Shader.TileMode.CLAMP)
        else LinearGradient(0f, 0f, width, 470f,
            intArrayOf(0xFFF0DFC1.toInt(), 0xFFFAF3E3.toInt(), 0xFFEDE0C4.toInt()),
            floatArrayOf(0f, .64f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f, 0f, width, total, radius, radius, paint)
        paint.shader = null
        if (!blue) {
            // Fixed faint fibers around the frame for an understated paper effect.
            val grain = Random(1974)
            paint.color = 0x239A865A
            paint.strokeWidth = 1f
            repeat(620) {
                val x = 18f + grain.nextFloat() * (width - 44f)
                val y = if (it % 5 == 0) total - 68f + grain.nextFloat() * 58f
                    else 18f + grain.nextFloat() * (pad + header - 38f)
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

private fun drawSpiralMaterial(canvas: Canvas, p: Paint, w: Float, h: Float, inset: Float, header: Float, radius: Float) {
    val rounded = radius.coerceAtLeast(12f)
    val faceBottom = h - 21f
    p.color = 0x22655132
    canvas.drawRoundRect(7f, 35f, w - 2f, h - 3f, rounded, rounded, p)
    for (page in 0..3) {
        val dx = 6f - page * 1.2f
        val bottom = h - 6f - page * 4f
        p.color = if (page % 2 == 0) 0xFFE7DEC6.toInt() else 0xFFF5ECD7.toInt()
        canvas.drawRoundRect(dx, 31f, w - dx, bottom, rounded, rounded, p)
        p.color = 0x506B5A3A
        p.strokeWidth = 1.4f
        canvas.drawLine(dx + rounded, bottom - 1f, w - dx - rounded, bottom - 1f, p)
    }
    p.color = -1
    p.shader = LinearGradient(0f, 25f, w, 163f,
        intArrayOf(0xFFF5ECD5.toInt(), 0xFFFFFDF4.toInt(), 0xFFEEE5CD.toInt()),
        floatArrayOf(0f, .57f, 1f), Shader.TileMode.CLAMP)
    canvas.drawRoundRect(2f, 25f, w - 2f, faceBottom, rounded, rounded, p)
    p.shader = null
    val headEnd = inset + header - 9f
    p.color = 0x277C9CB0
    p.strokeWidth = 1.7f
    for (x in 24..(w.toInt() - 20) step 34) {
        canvas.drawLine(x.toFloat(), 61f, x.toFloat(), headEnd, p)
        canvas.drawLine(x.toFloat(), h - 66f, x.toFloat(), faceBottom - 9f, p)
    }
    for (y in 69..headEnd.toInt() step 34) canvas.drawLine(14f, y.toFloat(), w - 14f, y.toFloat(), p)
    canvas.drawLine(14f, h - 45f, w - 14f, h - 45f, p)
    p.color = 0x608AA8B8
    canvas.drawLine(inset - 10f, 67f, inset - 10f, headEnd, p)

    // One open wire path and brushed-steel gradient, reused for every ring.
    val hook = Path().apply {
        moveTo(-11f, 49f); cubicTo(-19f, 39f, -20f, 9f, -8f, 5f)
        cubicTo(3f, 0f, 17f, 7f, 16f, 23f); cubicTo(17f, 35f, 13f, 47f, 7f, 52f)
    }
    val metal = LinearGradient(0f, 4f, 0f, 53f,
        intArrayOf(0xFFF3F6F7.toInt(), 0xFF939FA3.toInt(), 0xFF34454E.toInt(), 0xFFE0E8E9.toInt(), 0xFF46565E.toInt()),
        floatArrayOf(0f, .2f, .49f, .69f, 1f), Shader.TileMode.CLAMP)
    val cap = p.strokeCap
    p.strokeCap = Paint.Cap.ROUND
    repeat(8) { i ->
        val x = inset + (i + .5f) * (w - 2f * inset) / 8f
        val saved = canvas.save()
        canvas.translate(x, 0f)
        p.color = 0xFFDBC8A5.toInt(); canvas.drawOval(-20f, 40f, 21f, 65f, p)
        p.color = 0xFF62523D.toInt(); canvas.drawOval(-16f, 42f, 17f, 60f, p)
        p.color = 0xFF3E372D.toInt(); canvas.drawOval(-13f, 44f, 15f, 54f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 15f; p.color = 0x3B2B241A
        val shadow = canvas.save()
        canvas.translate(3f, 5f); canvas.drawPath(hook, p); canvas.restoreToCount(shadow)
        p.strokeWidth = 11f; p.color = 0xFF35454D.toInt(); canvas.drawPath(hook, p)
        p.strokeWidth = 8f; p.color = -1; p.shader = metal; canvas.drawPath(hook, p)
        p.shader = null
        p.style = Paint.Style.FILL
        canvas.restoreToCount(saved)
    }
    p.strokeCap = cap
}
