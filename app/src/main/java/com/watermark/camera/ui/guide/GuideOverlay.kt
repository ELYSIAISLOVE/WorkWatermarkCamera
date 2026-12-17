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
import androidx.compose.ui.AbsoluteAlignment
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.watermark.camera.R
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmActionButton
import com.watermark.camera.ui.design.components.WmCard
import com.watermark.camera.ui.design.motion.rememberWmMotionSpecs
import com.watermark.camera.ui.design.motion.wmFloatAsState
import com.watermark.camera.ui.navigation.Routes
import kotlin.math.roundToInt

internal interface Coachmark {
    val target: String
    val title: String
    val tip: String
    val progressLabel: String
    val isLast: Boolean
}

internal enum class GuideStep(
    val route: String,
    override val target: String,
    override val title: String,
    override val tip: String,
) : Coachmark {
    CAPTURE(Routes.CAMERA, "快门", "第一张工作照", "平时点快门保存工作照。本次点亮框继续，不会拍照。轻点倍率可切换，按住拖动可微调。"),
    WATERMARK(Routes.CAMERA, "水印", "水印样式与内容", "从这里换样式、调大小和透明度，也能填写项目和备注。取景时可直接拖动水印。"),
    GALLERY(Routes.CAMERA, "相册", "打开相册", "从缩略图进入相册。打开照片后左右滑动可切换，点击盾牌可查看验真。"),
    COLLAGE(Routes.GALLERY, "拼图", "选图、拼图与分享", "长按照片进入多选，再点这里拼图。编辑时可拖动排序、换表头。分享可选隐私副本，印在图上的地址仍会保留。");

    override val progressLabel: String get() = "快速上手 · ${ordinal + 1}/${entries.size}"
    override val isLast: Boolean get() = next() == null

    fun next(): GuideStep? = entries.getOrNull(ordinal + 1)
}

private data class GuideAnchor(val step: Coachmark, val update: (Rect) -> Unit)
private val LocalGuideAnchor = compositionLocalOf<GuideAnchor?> { null }

private fun LayoutCoordinates.guideBounds(): Rect =
    Rect(positionInRoot(), Size(size.width.toFloat(), size.height.toFloat()))

/** The same node that draws the real control supplies its current bounds. */
@Composable
internal fun Modifier.guideTarget(step: Coachmark): Modifier {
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
    step: Coachmark?,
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
private fun GuideOverlay(step: Coachmark, target: Rect?, geometry: GuideGeometry, onNext: () -> Unit, onSkip: () -> Unit) {
    val density = LocalDensity.current
    val accent = WmTheme.colors.primary
    val advance by rememberUpdatedState(onNext)
    val motion = rememberWmMotionSpecs()
    var shown by remember { mutableStateOf(motion.short <= 0) }
    val dim by wmFloatAsState(if (shown) 0.66f else 0f, motion.short, "guide scrim")
    LaunchedEffect(Unit) { shown = true }
    BackHandler(onBack = onSkip)
    Box(Modifier.fillMaxSize()) {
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
            if (hole == null) drawRect(Color.Black.copy(alpha = dim))
            else {
                clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) {
                    drawRect(Color.Black.copy(alpha = dim))
                }
                drawRoundRect(accent, hole.topLeft, hole.size, CornerRadius(10.dp.toPx()), style = Stroke(2.dp.toPx()))
            }
        }
        val safe = WindowInsets.safeDrawing
        val direction = LocalLayoutDirection.current
        BoxWithConstraints(Modifier.matchParentSize().windowInsetsPadding(safe).padding(10.dp)) {
            val area = target?.let {
                with(density) {
                    val x = safe.getLeft(this, direction).toDp().value + 10f
                    val y = safe.getTop(this).toDp().value + 10f
                    GuideArea(it.left.toDp().value - x, it.top.toDp().value - y,
                        it.right.toDp().value - x, it.bottom.toDp().value - y)
                }
            }
            val layout = guideTipLayout(maxWidth.value, maxHeight.value, area)
            val align = when (layout.side) {
                GuideTipSide.Above -> Alignment.TopCenter
                GuideTipSide.Below -> Alignment.BottomCenter
                GuideTipSide.Left -> AbsoluteAlignment.CenterLeft
                GuideTipSide.Right -> AbsoluteAlignment.CenterRight
            }
            WmCard(
                modifier = Modifier.align(align).widthIn(max = layout.width.dp)
                    .fillMaxWidth().heightIn(max = layout.height.dp),
                padding = PaddingValues(12.dp),
            ) {
                key(step) {
                    val stackActions = layout.width < 220f && density.fontScale > 1.3f
                    val footerHeight = if (stackActions) 96f else 48f
                    val bodyHeight = (layout.height - footerHeight - 24f).coerceAtLeast(0f)
                    val label = if (step.isLast) "完成" else "下一步"
                    // Actions are measured first, never pushed off a short viewport by body text.
                    if (stackActions) {
                        WmActionButton(label, R.drawable.ic_ui_chevron_right, onNext, modifier = Modifier.fillMaxWidth())
                        WmActionButton("跳过", R.drawable.ic_ui_close, onSkip, modifier = Modifier.fillMaxWidth())
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            WmActionButton(label, R.drawable.ic_ui_chevron_right, onNext, modifier = Modifier.weight(1f))
                            WmActionButton("跳过", R.drawable.ic_ui_close, onSkip, modifier = Modifier.weight(1f))
                        }
                    }
                    if (bodyHeight > 0f) Column(
                        modifier = Modifier.heightIn(max = bodyHeight.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(step.progressLabel,
                            color = WmTheme.colors.primaryText, style = MaterialTheme.typography.labelLarge)
                        Text(step.title, style = MaterialTheme.typography.titleMedium,
                            color = WmTheme.colors.onSurface, modifier = Modifier.semantics { heading() })
                        Text(step.tip, style = MaterialTheme.typography.bodyMedium, color = WmTheme.colors.onSurface)
                    }
                }
            }
        }
        if (target != null) {
            Box(Modifier
                .absoluteOffset { IntOffset(target.left.roundToInt(), target.top.roundToInt()) }
                .size(with(density) { target.width.toDp() }, with(density) { target.height.toDp() })
                .clickable(role = Role.Button, onClickLabel = "继续指引", onClick = onNext)
                .semantics { contentDescription = "指引：${step.target}" })
        }
    }
}
