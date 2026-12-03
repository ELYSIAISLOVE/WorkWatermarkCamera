package com.watermark.camera.ui.watermark

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.watermark.camera.R
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.watermark.WatermarkRenderer
import com.watermark.camera.util.OrientationHelper

/**
 * 水印真实预览（规范 §5.1）。
 *
 * 直接复用成片用的 [WatermarkRenderer]，面板里改任何参数，预览与成片一致。
 */
class WatermarkPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var config: WatermarkConfig = WatermarkConfig()
        set(value) {
            field = value
            invalidate()
        }

    var locationText: String = ""
        set(value) {
            field = value
            invalidate()
        }

    var timeBadge: String = ""
        set(value) {
            field = value
            invalidate()
        }

    var timeMs: Long = System.currentTimeMillis()
        set(value) {
            field = value
            invalidate()
        }

    /** 模板卡片里希望一直显示占位提示时置 true。 */
    var previewPlaceholders: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val renderer = WatermarkRenderer()
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        backgroundPaint.shader = LinearGradient(
            0f, 0f, 0f, 1000f,
            ContextCompat.getColor(context, R.color.watermark_preview_start),
            ContextCompat.getColor(context, R.color.watermark_preview_end),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)
        renderer.draw(
            canvas = canvas,
            areaWidth = width.toFloat(),
            areaHeight = height.toFloat(),
            config = config.copy(showLocation = true),
            locationText = locationText,
            deviceOrientation = OrientationHelper.DeviceOrientation.PORTRAIT,
            timeMs = timeMs,
            timeBadge = timeBadge,
            previewMode = previewPlaceholders
        )
    }
}