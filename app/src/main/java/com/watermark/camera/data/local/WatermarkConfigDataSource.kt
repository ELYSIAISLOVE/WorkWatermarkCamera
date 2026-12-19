package com.watermark.camera.data.local

import android.content.Context
import android.annotation.SuppressLint
import android.content.SharedPreferences
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.model.TimeStyle
import com.watermark.camera.util.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local data source for watermark configuration.
 *
 * Persists watermark settings using SharedPreferences (JSON format).
 * Full-config I/O is suspending; live appearance edits use SharedPreferences.apply().
 */
@Singleton
class WatermarkConfigDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val TAG = "WatermarkConfigDS"
        private const val PREFS_NAME = "watermark_config"
        private const val KEY_CONFIG = "watermark_config_json"
        private const val KEY_OPACITY = "watermark_opacity"
        private const val KEY_SIZE = "watermark_size"
        private const val KEY_FIRST_LAUNCH = "first_launch"
    }

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Load watermark configuration from storage.
     *
     * @return Stored config, or default config if not found or parse error.
     */
    suspend fun loadConfig(): WatermarkConfig = withContext(Dispatchers.IO) {
        try {
            val jsonStr = prefs.getString(KEY_CONFIG, null)
            if (jsonStr == null) {
                Logger.i(TAG, "No saved config found, using default")
                return@withContext restoreAppearance(WatermarkConfig())
            }

            restoreAppearance(parseConfigFromJson(jsonStr))
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to load config, using default", e)
            restoreAppearance(WatermarkConfig())
        }
    }

    /**
     * Save watermark configuration to storage.
     *
     * @param config The configuration to save.
     * @return True if saved successfully.
     */
    // commit() 而非 apply()：调用方需要真实的写入结果（返回值），且本函数已在 Dispatchers.IO
    // 上执行，同步写入不会卡主线程。apply() 拿不到结果，会把「保存失败」误报成成功。
    @SuppressLint("ApplySharedPref")
    suspend fun saveConfig(config: WatermarkConfig): Boolean = withContext(Dispatchers.IO) {
        try {
            val json = configToJson(config)
            prefs.edit().putString(KEY_CONFIG, json.toString()).commit()
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to save config", e)
            false
        }
    }

    /**
     * Reset configuration to defaults.
     */
    @SuppressLint("ApplySharedPref")
    suspend fun resetConfig(): Boolean = withContext(Dispatchers.IO) {
        try {
            prefs.edit().remove(KEY_CONFIG).remove(KEY_OPACITY).remove(KEY_SIZE).commit()
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to reset config", e)
            false
        }
    }

    /**
     * Check if this is the first app launch (for onboarding).
     */
    fun isFirstLaunch(): Boolean {
        return prefs.getBoolean(KEY_FIRST_LAUNCH, true)
    }

    /**
     * Mark first launch as completed.
     */
    fun markFirstLaunchComplete() {
        prefs.edit().putBoolean(KEY_FIRST_LAUNCH, false).apply()
    }

    // Keep these two global camera controls separate from project-specific text/template
    // and from queued writes of older main-config snapshots. apply() updates the in-process
    // preferences in gesture order and does not bind disk writes to the screen's coroutine.
    fun rememberOpacity(value: Float) {
        if (value.isFinite()) prefs.edit().putFloat(KEY_OPACITY,
            value.coerceIn(WatermarkConfig.MIN_TRANSPARENCY, WatermarkConfig.MAX_TRANSPARENCY)).apply()
    }

    fun rememberSize(value: Float) {
        if (value.isFinite()) prefs.edit().putFloat(KEY_SIZE,
            value.coerceIn(WatermarkConfig.MIN_FONT_SCALE, WatermarkConfig.MAX_FONT_SCALE)).apply()
    }

    fun restoreAppearance(config: WatermarkConfig): WatermarkConfig {
        fun read(key: String, fallback: Float, default: Float): Float =
            runCatching { prefs.getFloat(key, fallback) }.getOrDefault(fallback)
                .takeIf(Float::isFinite) ?: default
        return config.copy(
            transparency = read(KEY_OPACITY, config.transparency, WatermarkConfig.DEFAULT_TRANSPARENCY)
                .coerceIn(WatermarkConfig.MIN_TRANSPARENCY, WatermarkConfig.MAX_TRANSPARENCY),
            fontScale = read(KEY_SIZE, config.fontScale, WatermarkConfig.DEFAULT_FONT_SCALE)
                .coerceIn(WatermarkConfig.MIN_FONT_SCALE, WatermarkConfig.MAX_FONT_SCALE),
        )
    }

    // ==================== JSON Serialization ====================

    private fun configToJson(config: WatermarkConfig): JSONObject {
        return JSONObject().apply {
            put("template", config.template.name)
            put("timeStyle", config.timeStyle.name)
            put("customTitle", config.customTitle)
            put("fieldsJson", config.fieldsJson)
            put("name", config.name)
            put("projectName", config.projectName)
            put("remark", config.remark)
            put("location", config.location)
            put("transparency", config.transparency)
            put("fontScale", config.fontScale)
            put("position", config.position.name)
            if (config.customX != null) put("customX", config.customX.toDouble())
            if (config.customY != null) put("customY", config.customY.toDouble())
            put("useGyroscope", config.useGyroscope)
            put("showLocation", config.showLocation)
        }
    }

    private fun parseConfigFromJson(jsonStr: String): WatermarkConfig {
        val json = JSONObject(jsonStr)
        return WatermarkConfig(
            template = try {
                val raw = WatermarkTemplate.valueOf(json.getString("template"))
                // Keep the legacy identifier for its saved form fields. Renderer resolves its new design.
                raw
            } catch (e: Exception) {
                WatermarkTemplate.default()
            },
            timeStyle = try {
                TimeStyle.valueOf(json.optString("timeStyle", "DEFAULT"))
            } catch (e: Exception) {
                TimeStyle.DEFAULT
            },
            customTitle = json.optString("customTitle", ""),
            fieldsJson = json.optString("fieldsJson", "{}"),
            name = json.optString("name", ""),
            projectName = json.optString("projectName", ""),
            remark = json.optString("remark", ""),
            location = json.optString("location", ""),
            transparency = json.optDouble("transparency", WatermarkConfig.DEFAULT_TRANSPARENCY.toDouble()).toFloat(),
            fontScale = json.optDouble("fontScale", WatermarkConfig.DEFAULT_FONT_SCALE.toDouble()).toFloat(),
            position = try {
                WatermarkPosition.valueOf(json.getString("position"))
            } catch (e: Exception) {
                WatermarkPosition.BOTTOM_LEFT
            },
            customX = if (json.has("customX")) json.getDouble("customX").toFloat() else null,
            customY = if (json.has("customY")) json.getDouble("customY").toFloat() else null,
            useGyroscope = json.optBoolean("useGyroscope", true),
            showLocation = json.optBoolean("showLocation", true)
        )
    }
}
