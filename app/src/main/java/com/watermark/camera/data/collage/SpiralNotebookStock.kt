package com.watermark.camera.data.collage

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/**
 * A top-turn Wire-O notebook. All coordinates are in the same 1440-point sheet space as the
 * other collage frames. This is underpainting: the shared renderer draws unmodified photos
 * and watermarks over it afterwards. No extra bitmap, picture layer or per-loop shader.
 */
internal fun drawSpiralNotebookStock(
    canvas: Canvas, paint: Paint, width: Float, height: Float, pad: Float, heading: Float, radius: Float,
) {
    val paperLeft = 9f
    val paperRight = width - 21f
    val paperTop = 48f
    val paperBottom = height - 27f
    val round = radius.coerceIn(8f, 22f)
    val cap = paint.strokeCap
    paint.style = Paint.Style.FILL

    // Thin matte chipboard, then the paper block. Keep the extra leaf width inside the
    // existing 52-point margin; this is not a frame thickness applied to the photographs.
    paint.color = 0x2557492F
    canvas.drawRoundRect(10f, 43f, width - 2f, height - 2f, round, round, paint)
    paint.color = 0xFFA99A7B.toInt()
    canvas.drawRoundRect(7f, 41f, width - 6f, height - 5f, round, round, paint)
    paint.color = 0xFFD8D2C4.toInt()
    canvas.drawRoundRect(7f, 43f, width - 10f, height - 12f, round, round, paint)
    for (sheet in 0..3) {
        val sheetRight = width - (11f + 2.2f * sheet)
        val bottom = height - (14f + 3.1f * sheet)
        paint.color = if (sheet % 2 == 0) 0xFFF2EDE0.toInt() else 0xFFE9E4D7.toInt()
        canvas.drawRoundRect(7f, 44f, sheetRight, bottom, round, round, paint)
        paint.color = 0x807B7361.toInt()
        paint.strokeWidth = 1.2f
        canvas.drawLine(7f + round, bottom - .7f, sheetRight - round, bottom - .7f, paint)
        canvas.drawLine(sheetRight - .7f, 46f + round, sheetRight - .7f, bottom - round, paint)
    }

    // A narrow already-turned leaf peeks out beyond the binding. Its rising edge
    // and curved underside are distinct from the flat writing page.
    val turned = Path().apply {
        moveTo(18f, 45f)
        cubicTo(18f, 27f, 25f, 9f, 58f, 7f)
        cubicTo(width * .22f, 3f, width * .58f, 9f, paperRight - 32f, 15f)
        quadTo(paperRight - 8f, 16f, paperRight - 9f, 35f)
        lineTo(paperRight - 13f, 53f)
        lineTo(22f, 58f)
        close()
    }
    paint.color = -1
    paint.shader = LinearGradient(0f, 5f, 0f, 55f,
        intArrayOf(0xFFFBFAF5.toInt(), 0xFFF1EEE5.toInt(), 0xFFC6C1B2.toInt()),
        floatArrayOf(0f, .50f, 1f), Shader.TileMode.CLAMP)
    canvas.drawPath(turned, paint)
    paint.shader = null

    val loop = Path().apply {
        // Rear leg rises first and will be occluded by the leading edge of the page.
        moveTo(-7f, 56f)
        cubicTo(-9f, 34f, -10f, 18f, -3f, 16f)
        cubicTo(5f, 13f, 12f, 36f, 12f, 49f)
        cubicTo(13f, 60f, 10f, 71f, 9f, 76f)
    }
    val specular = Path().apply {
        moveTo(-8f, 31f)
        cubicTo(-8f, 21f, -5f, 15f, -2f, 15f)
        cubicTo(4f, 14f, 9f, 28f, 10f, 37f)
    }
    val pairs = 27
    val bindingStart = pad - 1f
    val bindingSpan = width - 2f * bindingStart
    paint.strokeCap = Paint.Cap.ROUND
    fun eachWire(draw: () -> Unit) {
        repeat(pairs) { i ->
            val pairX = bindingStart + (i + .5f) * bindingSpan / pairs
            for (wire in 0..1) {
                val saved = canvas.save()
                canvas.translate(pairX + if (wire == 0) -7.5f else 7.5f, 0f)
                draw()
                canvas.restoreToCount(saved)
            }
        }
    }
    paint.style = Paint.Style.STROKE
    eachWire {
        paint.color = 0xFF2A2D30.toInt()
        paint.strokeWidth = 5.4f
        canvas.drawPath(loop, paint)
        paint.color = 0xBEADB4B8.toInt()
        paint.strokeWidth = 1.4f
        canvas.drawPath(specular, paint)
    }

    // Draw the writing leaf over the lower half of the rear legs, then bring only
    // the descending front leg back in front so it visibly enters its punched hole.
    paint.style = Paint.Style.FILL
    val face = RectF(paperLeft, paperTop, paperRight, paperBottom)
    paint.color = -1
    paint.shader = LinearGradient(0f, paperTop, 0f, paperTop + 135f,
        intArrayOf(0xFFE0DCCD.toInt(), 0xFFFAF8F0.toInt(), 0xFFFCFAF4.toInt()),
        floatArrayOf(0f, .27f, 1f), Shader.TileMode.CLAMP)
    canvas.drawRoundRect(face, round, round, paint)
    paint.shader = null
    val headEnd = pad + heading - 9f
    CollageStock.texture(canvas, paint, RectF(15f, 82f, paperRight - 8f, headEnd), 2.35f)
    paint.color = 0x447393AC
    paint.strokeWidth = 1.7f
    for (x in 28..(paperRight.toInt() - 15) step 34) {
        canvas.drawLine(x.toFloat(), 88f, x.toFloat(), headEnd, paint)
        canvas.drawLine(x.toFloat(), height - 66f, x.toFloat(), paperBottom - 7f, paint)
    }
    for (y in 88..headEnd.toInt() step 34) canvas.drawLine(15f, y.toFloat(), paperRight - 8f, y.toFloat(), paint)
    canvas.drawLine(15f, height - 45f, paperRight - 8f, height - 45f, paint)
    paint.color = 0x709F715C
    paint.strokeWidth = 2.3f
    canvas.drawLine(pad - 10f, 89f, pad - 10f, headEnd, paint)
    paint.color = 0xD5B9AD93.toInt()
    paint.strokeWidth = 1.8f
    canvas.drawLine(26f, paperBottom - 1.5f, paperRight - 18f, paperBottom - 1.5f, paint)

    val front = Path().apply {
        moveTo(12f, 47f)
        cubicTo(13f, 56f, 11f, 70f, 9f, 76f)
    }
    eachWire {
        paint.color = 0x29544A38
        canvas.drawOval(-3f, 75f, 20f, 86f, paint)
        paint.color = 0xFFFAF8ED.toInt()
        canvas.drawRoundRect(2f, 70f, 17f, 84f, 3f, 3f, paint)
        paint.color = 0xFF6D675B.toInt()
        canvas.drawRoundRect(3.5f, 70f, 15.5f, 81.5f, 2.5f, 2.5f, paint)
        paint.color = 0xFF383833.toInt()
        canvas.drawRoundRect(5f, 71f, 13.5f, 78.5f, 2f, 2f, paint)

        paint.style = Paint.Style.STROKE
        paint.color = 0x3E675C46
        paint.strokeWidth = 7f
        val shadow = canvas.save()
        canvas.translate(2.4f, 1.8f)
        canvas.drawPath(front, paint)
        canvas.restoreToCount(shadow)
        paint.color = 0xFF2A2D30.toInt()
        paint.strokeWidth = 5.5f
        canvas.drawPath(front, paint)
        paint.color = 0x938F999F.toInt()
        paint.strokeWidth = 1.3f
        val glint = canvas.save()
        canvas.translate(-1.25f, -.8f)
        canvas.drawPath(front, paint)
        canvas.restoreToCount(glint)
        paint.style = Paint.Style.FILL
    }

    paint.strokeCap = cap
}
