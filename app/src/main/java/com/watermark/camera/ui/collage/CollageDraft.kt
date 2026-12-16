package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.bounded
import org.json.JSONArray
import org.json.JSONObject

internal data class CollageDraft(
    val photos: List<String>,
    val template: Int,
    val frame: CollageFrame,
    val heading: CollageHeading,
    val turns: Map<String, Int>,
    val spacing: Float,
    val corner: Float,
    val selectedPath: String? = null,
) {
    fun encode(): String = JSONObject()
        .put("photos", JSONArray(photos)).put("turns", JSONObject(turns))
        .put("template", template).put("frame", frame.name)
        .put("title", heading.title).put("project", heading.project).put("note", heading.note).put("date", heading.date)
        .put("spacing", spacing.toDouble()).put("corner", corner.toDouble())
        .put("selected", selectedPath)
        .toString()

    companion object {
        fun decode(raw: String): CollageDraft? = runCatching {
            require(raw.length <= 256 * 1024)
            val data = JSONObject(raw)
            val photos = data.getJSONArray("photos").let { list ->
                require(list.length() <= CollageTemplate.MAX_PHOTOS)
                (0 until list.length()).map(list::getString)
            }
            // Don't silently lose draft photos from malformed or incompatible data.
            require(photos.size <= CollageTemplate.MAX_PHOTOS && photos.size == photos.distinct().size && photos.none { it.isBlank() || it.length > 4096 })
            val turns = data.optJSONObject("turns") ?: JSONObject()
            CollageDraft(
                photos = photos,
                template = data.optInt("template", 0),
                frame = CollageFrame.entries.firstOrNull { it.name == data.optString("frame") } ?: CollageFrame.PLAIN,
                heading = CollageHeading(data.optString("title"), data.optString("project"), data.optString("note"), data.optString("date")).bounded(),
                turns = photos.mapNotNull { path -> turns.optInt(path, 0).mod(4).takeIf { it != 0 }?.let { path to it } }.toMap(),
                spacing = data.optDouble("spacing", 4.0).toFloat().takeIf(Float::isFinite)?.coerceIn(0f, 24f) ?: 4f,
                selectedPath = data.optString("selected").takeIf { it in photos },
                corner = data.optDouble("corner", 0.0).toFloat().takeIf(Float::isFinite)?.coerceIn(0f, 24f) ?: 0f,
            )
        }.getOrNull()
    }
}
