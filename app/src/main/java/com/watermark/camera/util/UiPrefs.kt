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
    const val ONBOARDING_SEEN = "onboarding_seen"
    private const val FIRST_GUIDE_PENDING = "first_guide_pending"

    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"

    fun get(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun themeMode(context: Context): String =
        get(context).getString(THEME, THEME_SYSTEM) ?: THEME_SYSTEM

    internal fun resolveDark(mode: String, systemDark: Boolean): Boolean = when (mode) {
        THEME_DARK -> true
        THEME_LIGHT -> false
        else -> systemDark
    }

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

    /** 首次使用提示是否已看过（拖动水印卡片 / 拍摄后补充信息）。 */
    fun hintDragSeen(context: Context): Boolean = get(context).getBoolean(HINT_DRAG_SEEN, false)

    fun hintFillSeen(context: Context): Boolean = get(context).getBoolean(HINT_FILL_SEEN, false)

    /** 首启授权说明页是否已走过（B-19：权限按需请求，不每次回前台重复）。 */
    fun onboardingSeen(context: Context): Boolean =
        get(context).getBoolean(ONBOARDING_SEEN, false)

    // ---- 写入侧：设置页改动即时生效，因此只提供最小的 set 集合 ----

    fun setThemeMode(context: Context, mode: String) {
        get(context).edit().putString(THEME, mode).apply()
        applyTheme(context)
    }

    fun setKeepScreenOn(context: Context, value: Boolean) {
        get(context).edit().putBoolean(KEEP_SCREEN_ON, value).apply()
    }

    fun setGridLines(context: Context, value: Boolean) {
        get(context).edit().putBoolean(GRID_LINES, value).apply()
    }

    fun setHaptics(context: Context, value: Boolean) {
        get(context).edit().putBoolean(HAPTICS, value).apply()
    }

    fun setShutterSound(context: Context, value: Boolean) {
        get(context).edit().putBoolean(SHUTTER_SOUND, value).apply()
    }

    fun setHintDragSeen(context: Context, value: Boolean) {
        get(context).edit().putBoolean(HINT_DRAG_SEEN, value).apply()
    }

    fun setHintFillSeen(context: Context, value: Boolean) {
        get(context).edit().putBoolean(HINT_FILL_SEEN, value).apply()
    }

    internal fun firstGuideState(context: Context): FirstGuideState {
        val prefs = get(context)
        return FirstGuideState(prefs.getBoolean(ONBOARDING_SEEN, false), prefs.getBoolean(FIRST_GUIDE_PENDING, false))
    }

    fun completePermissionOnboarding(context: Context): Boolean {
        val old = firstGuideState(context)
        if (old.onboardingSeen) return old.pending
        val updated = runCatching {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            old.completePermissions(info.firstInstallTime, info.lastUpdateTime)
        }.getOrElse { old.completePermissions(0L, 0L) }
        get(context).edit().putBoolean(ONBOARDING_SEEN, updated.onboardingSeen)
            .putBoolean(FIRST_GUIDE_PENDING, updated.pending).apply()
        return updated.pending
    }

    fun dismissFirstGuide(context: Context) {
        get(context).edit().putBoolean(FIRST_GUIDE_PENDING, firstGuideState(context).dismissGuide().pending).apply()
    }
}
