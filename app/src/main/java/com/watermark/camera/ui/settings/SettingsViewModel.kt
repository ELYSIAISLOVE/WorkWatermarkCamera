package com.watermark.camera.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import com.watermark.camera.util.UiPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        SettingsUiState(
            themeMode = UiPrefs.themeMode(appContext),
            keepScreenOn = UiPrefs.keepScreenOn(appContext),
            gridLines = UiPrefs.gridLines(appContext),
            haptics = UiPrefs.haptics(appContext),
            shutterSound = UiPrefs.shutterSound(appContext),
        ),
    )
    val uiState = _uiState.asStateFlow()

    fun setThemeMode(mode: String) {
        UiPrefs.setThemeMode(appContext, mode)
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setKeepScreenOn(value: Boolean) {
        UiPrefs.setKeepScreenOn(appContext, value)
        _uiState.update { it.copy(keepScreenOn = value) }
    }

    fun setGridLines(value: Boolean) {
        UiPrefs.setGridLines(appContext, value)
        _uiState.update { it.copy(gridLines = value) }
    }

    fun setHaptics(value: Boolean) {
        UiPrefs.setHaptics(appContext, value)
        _uiState.update { it.copy(haptics = value) }
    }

    fun setShutterSound(value: Boolean) {
        UiPrefs.setShutterSound(appContext, value)
        _uiState.update { it.copy(shutterSound = value) }
    }
}
