package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageRect
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.SheetResult
import com.watermark.camera.data.collage.SheetSlot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Which renderer result an edit/crop belongs to. A delayed raster cannot accept another edit's layer. */
internal data class CollageImmediateKey(
    val photoPaths: List<String>,
    val template: CollageTemplate,
    val frame: CollageFrame,
    val turns: Map<String, Int>,
    val resumePrompt: Boolean,
    val epoch: Int,
    val width: Int,
)

internal data class CollagePreviewKey(
    val immediate: CollageImmediateKey, val heading: CollageHeading, val spacing: Float, val corner: Float,
) {
    fun forOrder(paths: List<String>) = copy(immediate = immediate.copy(photoPaths = paths))

    fun forQuarterTurn(path: String) = copy(immediate = immediate.copy(turns = nextCollageQuarterTurn(immediate.turns, path)))

    fun matchesFrameChange(from: CollagePreviewKey, destination: CollageFrame): Boolean {
        if (immediate.frame != destination) return false
        // setFrame initializes an empty report date. User-editable text and all other
        // geometry are still compared, so no overlay from an earlier race survives.
        val comparedHeading = if (from.heading.date.isBlank()) heading.copy(date = "") else heading
        return copy(immediate = immediate.copy(frame = from.immediate.frame), heading = comparedHeading) == from
    }
}

internal fun nextCollageQuarterTurn(turns: Map<String, Int>, path: String): Map<String, Int> {
    val next = ((turns[path] ?: 0) + 1).mod(4)
    return if (next == 0) turns - path else turns + (path to next)
}

internal data class CollagePhotoTurn(val path: String, val paperColor: Int)

internal data class CollageHeaderTurn(
    val previous: SheetResult,
    val removingHeader: Boolean,
    val paperColor: Int,
)

/** A header crop only owns space above the first layout slot, never letterboxing/photos. */
internal fun collageHeaderCut(slots: List<SheetSlot>): Float =
    slots.minOfOrNull { it.slot.top }?.coerceIn(0f, 1f) ?: 0f

/** All four corners stay inside the cell, and stable grids end at the new fitted size. */
internal fun collageTurnRect(photo: CollageRect, slot: CollageRect, degrees: Float): CollageRect {
    val phase = degrees.coerceIn(0f, 90f) / 90f
    val radians = phase * PI / 2.0
    val c = abs(cos(radians)).toFloat()
    val s = abs(sin(radians)).toFloat()
    val boundWidth = photo.width * c + photo.height * s
    val boundHeight = photo.width * s + photo.height * c
    val finalFit = minOf(slot.width / photo.height.coerceAtLeast(.001f),
        slot.height / photo.width.coerceAtLeast(.001f))
    val preferred = 1f + (finalFit - 1f) * phase
    val fit = minOf(preferred, slot.width / boundWidth.coerceAtLeast(.001f),
        slot.height / boundHeight.coerceAtLeast(.001f))
    // Stay on the slot origin used by the fitter, rather than pulling toward the finger.
    val cx = (slot.left + slot.right) / 2f
    val cy = (slot.top + slot.bottom) / 2f
    val dx = photo.width * fit / 2f
    val dy = photo.height * fit / 2f
    return CollageRect(cx - dx, cy - dy, cx + dx, cy + dy)
}

internal fun collagePaperColor(frame: CollageFrame): Int = when (frame) {
    CollageFrame.PLAIN -> 0xFFFFFFFF.toInt()
    CollageFrame.DAILY -> 0xFFFCFAF4.toInt()
    CollageFrame.FORMAL -> 0xFFF6F7F4.toInt()
    CollageFrame.PAPER_CHECKLIST -> 0xFFF6EBD7.toInt()
    CollageFrame.BLUE_DOCUMENT -> 0xFFF0F4F9.toInt()
    CollageFrame.SPIRAL_NOTEBOOK -> 0xFFFFFDF4.toInt()
    else -> checkNotNull(frame.scenarioStock).paper
}
