package com.watermark.camera.data.collage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.graphics.Typeface
import com.watermark.camera.data.material.ScenarioStock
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
    spacing: Float = 4f, corner: Float = 0f, previewBudget: PreviewBudget = PreviewBudget.Legacy,
): SheetResult {
    require(sources.size in 1..template.maxPhotos) { "当前版式容纳不了所选照片" }
    val safeHeading = heading.bounded()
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
    val gap = (spacing.takeIf(Float::isFinite) ?: 4f).coerceIn(0f, 24f) * 3f
    val photoHeader = layoutCollageHeading(frame, safeHeading, sources.size, width, pad)
    val header = photoHeader.height
    val layout = if (template == CollageTemplate.Dense) {
        denseCollageGeometry(photos, width, pad, gap, header)
    } else collageSheetGeometry(photos, cols, long, width, pad, gap, header,
        adaptGridAspect = template == CollageTemplate.Grid9)
    val total = layout.height + if (frame.isPaperStyle) 76f else 0f
    val scale = if (preview) previewBudget.scale(width, total)
        else minOf(1f, 7000f / total, sqrt(7_000_000f / (width * total)))
    val target = Bitmap.createBitmap((width * scale).roundToInt().coerceAtLeast(1), (total * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(target)
        canvas.scale(scale, scale)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        drawCollageDecoration(canvas, paint, frame, photoHeader, width, total,
            pad, corner.takeIf(Float::isFinite) ?: 0f)
        val normalized = if (preview) mutableListOf<SheetSlot>() else null
        sources.forEachIndexed { index, source ->
            currentCoroutineContext().ensureActive()
            val (slot, targetPhoto) = layout.slots[index]
            val photo = if (index in missing) null else try {
                val maxSource = (maxOf(targetPhoto.width, targetPhoto.height) * scale)
                    .roundToInt().coerceIn(128, if (preview) previewBudget.sourceEdgePx else 1440)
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

internal data class CollageHeadingLayout(
    val title: String,
    val titleSize: Float,
    val lines: List<String>,
    val height: Float,
    val lineSize: Float,
    val lineHeight: Float,
)

internal fun collageHeadingTypeface(frame: CollageFrame): Typeface =
    when {
        frame.scenarioStock != null -> Typeface.create("sans-serif", Typeface.BOLD)
        frame.isPaperStyle -> Typeface.create("serif", Typeface.BOLD)
        else -> Typeface.DEFAULT_BOLD
    }

/** Match native draw widths, then reserve exactly the rows drawn by preview/export and cards. */
internal fun layoutCollageHeading(
    frame: CollageFrame, heading: CollageHeading, photoCount: Int, width: Float, pad: Float,
): CollageHeadingLayout {
    if (frame == CollageFrame.PLAIN) return CollageHeadingLayout("", 0f, emptyList(), 0f, 0f, 0f)
    val available = (width - 2f * pad).coerceAtLeast(1f)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    paint.typeface = collageHeadingTypeface(frame)
    val title = heading.title.ifBlank {
        frame.scenarioStock?.title ?: when (frame) {
            CollageFrame.PAPER_CHECKLIST -> "巡检记录"
            CollageFrame.BLUE_DOCUMENT -> "现场巡检报告"
            CollageFrame.SPIRAL_NOTEBOOK -> "现场手记"
            else -> frame.label
        }
    }
    val baseTitleSize = when (frame) {
        CollageFrame.BLUE_DOCUMENT -> 78f
        CollageFrame.PAPER_CHECKLIST -> 70f
        CollageFrame.SPIRAL_NOTEBOOK -> 67f
        else -> 61f
    }
    paint.textSize = baseTitleSize
    val titleWidth = paint.measureText(title).coerceAtLeast(1f)
    val titleSize = (baseTitleSize * (available / titleWidth).coerceAtMost(1f)).coerceAtLeast(40f)
    paint.textSize = titleSize
    val measuredTitle = TextUtils.ellipsize(title, paint, available, TextUtils.TruncateAt.END).toString()
    val lineSize = if (frame.isPaperStyle) 34f else 37f
    val lineHeight = if (frame.isPaperStyle) 48f else 50f
    paint.typeface = Typeface.DEFAULT
    paint.textSize = lineSize

    val lines = mutableListOf<String>()
    fun add(label: String, value: String) {
        val initial = value.trim().takeIf(String::isNotEmpty) ?: return
        val full = "$label  $initial"
        if (paint.measureText(full) <= available) {
            lines += full
            return
        }
        // Wrap only the user value; continuation is aligned with the same grid inset.
        // A proper character boundary avoids cutting UTF-16 emoji/combining clusters.
        val prefix = "$label  "
        val maxChars = paint.breakText(initial, true, (available - paint.measureText(prefix)).coerceAtLeast(0f), null)
        val boundaries = java.text.BreakIterator.getCharacterInstance().apply { setText(initial) }
        val cut = if (maxChars == initial.length || boundaries.isBoundary(maxChars)) maxChars else boundaries.preceding(maxChars)
        if (cut <= 0) {
            lines += TextUtils.ellipsize(full, paint, available, TextUtils.TruncateAt.END).toString()
            return
        }
        lines += prefix + initial.substring(0, cut).trimEnd()
        initial.substring(cut).trimStart().takeIf(String::isNotEmpty)?.let {
            lines += TextUtils.ellipsize(it, paint, available, TextUtils.TruncateAt.END).toString()
        }
    }
    add("项目", heading.project)
    val count = "$photoCount 张照片"
    val meta = if (heading.date.isBlank()) count else "汇报日期  ${heading.date} · $count"
    lines += TextUtils.ellipsize(meta, paint, available, TextUtils.TruncateAt.END).toString()
    add("备注", heading.note)
    val base = if (frame.isPaperStyle) 186f else 98f
    return CollageHeadingLayout(measuredTitle, titleSize, lines, base + lineHeight * lines.size,
        lineSize, lineHeight)
}

private fun drawCollageDecoration(
    canvas: Canvas, paint: Paint, frame: CollageFrame, heading: CollageHeadingLayout,
    width: Float, total: Float, pad: Float, corner: Float,
) {
    val stock = frame.scenarioStock
    if (stock != null) {
        drawScenarioCollageFrame(canvas, paint, stock, heading, width, total, pad, corner)
    } else if (frame.isPaperStyle) {
        drawPaperCollageFrame(canvas, paint, frame, heading, width, total, pad, corner)
    } else if (frame != CollageFrame.PLAIN) {
        // Only the outer background is rounded. No photo rectangle is clipped.
        val radius = corner.coerceIn(0f, 24f) * 2f
        val formal = frame == CollageFrame.FORMAL
        CollageStock.flat(canvas, paint, formal, width, total, pad, heading.height, radius)
        paint.color = if (formal) Color.WHITE else 0xFF29332F.toInt()
        paint.textSize = heading.titleSize
        paint.typeface = collageHeadingTypeface(frame)
        canvas.drawText(heading.title, pad, pad + 58f, paint)
        paint.color = if (formal) 0x7386968D else 0x8FCDC9BC.toInt()
        paint.strokeWidth = 2f
        canvas.drawLine(pad, pad + 85f, width - pad, pad + 85f, paint)
        paint.color = 0xFF344746.toInt()
        paint.textSize = heading.lineSize
        paint.typeface = Typeface.DEFAULT
        heading.lines.forEachIndexed { i, line ->
            canvas.drawText(line, pad, pad + 121f + i * heading.lineHeight, paint)
        }
    }
}

private fun drawScenarioCollageFrame(
    canvas: Canvas, paint: Paint, stock: ScenarioStock, heading: CollageHeadingLayout,
    width: Float, total: Float, pad: Float, corner: Float,
) {
    val radius = corner.coerceIn(0f, 24f) * 2f
    stock.draw(canvas, paint, RectF(0f, 0f, width, total), 45f, radius, 1f,
        detailBoundary = if (stock == ScenarioStock.PROPERTY) null else 135f)
    paint.color = stock.ink
    paint.textSize = heading.titleSize
    paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
    canvas.drawText(heading.title, pad, 105f, paint)
    paint.textSize = heading.lineSize
    paint.typeface = Typeface.DEFAULT
    heading.lines.forEachIndexed { index, text ->
        val y = 187f + index * heading.lineHeight
        if (stock == ScenarioStock.CHECK_IN && text.startsWith("汇报日期")) {
            val pill = RectF(pad - 11f, y - heading.lineSize, width - pad + 11f, y + heading.lineSize * .27f)
            val right = (pad + paint.measureText(text) + 20f).coerceAtMost(pill.right)
            paint.color = stock.accent
            canvas.drawRoundRect(pill.left, pill.top, right, pill.bottom, 15f, 15f, paint)
            paint.color = Color.WHITE
        } else paint.color = stock.ink
        canvas.drawText(text, pad, y, paint)
    }
    paint.color = stock.ink
}

/** Preview cards use the exact frame renderer, with abstract tiles instead of a user's photos. */
internal fun drawCollageFrameThumbnail(canvas: Canvas, width: Float, height: Float, frame: CollageFrame) {
    if (width <= 0 || height <= 0) return
    val virtualW = 1440f
    val virtualH = 770f
    val pad = if (frame == CollageFrame.PLAIN) 0f else if (frame.isPaperStyle) 52f else 36f
    val heading = layoutCollageHeading(frame, CollageHeading(), 2, virtualW, pad)
    val header = heading.height
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val s = canvas.save()
    canvas.scale(width / virtualW, height / virtualH)
    p.color = Color.WHITE
    canvas.drawRect(0f, 0f, virtualW, virtualH, p)
    drawCollageDecoration(canvas, p, frame, heading, virtualW, virtualH, pad, 8f)
    val top = pad + header
    val bottom = virtualH - (if (frame.isPaperStyle) 88f else pad)
    val gap = 18f
    repeat(2) { i ->
        val left = if (i == 0) pad else virtualW / 2f + gap / 2f
        val right = if (i == 0) virtualW / 2f - gap / 2f else virtualW - pad
        p.shader = LinearGradient(left, top, right, bottom,
            if (i == 0) 0xFFCAD8D9.toInt() else 0xFFC5D0CD.toInt(),
            if (i == 0) 0xFF617C86.toInt() else 0xFF8C9D8C.toInt(), Shader.TileMode.CLAMP)
        p.color = Color.WHITE
        canvas.drawRect(left, top, right, bottom, p)
        p.shader = null
    }
    canvas.restoreToCount(s)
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
    require(validCollageImageSize(options.outWidth, options.outHeight)) { "照片尺寸超出支持范围" }
    // The camera pipeline already rendered the watermark upright into oriented JPEG pixels.
    // Honor actual orientation metadata only (including imports), never guess from aspect ratio.
    val degrees = try { open().use { ExifInterface(it).rotationDegrees } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { 0 }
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
            require(validCollageImageSize(info.size.width, info.size.height)) { "照片尺寸超出支持范围" }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setOnPartialImageListener { false }
            val fraction = min(1f, maxSize.toFloat() / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize((info.size.width * fraction).roundToInt().coerceAtLeast(1), (info.size.height * fraction).roundToInt().coerceAtLeast(1))
        }
    } else {
        fun open() = if (content) requireNotNull(context.contentResolver.openInputStream(uri)) else requireNotNull(file).inputStream()
        val exif = try { open().use { ExifInterface(it) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        exif?.let { turn += it.rotationDegrees; flip = it.isFlipped }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        require(validCollageImageSize(bounds.outWidth, bounds.outHeight)) { "照片无效或尺寸超出支持范围" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSize) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        requireNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })
    }
    if (turn % 360 == 0 && !flip) return bitmap
    val matrix = Matrix().apply { if (flip) postScale(-1f, 1f); postRotate(turn.toFloat()) }
    val rotated = try {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    } catch (error: Throwable) {
        bitmap.recycle()
        throw error
    }
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}
