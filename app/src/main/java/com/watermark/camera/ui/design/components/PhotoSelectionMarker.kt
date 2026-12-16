package com.watermark.camera.ui.design.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/** Keep selection colors separate; tinting a filled two-color asset makes the tick invisible. */
internal fun DrawScope.drawPhotoSelectionMarker(center: Offset, radius: Float, checked: Boolean) {
    if (radius <= 0f) return
    drawCircle(if (checked) Color(0xFF195EA4) else Color(0x66000000), radius, center)
    drawCircle(Color.White, radius * .93f, center, style = Stroke(radius * .135f))
    if (checked) {
        val elbow = center + Offset(-radius * .12f, radius * .34f)
        drawLine(Color.White, center + Offset(-radius * .48f, 0f), elbow, radius * .18f, StrokeCap.Round)
        drawLine(Color.White, elbow, center + Offset(radius * .52f, -radius * .38f), radius * .18f, StrokeCap.Round)
    }
}
