package com.watermark.camera.ui.camera

import androidx.camera.view.PreviewView
import androidx.core.view.doOnLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.watermark.camera.R
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.watermark.WatermarkOverlayView
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.WmViewfinderColors
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.util.OrientationHelper
import kotlinx.coroutines.delay

/**
 * 取景器（docs/16 §4 P-01）。
 *
 * 三层叠放：CameraX 预览 → 网格/对焦框 → 水印叠层（沿用受保护的 WatermarkOverlayView，
 * 渲染与拖拽逻辑不重写）。取景区恒为深色底，保证白色控件在亮画面下仍可读。
 */
@Composable
fun CameraViewFinder(
    state: CameraUiState,
    gridLines: Boolean,
    deviceOrientation: OrientationHelper.DeviceOrientation,
    onPreviewAttached: (PreviewView) -> Unit,
    onTapFocus: (Float, Float) -> Unit,
    onDragPosition: (Float, Float, WatermarkPosition) -> Unit,
    onCardClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    val focusAlpha = remember { Animatable(0f) }
    val focusScale = remember { Animatable(1.25f) }
    // WmTheme.motion 是 @Composable getter，必须在组合期取好再交给 LaunchedEffect。
    val motion = WmTheme.motion

    // 对焦框：出现即收拢，保持 1.5s 后淡出；时长取 motion 令牌。
    LaunchedEffect(focusPoint) {
        if (focusPoint == null) return@LaunchedEffect
        focusAlpha.snapTo(1f)
        focusScale.snapTo(1.25f)
        focusScale.animateTo(1f, tween(motion.short))
        delay(context.resources.getInteger(R.integer.focus_frame_hold).toLong())
        focusAlpha.animateTo(0f, tween(motion.medium))
        focusPoint = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WmViewfinderColors.viewfinderBg)
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        if (w <= 0f || h <= 0f) return@detectTapGestures
                        focusPoint = offset
                        onTapFocus(
                            (offset.x / w).coerceIn(0f, 1f),
                            (offset.y / h).coerceIn(0f, 1f),
                        )
                    }
                },
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }.also { view -> view.doOnLayout { onPreviewAttached(view) } }
            },
        )

        if (gridLines) GridOverlay()

        focusPoint?.let { point ->
            FocusFrame(center = point, alpha = focusAlpha.value, scale = focusScale.value)
        }

        WatermarkOverlayBridge(
            config = state.config,
            locationText = state.watermarkLocationText,
            timeMs = state.timeMs,
            timeBadge = state.timeBadge,
            deviceOrientation = deviceOrientation,
            onDragPosition = onDragPosition,
            onCardClick = onCardClick,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun GridOverlay() {
    val line = WmViewfinderColors.overlayOn.copy(alpha = 0.28f)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val third = 1f / 3f
        for (i in 1..2) {
            val x = size.width * third * i
            drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            val y = size.height * third * i
            drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
    }
}

@Composable
private fun FocusFrame(center: Offset, alpha: Float, scale: Float) {
    if (alpha <= 0.01f) return
    val color = WmViewfinderColors.focusAccent.copy(alpha = alpha)
    val frame = WmSize.focusFrame
    Canvas(modifier = Modifier.fillMaxSize()) {
        val side = frame.toPx() * scale
        drawRect(
            color = color,
            topLeft = Offset(center.x - side / 2f, center.y - side / 2f),
            size = Size(side, side),
            style = Stroke(width = 2f),
        )
    }
}

/** 水印叠层桥接：只做属性透传，渲染与手势仍在受保护的 View 内完成。 */
@Composable
fun WatermarkOverlayBridge(
    config: WatermarkConfig,
    locationText: String,
    timeMs: Long,
    timeBadge: String,
    deviceOrientation: OrientationHelper.DeviceOrientation,
    onDragPosition: (Float, Float, WatermarkPosition) -> Unit,
    onCardClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WatermarkOverlayView(ctx).apply {
                isClickable = true
                contentDescription = "水印预览，可拖动调整位置"
                this.onCardClick = onCardClick
                this.onDragPosition = { nx, ny, slot -> onDragPosition(nx, ny, slot) }
            }
        },
        update = { view ->
            view.onCardClick = onCardClick
            view.onDragPosition = { nx, ny, slot -> onDragPosition(nx, ny, slot) }
            view.locationText = locationText
            view.timeBadge = timeBadge
            view.timeMs = timeMs
            view.deviceOrientation = deviceOrientation
            view.watermarkConfig = config
        },
    )
}
