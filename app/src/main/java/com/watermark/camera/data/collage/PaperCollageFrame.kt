package com.watermark.camera.data.collage

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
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
        drawSpiralMaterial(canvas, paint, width, total, pad, heading.height, radius)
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

private fun drawSpiralMaterial(canvas: Canvas, p: Paint, w: Float, h: Float, inset: Float, header: Float, radius: Float) {
    val rounded = radius.coerceAtLeast(12f)
    val faceBottom = h - 21f
    p.color = 0x14655132
    canvas.drawRoundRect(5f, 37f, w - 2f, h - 3f, rounded, rounded, p)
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
    CollageStock.band(canvas, p, RectF(9f, 25f, w - 9f, 112f),
        intArrayOf(0xFFCFBF9E.toInt(), 0x00DFCFB4), 12f)
    CollageStock.texture(canvas, p, RectF(14f, 43f, w - 15f, headEnd), 2.35f)
    p.color = 0x477C9CB0
    p.strokeWidth = 1.7f
    for (x in 24..(w.toInt() - 20) step 34) {
        canvas.drawLine(x.toFloat(), 61f, x.toFloat(), headEnd, p)
        canvas.drawLine(x.toFloat(), h - 66f, x.toFloat(), faceBottom - 9f, p)
    }
    for (y in 69..headEnd.toInt() step 34) canvas.drawLine(14f, y.toFloat(), w - 14f, y.toFloat(), p)
    canvas.drawLine(14f, h - 45f, w - 14f, h - 45f, p)
    p.color = 0x878C6755.toInt()
    p.strokeWidth = 3f
    canvas.drawLine(inset - 12f, 68f, inset - 12f, headEnd, p)
    p.color = 0x56A77F67
    p.strokeWidth = 1.7f
    canvas.drawLine(inset - 6f, 68f, inset - 6f, headEnd, p)
    p.color = 0xFFCCBB96.toInt()
    canvas.drawLine(28f, faceBottom - 2f, w - 28f, faceBottom - 2f, p)

    // One open wire path and brushed-steel gradient, reused for every ring.
    val hook = Path().apply {
        moveTo(-11f, 49f); cubicTo(-19f, 39f, -20f, 9f, -8f, 5f)
        cubicTo(3f, 0f, 17f, 7f, 16f, 23f); cubicTo(17f, 35f, 13f, 47f, 7f, 52f)
    }
    val metal = LinearGradient(-15f, 5f, 15f, 53f,
        intArrayOf(0xFFF8FDFF.toInt(), 0xFFB0C0C9.toInt(), 0xFF33444F.toInt()),
        floatArrayOf(0f, .47f, 1f), Shader.TileMode.CLAMP)
    val cap = p.strokeCap
    p.strokeCap = Paint.Cap.ROUND
    repeat(8) { i ->
        val x = inset + (i + .5f) * (w - 2f * inset) / 8f
        val saved = canvas.save()
        canvas.translate(x, 0f)
        p.color = 0x36A18B65; canvas.drawOval(-18f, 44f, 20f, 65f, p)
        p.color = 0xFFFFF3D6.toInt(); canvas.drawOval(-18f, 42f, 18f, 62f, p)
        p.color = 0xFF786951.toInt(); canvas.drawOval(-15f, 41f, 15f, 57f, p)
        p.color = 0xFF4F4639.toInt(); canvas.drawOval(-12f, 42f, 13f, 52f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 13f; p.color = 0xFF4B5C65.toInt(); canvas.drawPath(hook, p)
        p.strokeWidth = 8.4f; p.color = -1; p.shader = metal; canvas.drawPath(hook, p)
        p.shader = null
        p.strokeWidth = 2f
        p.color = 0xAFF7FCFF.toInt()
        val reflection = canvas.save()
        canvas.translate(-1.5f, -1.6f)
        canvas.drawPath(hook, p)
        canvas.restoreToCount(reflection)
        p.style = Paint.Style.FILL
        canvas.restoreToCount(saved)
    }
    p.strokeCap = cap
}
