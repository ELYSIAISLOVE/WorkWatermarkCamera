package com.watermark.camera.ui.design.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/** Keep selection colors separate; tinting a filled two-color asset makes the tick invisible. */
internal fun DrawScope.drawPhotoSelectionMarker(
    center: Offset,
    radius: Float,
    checked: Boolean,
    progress: Float = if (checked) 1f else 0f,
) {
    if (radius <= 0f) return
    val p = progress.coerceIn(0f, 1f)
    drawCircle(lerp(Color(0x66000000), Color(0xFF195EA4), p), radius, center)
    drawCircle(Color.White, radius * .93f, center, style = Stroke(radius * .135f))
    if (p <= .15f) return
    val start = center + Offset(-radius * .48f, 0f)
    val elbow = center + Offset(-radius * .12f, radius * .34f)
    val tip = center + Offset(radius * .52f, -radius * .38f)
    val tick = (p - .15f) / .85f
    val first = (tick / .36f).coerceIn(0f, 1f)
    drawLine(Color.White, start, start + (elbow - start) * first, radius * .18f, StrokeCap.Round)
    val second = ((tick - .36f) / .64f).coerceIn(0f, 1f)
    if (second > 0f) drawLine(Color.White, elbow, elbow + (tip - elbow) * second, radius * .18f, StrokeCap.Round)
}
