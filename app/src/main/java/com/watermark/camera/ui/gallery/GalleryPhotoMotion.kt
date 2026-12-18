package com.watermark.camera.ui.gallery

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val LocalGalleryPhotoMotion = staticCompositionLocalOf<GalleryPhotoMotion?> { null }

/** Owns one animation bitmap, shared by the two destinations, never an extra image decode. */
@Composable
fun GalleryPhotoMotionHost(content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val motion = remember(scope) { GalleryPhotoMotion(scope) }
    val duration = WmTheme.motion.long
    val tileCorner = with(LocalDensity.current) { 6.dp.toPx() }
    Box(Modifier.fillMaxSize().onGloballyPositioned {
        val p = it.positionInRoot()
        motion.host = Rect(p.x, p.y, p.x + it.size.width, p.y + it.size.height)
    }) {
        CompositionLocalProvider(LocalGalleryPhotoMotion provides motion) { content() }
        val leg = motion.leg
        if (leg != null && duration > 0) {
            Canvas(Modifier.matchParentSize()) {
                val screen = motion.host
                if (screen != leg.viewport) return@Canvas
                val progress = leg.progress.value
                val photo = leg.frame(progress)
                val destination = photo.rect.translate(-screen.topLeft)
                drawRect(Color.Black.copy(alpha = photo.shade))
                val sample = photo.source
                val sampleLeft = (sample.left * leg.bitmap.width).roundToInt().coerceIn(0, leg.bitmap.width - 1)
                val sampleTop = (sample.top * leg.bitmap.height).roundToInt().coerceIn(0, leg.bitmap.height - 1)
                val srcSize = IntSize(
                    (sample.width * leg.bitmap.width).roundToInt().coerceIn(1, leg.bitmap.width - sampleLeft),
                    (sample.height * leg.bitmap.height).roundToInt().coerceIn(1, leg.bitmap.height - sampleTop),
                )
                val dstSize = IntSize(destination.width.roundToInt().coerceAtLeast(1), destination.height.roundToInt().coerceAtLeast(1))
                val radius = tileCorner * (1f - photo.shade)
                val clip = Path().apply { addRoundRect(RoundRect(destination, CornerRadius(radius))) }
                clipPath(clip) {
                    drawImage(
                        image = leg.bitmap,
                        srcOffset = IntOffset(sampleLeft, sampleTop),
                        srcSize = srcSize,
                        dstOffset = IntOffset(destination.left.roundToInt(), destination.top.roundToInt()),
                        dstSize = dstSize,
                    )
                }
            }
        }
    }
}

internal data class GalleryTileBounds(val rect: Rect, val clipped: Rect, val bitmap: ImageBitmap)

internal class GalleryPhotoMotion(private val scope: CoroutineScope) {
    var host: Rect = Rect.Zero
    var leg: PhotoMotionLeg? by mutableStateOf(null)
        private set
    private var job: Job? = null

    private data class Visit(
        val origin: String,
        val thumbnails: Map<String, Rect>,
        val bitmap: ImageBitmap,
        val viewport: Rect,
        val generation: Long,
    )
    private var visit: Visit? = null
    private var nextGeneration = 0L
    private var entryStarted = false
    val hasGalleryOrigin get() = visit != null
    val closingUri get() = leg?.takeIf { it.to.shade == 0f }?.uri
    private var waitingUri: String? by mutableStateOf(null)
    fun hidesViewer(uri: String): Boolean = waitingUri == uri || leg != null
    fun openingPlaceholder(uri: String): ImageBitmap? = visit?.takeIf { it.origin == uri }?.bitmap

    fun prepare(
        uri: String,
        tiles: Map<String, GalleryTileBounds>,
        visibleKeys: Set<String>,
        enabled: Boolean,
    ) {
        reset()
        if (!enabled || host.width <= 0 || host.height <= 0) return
        // Freeze only the geometry the user could see, do not retain every thumbnail.
        val known = tiles.filter { (key, tile) -> key in visibleKeys && tileIsFullyVisible(tile.rect, tile.clipped) }
        val thumb = known[uri] ?: return
        visit = Visit(uri, known.mapValues { it.value.rect }, thumb.bitmap, host, ++nextGeneration)
        waitingUri = uri
    }

    fun open(uri: String, viewer: Rect, duration: Int): Boolean {
        val view = visit ?: return false
        if (entryStarted || uri != view.origin || viewer.width <= 0 || viewer.height <= 0) return false
        waitingUri = null
        if (viewer != view.viewport || host != view.viewport || duration <= 0) {
            reset()
            return false
        }
        val thumb = view.thumbnails[uri] ?: return false
        entryStarted = true
        val bit = view.bitmap
        animate(PhotoMotionLeg(uri, bit, host, thumbFrame(thumb, bit), fitFrame(viewer, bit), view.generation), duration)
        return true
    }

    fun close(uri: String, image: ImageBitmap?, viewer: Rect, atFit: Boolean, duration: Int): Boolean {
        val view = visit
        val entering = leg
        visit = null
        entryStarted = false
        waitingUri = null
        // If target is not an exact known, entirely visible tile, do not fly to a substitute.
        if (view == null || duration <= 0 || !atFit || viewer != view.viewport || host != view.viewport) {
            reset()
            return false
        }
        val thumb = view.thumbnails[uri] ?: run { reset(); return false }
        val continuation = entering?.takeIf { it.uri == uri && it.generation == view.generation }
        val bitmap = continuation?.bitmap ?: image ?: view.bitmap.takeIf { view.origin == uri }
        if (bitmap == null) {
            reset()
            return false
        }
        val travelled = continuation?.progress?.value ?: 1f
        if (travelled <= 0.001f) {
            reset()
            return false
        }
        val start = continuation?.frame(travelled) ?: fitFrame(viewer, bitmap)
        val time = (duration * travelled.coerceAtLeast(.18f)).roundToInt().coerceAtLeast(1)
        animate(PhotoMotionLeg(uri, bitmap, host, start, thumbFrame(thumb, bitmap), view.generation), time)
        return true
    }

    /** A refreshed/remounted grid must agree with the frozen target before it is drawn over. */
    fun validateClosingTile(uri: String, actual: Rect) {
        val current = leg ?: return
        if (current.to.shade == 0f && current.uri == uri &&
            !tileIsFullyVisible(current.to.rect, actual)
        ) reset()
    }

    fun reset() {
        visit = null
        entryStarted = false
        waitingUri = null
        job?.cancel()
        leg = null
    }

    private fun animate(next: PhotoMotionLeg, duration: Int) {
        leg = next
        job?.cancel()
        job = scope.launch {
            try {
                next.progress.animateTo(1f, tween(duration, easing = FastOutSlowInEasing))
            } finally {
                if (leg === next) leg = null
            }
        }
    }
}

internal data class PhotoMotionFrame(val rect: Rect, val source: Rect, val shade: Float)
internal data class PhotoMotionLeg(
    val uri: String,
    val bitmap: ImageBitmap,
    val viewport: Rect,
    val from: PhotoMotionFrame,
    val to: PhotoMotionFrame,
    val generation: Long,
) {
    val progress = Animatable(0f)

    fun frame(fraction: Float): PhotoMotionFrame {
        val source = lerpPhotoRect(from.source, to.source, fraction)
        val linear = lerpPhotoRect(from.rect, to.rect, fraction)
        // Keep the cropped region physically proportionate at every intermediate frame.
        val aspect = source.width * bitmap.width / (source.height * bitmap.height)
        val halfHeight = linear.width / (2 * aspect)
        val rect = Rect(linear.left, linear.center.y - halfHeight, linear.right, linear.center.y + halfHeight)
        return PhotoMotionFrame(rect, source, from.shade + (to.shade - from.shade) * fraction)
    }
}

internal fun tileIsFullyVisible(full: Rect, clipped: Rect): Boolean =
    full.width > 1f && full.height > 1f &&
        abs(full.left - clipped.left) < 1f && abs(full.top - clipped.top) < 1f &&
        abs(full.right - clipped.right) < 1f && abs(full.bottom - clipped.bottom) < 1f

internal fun fitPhotoRect(viewer: Rect, imageWidth: Int, imageHeight: Int): Rect {
    val scale = minOf(viewer.width / imageWidth, viewer.height / imageHeight)
    val w = imageWidth * scale
    val h = imageHeight * scale
    return Rect(viewer.center.x - w / 2, viewer.center.y - h / 2, viewer.center.x + w / 2, viewer.center.y + h / 2)
}

internal fun cropPhotoSource(rect: Rect, imageWidth: Int, imageHeight: Int): Rect {
    val displayAspect = rect.width / rect.height
    val imageAspect = imageWidth.toFloat() / imageHeight
    val w = minOf(1f, displayAspect / imageAspect)
    val h = minOf(1f, imageAspect / displayAspect)
    return Rect((1f - w) / 2, (1f - h) / 2, (1f + w) / 2, (1f + h) / 2)
}

private fun fitFrame(viewer: Rect, image: ImageBitmap) =
    PhotoMotionFrame(fitPhotoRect(viewer, image.width, image.height), Rect(0f, 0f, 1f, 1f), 1f)

private fun thumbFrame(thumb: Rect, image: ImageBitmap) =
    PhotoMotionFrame(thumb, cropPhotoSource(thumb, image.width, image.height), 0f)

private fun lerpPhotoRect(a: Rect, b: Rect, t: Float) = Rect(
    a.left + (b.left - a.left) * t,
    a.top + (b.top - a.top) * t,
    a.right + (b.right - a.right) * t,
    a.bottom + (b.bottom - a.bottom) * t,
)
