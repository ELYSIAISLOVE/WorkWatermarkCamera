package com.watermark.camera.ui.guide

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.watermark.camera.R
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmActionButton
import com.watermark.camera.ui.design.components.WmCard
import com.watermark.camera.ui.navigation.Routes
import kotlin.math.roundToInt

internal enum class GuideStep(val route: String, val target: String, val title: String, val tip: String) {
    CAPTURE(Routes.CAMERA, "快门", "第一张工作照", "平时点快门保存工作照。本次点亮框继续，不会拍照。轻点倍率可切换，按住拖动可微调。"),
    WATERMARK(Routes.CAMERA, "水印", "水印样式与内容", "从这里换样式、调大小和透明度，也能填写项目和备注。取景时可直接拖动水印。"),
    GALLERY(Routes.CAMERA, "相册", "打开相册", "从缩略图进入相册。打开照片后左右滑动可切换，点击盾牌可查看验真。"),
    COLLAGE(Routes.GALLERY, "拼图", "选图、拼图与分享", "长按照片进入多选，再点这里拼图。编辑时可拖动排序、换表头。分享可选隐私副本，印在图上的地址仍会保留。");

    fun next(): GuideStep? = entries.getOrNull(ordinal + 1)
}

private data class GuideAnchor(val step: GuideStep, val update: (Rect) -> Unit)
private val LocalGuideAnchor = compositionLocalOf<GuideAnchor?> { null }

private fun LayoutCoordinates.guideBounds(): Rect =
    Rect(positionInRoot(), Size(size.width.toFloat(), size.height.toFloat()))

/** The same node that draws the real control supplies its current bounds. */
@Composable
internal fun Modifier.guideTarget(step: GuideStep): Modifier {
    val anchor = LocalGuideAnchor.current
    return if (anchor?.step == step) onGloballyPositioned {
        anchor.update(it.guideBounds())
    } else this
}

private class GuideGeometry {
    var host: Rect = Rect.Zero
    var anchor: Rect = Rect.Zero

    fun target(): Rect? {
        val viewport = Rect(Offset.Zero, host.size)
        return anchor.translate(-host.topLeft).intersect(viewport)
            .takeIf { it.width > 0f && it.height > 0f && anchor != Rect.Zero }
    }
}

@Composable
internal fun GuidedContent(
    step: GuideStep?,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    content: @Composable () -> Unit,
) {
    val geometry = remember(step) { GuideGeometry() }
    var target by remember(step) { mutableStateOf<Rect?>(null) }
    val view = LocalView.current
    val publishBounds = {
        // BoxWithConstraints can update in a nested layout snapshot. Read the
        // latest bounds directly for drawing and touch, and update tip layout later.
        view.post {
            target = geometry.target()
        }
    }
    val anchor = if (step != null) GuideAnchor(step) { bounds ->
        geometry.anchor = bounds
        publishBounds()
    } else null
    Box(Modifier.fillMaxSize().onGloballyPositioned {
        if (step != null) {
            geometry.host = it.guideBounds()
            publishBounds()
        }
    }) {
        CompositionLocalProvider(LocalGuideAnchor provides anchor) {
            Box(Modifier.fillMaxSize().then(if (step != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                content()
            }
        }
        if (step != null) GuideOverlay(step, target, geometry, onNext, onSkip)
    }
}

@Composable
private fun GuideOverlay(step: GuideStep, target: Rect?, geometry: GuideGeometry, onNext: () -> Unit, onSkip: () -> Unit) {
    val density = LocalDensity.current
    val accent = WmTheme.colors.primary
    val advance by rememberUpdatedState(onNext)
    BackHandler(onBack = onSkip)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().pointerInput(geometry) {
            // All touch outside the highlighted control is blocked; no underlying
            // photo actions run, even before Compose has updated the tip position.
            awaitEachGesture {
                val down = awaitFirstDown()
                val hit = geometry.target()?.contains(down.position) == true
                down.consume()
                val up = waitForUpOrCancellation()
                if (up != null) {
                    up.consume()
                    if (hit && geometry.target()?.contains(up.position) == true &&
                        (up.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
                        advance()
                    }
                }
            }
        }) {
            val gap = 3.dp.toPx()
            // The measurement may arrive after composition but before drawing.
            val hole = (geometry.target() ?: target)?.inflate(gap)?.intersect(Rect(Offset.Zero, size))
            if (hole == null) drawRect(Color.Black.copy(alpha = 0.66f))
            else {
                clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) {
                    drawRect(Color.Black.copy(alpha = 0.66f))
                }
                drawRoundRect(accent, hole.topLeft, hole.size, CornerRadius(10.dp.toPx()), style = Stroke(2.dp.toPx()))
            }
        }
        val width = maxWidth
        val height = maxHeight
        val targetX = target?.let { with(density) { it.center.x.toDp() } }
        val targetY = target?.let { with(density) { it.center.y.toDp() } }
        val tipPosition = when {
            width >= height * 1.15f && targetX != null && targetX > width * .60f -> Alignment.CenterStart
            width >= height * 1.15f && targetX != null && targetX < width * .40f -> Alignment.CenterEnd
            targetY != null && targetY < height * .45f -> Alignment.BottomCenter
            else -> Alignment.TopCenter
        }
        val side = tipPosition == Alignment.CenterStart || tipPosition == Alignment.CenterEnd
        val room = with(density) {
            when {
                side -> height * .74f
                target == null -> height * .54f
                tipPosition == Alignment.TopCenter -> target.top.toDp() - 14.dp
                else -> height - target.bottom.toDp() - 14.dp
            }.coerceIn(112.dp, height.coerceAtLeast(112.dp))
        }
        WmCard(
            modifier = Modifier.align(tipPosition).safeDrawingPadding().padding(12.dp)
                .widthIn(max = if (side) minOf(350.dp, width * .50f) else 400.dp)
                .fillMaxWidth().heightIn(max = room),
        ) {
            Column {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("快速上手 · ${step.ordinal + 1}/${GuideStep.entries.size}", color = WmTheme.colors.primaryText,
                        style = MaterialTheme.typography.labelLarge)
                    Text(step.title, style = MaterialTheme.typography.titleMedium, color = WmTheme.colors.onSurface)
                    Text(step.tip, style = MaterialTheme.typography.bodyMedium, color = WmTheme.colors.onSurface)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    WmActionButton("跳过", R.drawable.ic_ui_close, onSkip)
                    WmActionButton(if (step.next() == null) "完成" else "下一步", R.drawable.ic_ui_chevron_right, onNext)
                }
            }
        }
        if (target != null) {
            Box(Modifier
                .offset { IntOffset(target.left.roundToInt(), target.top.roundToInt()) }
                .size(with(density) { target.width.toDp() }, with(density) { target.height.toDp() })
                .clickable(role = Role.Button, onClickLabel = "继续指引", onClick = onNext)
                .semantics { contentDescription = "指引：${step.target}" })
        }
    }
}
