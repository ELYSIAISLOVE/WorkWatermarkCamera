package com.watermark.camera.util

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

/**
 * 全局偏好（规范 §9.3）：设置页只放全局偏好，改动即时生效。
 *
 * 键名集中在这里，避免各页面各写一份字符串。
 */
object UiPrefs {

    const val PREFS = "ui_prefs"

    const val THEME = "theme_mode"
    const val KEEP_SCREEN_ON = "keep_screen_on"
    const val GRID_LINES = "grid_lines"
    const val HAPTICS = "haptics"
    const val SHUTTER_SOUND = "shutter_sound"
    const val HINT_DRAG_SEEN = "hint_drag_seen"
    const val HINT_FILL_SEEN = "hint_fill_seen"

    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"

    fun get(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun themeMode(context: Context): String =
        get(context).getString(THEME, THEME_SYSTEM) ?: THEME_SYSTEM

    fun applyTheme(context: Context) {
        AppCompatDelegate.setDefaultNightMode(
            when (themeMode(context)) {
                THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }

    fun isNight(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    fun keepScreenOn(context: Context): Boolean = get(context).getBoolean(KEEP_SCREEN_ON, true)

    fun gridLines(context: Context): Boolean = get(context).getBoolean(GRID_LINES, false)

    fun haptics(context: Context): Boolean = get(context).getBoolean(HAPTICS, true)

    fun shutterSound(context: Context): Boolean = get(context).getBoolean(SHUTTER_SOUND, true)
}