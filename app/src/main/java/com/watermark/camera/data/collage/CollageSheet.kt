package com.watermark.camera.data.collage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class SheetResult(
    val bitmap: Bitmap,
    val missing: Set<Int>,
    /** Each slot and fitted image in normalized sheet coordinates, in source order. */
    val slots: List<SheetSlot>,
)

internal suspend fun renderCollageSheet(
    context: Context, sources: List<String>, template: CollageTemplate, frame: CollageFrame,
    heading: CollageHeading, turns: Map<String, Int>, preview: Boolean,
    spacing: Float = 4f, corner: Float = 0f,
): SheetResult {
    require(sources.size in 1..template.maxPhotos) { "当前版式容纳不了所选照片" }
    val missing = linkedSetOf<Int>()
    fun markMissing(index: Int, error: Exception) {
        if (error is CancellationException) throw error
        if (!preview) throw IllegalStateException("第 ${index + 1} 张照片不可读取，请替换或移除", error)
        missing.add(index)
    }
    // Only read source dimensions up front. During drawing, keep one decoded photo
    // at a time so a 27-image grid does not hold 27 bitmaps alongside its output.
    val photos = sources.mapIndexed { index, source ->
        currentCoroutineContext().ensureActive()
        try {
            readCollageDimensions(context, source, turns[source] ?: 0)
        } catch (e: Exception) {
            markMissing(index, e)
            null
        }
    }
    val long = template == CollageTemplate.VerticalLong
    val cols = when (template) { CollageTemplate.VerticalLong -> 1; CollageTemplate.Grid9 -> 3; else -> 2 }
    val width = 1440f
    val pad = if (frame == CollageFrame.PLAIN) 0f else if (frame.isPaperStyle) 52f else 36f
    val gap = spacing.coerceIn(0f, 24f) * 3f
    val date = heading.date.takeIf { it.isNotBlank() }?.let { "汇报日期  $it" }.orEmpty()
    val details = if (frame == CollageFrame.DAILY) {
        listOf(heading.project, heading.note).filter { it.isNotBlank() }
            .joinToString(" · ").takeIf { it.isNotBlank() }?.let(::listOf) ?: emptyList()
    } else listOfNotNull(
        heading.project.takeIf { it.isNotBlank() }?.let { "项目  $it" },
        heading.note.takeIf { it.isNotBlank() }?.let { "备注  $it" },
    )
    val header = when {
        frame == CollageFrame.PLAIN -> 0f
        frame.isPaperStyle -> 234f + details.size * 48f
        else -> 98f + details.size * 52f
    }
    val layout = if (template == CollageTemplate.Dense) {
        denseCollageGeometry(photos, width, pad, gap, header)
    } else collageSheetGeometry(photos, cols, long, width, pad, gap, header,
        adaptGridAspect = template == CollageTemplate.Grid9)
    val total = layout.height + if (frame.isPaperStyle) 76f else 0f
    val pixelBudget = if (preview) 1_500_000f else 7_000_000f
    val scale = minOf(if (preview) .48f else 1f, (if (preview) 2400f else 7000f) / total,
        sqrt(pixelBudget / (width * total)))
    val target = Bitmap.createBitmap((width * scale).roundToInt().coerceAtLeast(1), (total * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(target)
        canvas.scale(scale, scale)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (frame.isPaperStyle) {
            drawPaperCollageFrame(canvas, paint, frame, heading, details, date, width, total, pad, header, sources.size, corner)
        } else if (frame != CollageFrame.PLAIN) {
            // Only the outer background is rounded. No photo rectangle is clipped.
            val radius = corner.coerceIn(0f, 24f) * 2f
            paint.color = if (frame == CollageFrame.FORMAL) 0xFFEDF2EF.toInt() else 0xFFF7F8F4.toInt()
            canvas.drawRoundRect(0f, 0f, width, total, radius, radius, paint)
            val formal = frame == CollageFrame.FORMAL
            if (formal) {
                paint.color = 0xFF183831.toInt()
                canvas.drawRoundRect(0f, 0f, width, pad + 85f, radius, radius, paint)
                canvas.drawRect(0f, pad + 58f, width, pad + 85f, paint)
            }
            val titleColor = if (formal) Color.WHITE else 0xFF1D2A2A.toInt()
            paint.color = titleColor
            paint.textSize = 36f
            paint.typeface = Typeface.DEFAULT
            val dateWidth = paint.measureText(date)
            if (date.isNotEmpty()) canvas.drawText(date, width - pad - dateWidth, pad + 58f, paint)
            paint.textSize = 61f
            paint.typeface = Typeface.DEFAULT_BOLD
            val titleWidth = width - pad * 2f - if (date.isBlank()) 0f else dateWidth + 28f
            canvas.drawText(ellipsize(heading.title.ifBlank { frame.label }, titleWidth, paint), pad, pad + 58f, paint)
            paint.color = 0xFF344746.toInt()
            paint.textSize = 39f
            paint.typeface = Typeface.DEFAULT
            val detailStart = pad + if (formal) 125f else 103f
            details.forEachIndexed { i, line ->
                canvas.drawText(ellipsize(line, width - 2 * pad, paint), pad, detailStart + i * 52f, paint)
            }
        }
        val normalized = if (preview) mutableListOf<SheetSlot>() else null
        sources.forEachIndexed { index, source ->
            currentCoroutineContext().ensureActive()
            val (slot, targetPhoto) = layout.slots[index]
            val photo = if (index in missing) null else try {
                val maxSource = (maxOf(targetPhoto.width, targetPhoto.height) * scale)
                    .roundToInt().coerceIn(128, if (preview) 420 else 1440)
                loadCollagePhoto(context, source, turns[source] ?: 0, maxSource)
            } catch (e: Exception) {
                markMissing(index, e)
                null
            }
            val actualPhoto = if (photo == null) {
                paint.color = 0xFFE5E9E8.toInt()
                canvas.drawRect(slot.left, slot.top, slot.right, slot.bottom, paint)
                paint.color = 0xFF304142.toInt()
                paint.typeface = Typeface.DEFAULT
                paint.textSize = minOf(40f, slot.height / 4f).coerceAtLeast(8f)
                val label = ellipsize("第 ${index + 1} 张照片缺失", slot.width - 36f, paint)
                canvas.drawText(label, slot.left + 18f, slot.top + slot.height / 2, paint)
                slot
            } else try {
                // Subsampled dimensions can round up/down by a pixel on old Android.
                // Fit the actual bitmap again instead of stretching it to compensate.
                val (w, h) = fitDimensions(photo.width.toFloat(), photo.height.toFloat(), targetPhoto.width, targetPhoto.height)
                val x = targetPhoto.left + (targetPhoto.width - w) / 2f
                val y = targetPhoto.top + (targetPhoto.height - h) / 2f
                canvas.drawBitmap(photo, null, RectF(x, y, x + w, y + h), paint)
                CollageRect(x, y, x + w, y + h)
            } finally {
                photo.recycle()
            }
            normalized?.add(SheetSlot(slot.normalized(width, total), actualPhoto.normalized(width, total)))
        }
        return SheetResult(target, missing, normalized.orEmpty())
    } catch (error: Throwable) {
        target.recycle()
        throw error
    }
}

private fun readCollageDimensions(context: Context, value: String, turns: Int): Pair<Float, Float> {
    val uri = Uri.parse(value)
    fun open() = if (uri.scheme == "content") requireNotNull(context.contentResolver.openInputStream(uri))
        else File(if (uri.scheme == "file") requireNotNull(uri.path) else value).inputStream()
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) {
        // A codec can be available only through ImageDecoder on newer Android.
        val small = loadCollagePhoto(context, value, turns, 128)
        return try { small.width.toFloat() to small.height.toFloat() } finally { small.recycle() }
    }
    // The camera pipeline already rendered the watermark upright into oriented JPEG pixels.
    // Honor actual orientation metadata only (including imports), never guess from aspect ratio.
    val degrees = runCatching { open().use { ExifInterface(it).rotationDegrees } }.getOrDefault(0)
    val swap = (degrees + turns.mod(4) * 90) % 180 != 0
    return if (swap) options.outHeight.toFloat() to options.outWidth.toFloat()
        else options.outWidth.toFloat() to options.outHeight.toFloat()
}

internal fun ellipsize(line: String, width: Float, paint: Paint): String {
    if (paint.measureText(line) <= width) return line
    val count = paint.breakText(line, true, (width - paint.measureText("…")).coerceAtLeast(0f), null)
    return line.take(count).trimEnd() + "…"
}

internal fun loadCollagePhoto(context: Context, value: String, turns: Int, maxSize: Int): Bitmap {
    val uri = Uri.parse(value)
    val content = uri.scheme == "content"
    val file = if (content) null else File(if (uri.scheme == "file") requireNotNull(uri.path) else value)
    var turn = turns.mod(4) * 90
    var flip = false
    val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = if (content) ImageDecoder.createSource(context.contentResolver, uri) else ImageDecoder.createSource(requireNotNull(file))
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val fraction = min(1f, maxSize.toFloat() / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize((info.size.width * fraction).roundToInt().coerceAtLeast(1), (info.size.height * fraction).roundToInt().coerceAtLeast(1))
        }
    } else {
        fun open() = if (content) requireNotNull(context.contentResolver.openInputStream(uri)) else requireNotNull(file).inputStream()
        runCatching { open().use { ExifInterface(it) } }.getOrNull()?.let { turn += it.rotationDegrees; flip = it.isFlipped }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSize) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        requireNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })
    }
    if (turn % 360 == 0 && !flip) return bitmap
    val matrix = Matrix().apply { if (flip) postScale(-1f, 1f); postRotate(turn.toFloat()) }
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}
