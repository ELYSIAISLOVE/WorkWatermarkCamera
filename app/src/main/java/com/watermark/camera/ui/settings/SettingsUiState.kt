package com.watermark.camera.ui.settings

import androidx.compose.runtime.Immutable

@Immutable
data class SettingsUiState(
    val themeMode: String = "system",
    val keepScreenOn: Boolean = true,
    val gridLines: Boolean = false,
    val haptics: Boolean = true,
    val shutterSound: Boolean = true,
    val photoCount: Int = 0,
    val appVersion: String = "",
    val timeBadge: String = "",
    val timeSourceLabel: String = "",
    val locationReady: Boolean = false,
    val isSyncingTime: Boolean = false,
    val confirmClearAll: Boolean = false,
)

sealed interface SettingsUiEvent {
    data class Message(val text: String, val isError: Boolean = false) : SettingsUiEvent
    data object ClearedAll : SettingsUiEvent
}
