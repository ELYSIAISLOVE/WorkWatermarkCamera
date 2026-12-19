package com.watermark.camera.ui.settings

import androidx.compose.runtime.Immutable
import com.watermark.camera.util.UiPrefs

@Immutable
data class SettingsUiState(
    val themeMode: String = UiPrefs.THEME_SYSTEM,
    val keepScreenOn: Boolean = true,
    val gridLines: Boolean = false,
    val haptics: Boolean = true,
    val shutterSound: Boolean = true,
)
