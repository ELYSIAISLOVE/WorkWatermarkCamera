package com.watermark.camera.ui.viewer

import android.content.Intent
import com.watermark.camera.ui.design.motion.rememberWmBackMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.R
import com.watermark.camera.util.Motion
import com.watermark.camera.ui.common.DeleteFeedback
import com.watermark.camera.ui.common.rememberDeleteRequest
import com.watermark.camera.ui.common.FeedbackHost
import com.watermark.camera.ui.common.rememberFeedbackState
import com.watermark.camera.ui.common.rememberPhotoFull
import com.watermark.camera.ui.design.components.WmIconButton
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.gallery.LocalGalleryPhotoMotion
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * P-03 查看器（docs/16 §4）。
 *
 * 画面恒深色、单击切换信息层；校验结果用文字明示来源与结论，
 * 不使用「司法认可 / 不可篡改」一类表述。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun PhotoViewerScreen(
    onBack: () -> Unit,
    onDeleted: (String) -> Unit,
    onOpenMarkup: (String) -> Unit = {},
    viewModel: PhotoViewerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()
    val deletion = key(state.uri) { rememberDeleteRequest() }
    val interaction = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    var shareOptions by remember(state.uri) { mutableStateOf(false) }
    var verificationDetails by remember(state.uri) { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }

    fun share(removeMetadata: Boolean) {
        val file = viewModel.sharePath(state.uri)?.let(::File)
        if (file == null || !file.isFile) {
            feedback.error("找不到照片文件")
            return
        }
        shareOptions = false
        sharing = true
        scope.launch {
            try {
                val outgoing = if (removeMetadata) withContext(Dispatchers.IO) {
                    createLocationPrivateCopy(context.cacheDir, file)
                } else file
                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", outgoing)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newUri(context.contentResolver, "照片", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "分享照片"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                feedback.error(if (removeMetadata) "无法制作隐私副本，未分享原件" else "照片无法分享")
            } finally {
                sharing = false
            }
        }
    }

    if (shareOptions) {
        AlertDialog(
            onDismissRequest = { shareOptions = false },
            title = { Text("分享照片") },
            text = { Text("隐私副本移除文件里的定位和校验信息。照片上已经印出来的地址仍然可见，原照片不改。") },
            confirmButton = { TextButton(onClick = { share(true) }) { Text("分享隐私副本") } },
            dismissButton = { TextButton(onClick = { share(false) }) { Text("分享原照片") } },
        )
    }

    if (verificationDetails) {
        val ui = state.verification
        AlertDialog(
            onDismissRequest = { verificationDetails = false },
            title = { Text(verificationLabel(ui)) },
            text = { Text(when (ui) {
                is VerificationUi.Authentic -> when (state.metadata?.timeSource) {
                    "NETWORK" -> "${ui.detail}。拍摄时间来自联网校准。"
                    "OFFLINE_ANCHORED" -> "${ui.detail}。拍摄时间沿用本次开机时已校准的时钟。"
                    "DEVICE" -> "${ui.detail}。拍摄时间来自设备时钟，未经校准。"
                    else -> "${ui.detail}。这不代表已核实拍摄时间的来源。"
                }
                is VerificationUi.Tampered -> ui.reason
                is VerificationUi.Failed -> ui.reason
                VerificationUi.Unverified -> "此照片没有自验码。"
                VerificationUi.Checking -> "正在校验照片自验码。"
            }) },
            confirmButton = { TextButton(onClick = { verificationDetails = false }) { Text("关闭") } },
            dismissButton = if (ui is VerificationUi.Failed) {
                { TextButton(onClick = { viewModel.verify(state.uri) }) { Text("重试") } }
            } else null,
        )
    }

    val photoMotionOnDeletion = LocalGalleryPhotoMotion.current
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        viewModel.load()
    }
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is PhotoViewerUiEvent.Deleted -> {
                    photoMotionOnDeletion?.reset()
                    onDeleted(event.uri)
                }
                is PhotoViewerUiEvent.Message ->
                    if (event.isError) feedback.error(event.text) else feedback.show(event.text)
            }
        }
    }

    var scale by remember(state.uri) { mutableFloatStateOf(1f) }
    var panX by remember(state.uri) { mutableFloatStateOf(0f) }
    var panY by remember(state.uri) { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf<ViewerFrame?>(null) }
    var outgoing by remember { mutableStateOf<ViewerFrame?>(null) }
    val pageProgress = remember { Animatable(1f) }
    val mediumDuration = Motion.duration(context, R.integer.motion_medium).toInt()
    val shortDuration = Motion.duration(context, R.integer.motion_short).toInt()
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var peek by remember { mutableStateOf<ViewerPeek?>(null) }
    var peekImage by remember(peek) { mutableStateOf<ImageBitmap?>(null) }
    var committedFrom by remember { mutableStateOf<String?>(null) }
    var returnJob by remember { mutableStateOf<Job?>(null) }
    val animating = outgoing != null
    val photoReady = shown?.uri == state.uri && !state.isLoading && !state.missing
    val photoMotion = LocalGalleryPhotoMotion.current
    val photoMotionDuration = WmTheme.motion.long
    var photoViewport by remember { mutableStateOf(Rect.Zero) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(photoViewport, state.uri, photoMotionDuration) {
        photoMotion?.open(state.uri, photoViewport, photoMotionDuration)
    }
    fun navigateBack() {
        if (leaving) return
        leaving = true
        photoMotion?.close(
            uri = state.uri,
            image = shown?.takeIf { photoReady }?.image,
            viewer = photoViewport,
            atFit = scale <= 1.001f && !animating && dragFraction == 0f && !state.missing && !state.isDeleting,
            duration = photoMotionDuration,
        )
        onBack()
    }
    val backMotion = rememberWmBackMotion(
        enabled = !shareOptions && !verificationDetails && deletion.count == 0,
        preview = !leaving && !state.isDeleting && !animating && dragFraction == 0f,
        onBack = { if (!state.isDeleting) navigateBack() },
    )
    val allowFlip = !leaving && photoMotion?.hidesViewer(state.uri) != true && !animating && committedFrom == null && returnJob == null && !state.isLoading &&
        (shown == null || shown?.uri == state.uri) && scale <= 1.001f && !state.isDeleting &&
        deletion.count == 0 && !sharing && !shareOptions && !verificationDetails

    fun clearDrag() {
        dragFraction = 0f
        peek = null
    }

    fun returnDrag() {
        val duration = viewerRemainingDuration(shortDuration, abs(dragFraction))
        if (duration == 0) {
            clearDrag()
            return
        }
        returnJob = scope.launch {
            try {
                Animatable(dragFraction).animateTo(0f, tween(duration, easing = FastOutSlowInEasing)) {
                    dragFraction = value
                }
            } finally {
                clearDrag()
                returnJob = null
            }
        }
    }

    LaunchedEffect(peek) {
        val request = peek ?: return@LaunchedEffect
        peekImage = viewModel.peekThumbnail(request.uri, request.step)?.asImageBitmap()
    }

    val updateDrag by rememberUpdatedState<(String, Float) -> Unit> { uri, fraction ->
        dragFraction = fraction
        val direction = when {
            fraction < 0f -> 1
            fraction > 0f -> -1
            else -> 0
        }
        peek = if (direction == 0) null else ViewerPeek(uri, direction)
    }
    val releaseDrag by rememberUpdatedState<(String, Int?) -> Unit> { uri, step ->
        if (step != null && viewModel.move(uri, step)) {
            committedFrom = uri
        } else returnDrag()
    }
    val cancelDrag by rememberUpdatedState<() -> Unit> {
        if (committedFrom == null && returnJob == null) clearDrag()
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(backMotion)
            .semantics {
                if (allowFlip) customActions = buildList {
                    if (state.hasPrevious) add(CustomAccessibilityAction("上一张照片") {
                        viewModel.move(state.uri, -1)
                    })
                    if (state.hasNext) add(CustomAccessibilityAction("下一张照片") {
                        viewModel.move(state.uri, 1)
                    })
                }
            }
            .then(
                if (allowFlip && (state.hasPrevious || state.hasNext)) {
                    Modifier.photoPageSwipe(
                        state.uri, state.hasPrevious, state.hasNext,
                        onDrag = { uri, fraction -> updateDrag(uri, fraction) },
                        onRelease = { uri, step -> releaseDrag(uri, step) },
                        onCancel = { cancelDrag() },
                    )
                } else Modifier,
            )
            .graphicsLayer { alpha = if (photoMotion?.hidesViewer(state.uri) == true) 0f else 1f }
            .background(Color.Black)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = viewModel::toggleChrome,
            )
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().clipToBounds().onGloballyPositioned {
                val p = it.positionInRoot()
                photoViewport = Rect(p.x, p.y, p.x + it.size.width, p.y + it.size.height)
            },
            contentAlignment = Alignment.Center,
        ) {
            val sampleScale = if (scale > 1.2f) 1.65f else 1f
            // Do not display the prior produceState bitmap under the newly selected URI.
            val decoded = key(state.uri, state.filePath) {
                rememberPhotoFull(
                    path = state.filePath,
                    width = maxWidth * sampleScale,
                    height = maxHeight * sampleScale,
                )
            }
            val bitmap = decoded.bitmap
            LaunchedEffect(state.uri, bitmap, decoded.finished, state.isLoading, state.pageStep, mediumDuration) {
                if (state.isLoading || !decoded.finished) return@LaunchedEffect
                if (bitmap == null) {
                    shown = null
                    committedFrom = null
                    clearDrag()
                    return@LaunchedEffect
                }
                val previous = shown
                val step = state.pageStep
                val isHeldPage = previous != null && previous.uri == committedFrom && previous.uri != state.uri
                val start = if (isHeldPage) (-dragFraction * step).coerceIn(0f, 1f) else 0f
                val remaining = viewerRemainingDuration(mediumDuration, 1f - start)
                val animate = previous != null && previous.uri != state.uri && step != 0 && remaining > 0
                pageProgress.snapTo(if (animate) start else 1f)
                val next = ViewerFrame(state.uri, bitmap.asImageBitmap(), step)
                outgoing = if (animate) previous else null
                shown = next
                committedFrom = null
                clearDrag()
                if (animate) {
                    try {
                        pageProgress.animateTo(1f, tween(remaining, easing = FastOutSlowInEasing))
                    } finally {
                        outgoing = null
                    }
                }
            }

            val frame = shown
            if (frame != null) {
                val hint = peek
                val hintImage = peekImage
                if (hint?.uri == frame.uri && hintImage != null && !animating) {
                    Image(
                        bitmap = hintImage,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            translationX = size.width * (hint.step + dragFraction)
                        },
                    )
                }
                val bitmapAspect = frame.image.width.toFloat() / frame.image.height
                val transform = rememberTransformableState { zoomChange, panChange, _ ->
                    val next = (scale * zoomChange).coerceIn(1f, 5f)
                    val screenW = constraints.maxWidth.toFloat()
                    val screenH = constraints.maxHeight.toFloat()
                    val displayW = minOf(screenW, screenH * bitmapAspect)
                    val displayH = displayW / bitmapAspect
                    val x = ((displayW * next - screenW) / 2f).coerceAtLeast(0f)
                    val y = ((displayH * next - screenH) / 2f).coerceAtLeast(0f)
                    panX = (panX + panChange.x).coerceIn(-x, x)
                    panY = (panY + panChange.y).coerceIn(-y, y)
                    scale = next
                }
                outgoing?.let { previous ->
                    Image(
                        bitmap = previous.image,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            translationX = viewerPageOffset(size.width, frame.step, pageProgress.value, incoming = false)
                        },
                    )
                }
                Image(
                    bitmap = frame.image,
                    contentDescription = if (photoReady) state.fileName.ifEmpty { "照片" } else null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (photoReady && !animating) {
                            Modifier.transformable(transform, canPan = { scale > 1.001f })
                        } else Modifier)
                        .graphicsLayer {
                            if (animating) {
                                translationX = viewerPageOffset(size.width, frame.step, pageProgress.value, incoming = true)
                            } else {
                                scaleX = scale
                                scaleY = scale
                                translationX = panX + size.width * dragFraction
                                translationY = panY
                            }
                        },
                )
            }
            when {
                (state.isLoading || !decoded.finished) && !photoReady -> {
                    val placeholder = photoMotion?.openingPlaceholder(state.uri)?.takeIf { frame == null }
                    if (placeholder != null) {
                        Image(bitmap = placeholder, contentDescription = null,
                            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    } else CircularProgressIndicator()
                }
                decoded.finished && bitmap == null && !state.isLoading -> Text("照片已移除或暂时无法读取", color = Color.White)
            }
        }

        if (state.chromeVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = WmSpace.x1, vertical = WmSpace.x1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WmIconButton(
                    icon = painterResource(R.drawable.ic_ui_back),
                    contentDescription = "返回",
                    onClick = ::navigateBack,
                    tint = Color.White,
                )
                Spacer(Modifier.weight(1f))
                if (photoReady && !animating) VerificationBadge(
                    ui = state.verification,
                    onDetails = { verificationDetails = true },
                )
                WmIconButton(
                    icon = painterResource(R.drawable.ic_ui_edit),
                    contentDescription = "标注照片",
                    enabled = photoReady && !animating && !state.isDeleting && deletion.count == 0 && !sharing,
                    onClick = { viewModel.sharePath(state.uri)?.let {
                        photoMotion?.reset()
                        onOpenMarkup(state.uri)
                    } },
                    tint = Color.White,
                )
                WmIconButton(
                    icon = painterResource(R.drawable.ic_ui_share),
                    contentDescription = "分享",
                    enabled = photoReady && !animating && !state.isDeleting && deletion.count == 0 && !sharing,
                    onClick = { shareOptions = true },
                    tint = Color.White,
                )
                WmIconButton(
                    icon = painterResource(R.drawable.ic_ui_delete),
                    contentDescription = "删除",
                    enabled = photoReady && !animating && !state.isDeleting && deletion.count == 0 && !sharing,
                    onClick = { deletion.start(1) },
                    tint = Color.White,
                )
            }

            if (photoReady) Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .heightIn(max = maxHeight * .42f)
                    .verticalScroll(key(state.uri) { rememberScrollState() })
                    .padding(horizontal = WmSpace.x3, vertical = WmSpace.x3),
                verticalArrangement = Arrangement.spacedBy(WmSpace.x2),
            ) {
                Text(
                    text = state.fileName.ifEmpty { "照片" },
                    style = WmTypography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                )
                if (state.timestamp > 0L) {
                    Text(
                        text = formatTime(state.timestamp),
                        style = WmTypography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(WmSpace.x3),
                    verticalArrangement = Arrangement.spacedBy(WmSpace.x1),
                ) {
                    if (state.width > 0 && state.height > 0) {
                        Text(
                            text = "${state.width} × ${state.height}",
                            style = WmTypography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                    val lat = state.latitude
                    val lon = state.longitude
                    if (lat != null && lon != null) {
                        Text(
                            text = String.format(Locale.US, "%.5f, %.5f", lat, lon),
                            style = WmTypography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }
            }
        }

        if (deletion.count > 0) {
            DeleteFeedback(
                request = deletion,
                onDelete = { viewModel.delete(state.uri) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(bottom = minOf(maxHeight * .35f, 120.dp)),
            )
        } else {
            FeedbackHost(
                state = feedback,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(bottom = minOf(maxHeight * .35f, 120.dp)),
            )
        }
    }
}

private data class ViewerPeek(val uri: String, val step: Int)
private data class ViewerFrame(val uri: String, val image: ImageBitmap, val step: Int)

private fun verificationLabel(ui: VerificationUi): String = when (ui) {
    VerificationUi.Checking -> "验真进行中"
    VerificationUi.Unverified -> "未验真：无自验码"
    is VerificationUi.Authentic -> "自验码校验通过"
    is VerificationUi.Tampered -> "验真不通过"
    is VerificationUi.Failed -> "验真未完成"
}

@Composable
private fun VerificationBadge(ui: VerificationUi, onDetails: () -> Unit) {
    val (resource, tint) = when (ui) {
        is VerificationUi.Authentic -> R.drawable.ic_ui_check_circle to Color(0xFF6EE7A8)
        is VerificationUi.Tampered -> R.drawable.ic_ui_warning to Color(0xFFFF9A9A)
        is VerificationUi.Failed -> R.drawable.ic_ui_warning to Color(0xFFFFCF82)
        VerificationUi.Unverified, VerificationUi.Checking -> R.drawable.ic_ui_verify to Color.White.copy(alpha = 0.62f)
    }
    WmIconButton(
        icon = painterResource(resource),
        contentDescription = verificationLabel(ui),
        onClick = onDetails,
        tint = tint,
    )
}

// A vertical gesture, an existing zoom, or a second finger does not turn the page.
private fun Modifier.photoPageSwipe(
    uri: String,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onDrag: (String, Float) -> Unit,
    onRelease: (String, Int?) -> Unit,
    onCancel: () -> Unit,
): Modifier = pointerInput(uri, hasPrevious, hasNext) {
    val slop = viewConfiguration.touchSlop
    val flingDistance = 20.dp.toPx().coerceAtLeast(slop * 1.4f)
    val flingSpeed = 720.dp.toPx()
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false)
        val velocity = VelocityTracker().apply { addPosition(first.uptimeMillis, first.position) }
        var dx = 0f
        var dy = 0f
        var tracking = false
        var released = false
        try {
            while (true) {
                val event = awaitPointerEvent()
                val lead = event.changes.firstOrNull { it.id == first.id } ?: break
                if (event.changes.count { it.pressed || it.previousPressed } > 1 || lead.isConsumed) break
                val delta = lead.positionChange()
                dx += delta.x
                dy += delta.y
                velocity.addPosition(lead.uptimeMillis, lead.position)
                val width = size.width.toFloat()
                if (!lead.pressed) {
                    if (tracking) {
                        val terminal = velocity.calculateVelocity()
                        val threshold = maxOf(48.dp.toPx(), width * .17f, slop * 2)
                        val direction = viewerReleaseDirection(dx, dy, terminal.x, terminal.y,
                            threshold, flingDistance, flingSpeed, hasPrevious, hasNext)
                        lead.consume()
                        onDrag(uri, viewerDragFraction(dx, width, hasPrevious, hasNext))
                        released = true
                        onRelease(uri, direction)
                    }
                    break
                }
                if (!tracking && (abs(dx) > slop || abs(dy) > slop)) {
                    val validDirection = (dx < 0 && hasNext) || (dx > 0 && hasPrevious)
                    if (!validDirection || abs(dx) <= abs(dy) * VIEWER_HORIZONTAL_DOMINANCE) break
                    tracking = true
                }
                if (tracking) {
                    lead.consume()
                    onDrag(uri, viewerDragFraction(dx, width, hasPrevious, hasNext))
                }
            }
        } finally {
            if (tracking && !released) onCancel()
        }
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0L) return "时间未知"
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
    return format.format(Date(ms))
}
