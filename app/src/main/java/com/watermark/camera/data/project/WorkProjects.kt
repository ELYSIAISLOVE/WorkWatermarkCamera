package com.watermark.camera.data.project

import android.content.Context
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A reusable preset, never a source of measured coordinates or a previous shot's notes. */
internal data class WorkProject(
    val id: String,
    val name: String,
    val place: String,
    val template: WatermarkTemplate,
    val removed: Boolean = false,
) {
    fun applyTo(base: WatermarkConfig): WatermarkConfig = base.copy(
        template = template,
        customTitle = name,
        projectName = name,
        fieldsJson = "{}",
        remark = "",
        location = "",
    )
}

internal fun projectLabel(value: String): String =
    value.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(40)
        .trimEnd { Character.isHighSurrogate(it) }

internal class WorkProjects(context: Context) {
    private val prefs = context.getSharedPreferences("work_projects", Context.MODE_PRIVATE)

    fun load(includeRemoved: Boolean = false): List<WorkProject> = runCatching {
        val array = JSONArray(prefs.getString("rows", null) ?: "[]")
        List(array.length().coerceAtMost(MAX_RECORDS)) { i -> array.optJSONObject(i) }
            .mapNotNull { item ->
                val id = item?.optString("id").orEmpty()
                val name = projectLabel(item?.optString("name").orEmpty())
                val style = WatermarkTemplate.entries.find { it.name == item?.optString("style") }
                if (id.length != 36 || name.isBlank() || style == null) null
                else WorkProject(id, name, projectLabel(item?.optString("place").orEmpty()), style,
                    item?.optBoolean("removed") == true)
            }.distinctBy { it.id }.filter { includeRemoved || !it.removed }
    }.getOrDefault(emptyList())

    fun save(items: List<WorkProject>) {
        val rows = JSONArray()
        require(items.size <= MAX_RECORDS)
        items.forEach {
            rows.put(JSONObject().put("id", it.id).put("name", it.name)
                .put("place", it.place).put("style", it.template.name).put("removed", it.removed))
        }
        prefs.edit().putString("rows", rows.toString()).apply()
    }

    fun preset(name: String, place: String, style: WatermarkTemplate) =
        WorkProject(UUID.randomUUID().toString(), projectLabel(name), projectLabel(place), style)

    /** Removing a preset is not a photo deletion. Keep its stable ID available to the album. */
    fun remove(id: String): Boolean = update(id) { it.copy(removed = true) } != null

    fun renameOrMove(id: String, name: String, place: String): WorkProject? {
        val label = projectLabel(name)
        if (label.isBlank() || load().any { it.id != id && it.name == label }) return null
        return update(id) { it.copy(name = label, place = projectLabel(place)) }
    }

    private fun update(id: String, change: (WorkProject) -> WorkProject): WorkProject? {
        val all = load(includeRemoved = true)
        val current = all.firstOrNull { it.id == id && !it.removed } ?: return null
        val updated = change(current)
        save(all.map { if (it.id == id) updated else it })
        return updated
    }

    companion object {
        const val MAX_PROJECTS = 12
        const val MAX_RECORDS = 2048
    }
}
