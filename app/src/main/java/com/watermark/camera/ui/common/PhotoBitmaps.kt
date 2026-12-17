package com.watermark.camera.ui.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.watermark.camera.util.Logger
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 相册缩略图 / 查看器大图的按需解码器。
 *
 * 只做两件事：按目标尺寸做 inSampleSize 降采样、结果进内存 LRU。
 * 不引入图片库：重写期不加依赖（docs/16 §2.2 工具链不动）。
 */
object PhotoBitmaps {

    private const val TAG = "PhotoBitmaps"
    private const val CACHE_BYTES = 24 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** 正在解码的 key：避免同一格在同一帧内重复起任务。 */
    private val inFlight = mutableSetOf<String>()

    fun cached(key: String): Bitmap? = cache.get(key)

    suspend fun load(path: String?, reqWidthPx: Int, reqHeightPx: Int): Bitmap? {
        if (path.isNullOrEmpty()) return null
        val key = "$path@${reqWidthPx}x$reqHeightPx"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(key) ?: decode(path, reqWidthPx, reqHeightPx)?.also { bitmap ->
                cache.put(key, bitmap)
            }
        }
    }

    private fun decode(path: String, reqWidthPx: Int, reqHeightPx: Int): Bitmap? {
        return try {
            val file = File(path)
            if (!file.exists()) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            val target = minOf(reqWidthPx, reqHeightPx).coerceAtLeast(1)
            while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) {
                sample *= 2
            }

            // Bound decoded area as well as the short edge (long collages can be unusually tall).
            while (bounds.outWidth.toLong() * bounds.outHeight / (sample.toLong() * sample) > 6_000_000L) {
                sample *= 2
            }

            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(path, options)
        } catch (error: Exception) {
            Logger.w(TAG, "decode failed: $path", error)
            null
        } catch (error: OutOfMemoryError) {
            Logger.w(TAG, "decode OOM: $path")
            cache.evictAll()
            null
        }
    }

    fun clear() {
        cache.evictAll()
        inFlight.clear()
    }
}

/**
 * 读取一张已保存照片的缩略图；尺寸变化时会重新解码。
 *
 * @param path 文件绝对路径（MediaStore uri 无法直接解码，统一走 filePath）
 */
@Composable
fun rememberPhotoThumbnail(
    path: String?,
    width: Dp = 110.dp,
    height: Dp = 110.dp,
): Bitmap? {
    val density = LocalDensity.current
    val widthPx = remember(width, density) { with(density) { width.roundToPx() } }
    val heightPx = remember(height, density) { with(density) { height.roundToPx() } }
    val cached = remember(path, widthPx, heightPx) {
        path?.let { PhotoBitmaps.cached("$it@${widthPx}x$heightPx") }
    }
    var bitmap by remember(path, widthPx, heightPx) { mutableStateOf(cached) }

    androidx.compose.runtime.LaunchedEffect(path, widthPx, heightPx) {
        if (path == null) {
            bitmap = null
            return@LaunchedEffect
        }
        if (bitmap == null) {
            bitmap = PhotoBitmaps.load(path, widthPx, heightPx)
        }
    }
    return bitmap
}

/** 查看器大图：区分解码中和解码失败，避免失败时保留上一张。 */
internal data class PhotoFullDecode(val bitmap: Bitmap? = null, val finished: Boolean = false)

@Composable
internal fun rememberPhotoFull(path: String?, width: Dp, height: Dp): PhotoFullDecode {
    val density = LocalDensity.current
    val widthPx = remember(width, density) { with(density) { width.roundToPx() } }
    val heightPx = remember(height, density) { with(density) { height.roundToPx() } }
    val cached = remember(path, widthPx, heightPx) {
        path?.let { PhotoBitmaps.cached("$it@${widthPx}x$heightPx") }
    }
    return androidx.compose.runtime.key(path, widthPx, heightPx) {
        produceState(PhotoFullDecode(cached, cached != null || path == null)) {
            if (!value.finished) value = PhotoFullDecode(PhotoBitmaps.load(path, widthPx, heightPx), true)
        }.value
    }
}
