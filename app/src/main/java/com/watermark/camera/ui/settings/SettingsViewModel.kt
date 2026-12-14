package com.watermark.camera.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.data.time.TrustedTimeProvider
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.usecase.GetLocationUseCase
import com.watermark.camera.util.Logger
import com.watermark.camera.util.UiPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置页 ViewModel（docs/16 §4 P-07）。
 *
 * 只承载全局偏好（规范 §9.3）；水印参数留在相机页的水印面板，避免两处入口。
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val databaseRepository: DatabaseRepository,
    private val trustedTimeProvider: TrustedTimeProvider,
    private val getLocationUseCase: GetLocationUseCase,
) : ViewModel() {

    private companion object {
        const val TAG = "SettingsVM"
    }

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            themeMode = UiPrefs.themeMode(appContext),
            keepScreenOn = UiPrefs.keepScreenOn(appContext),
            gridLines = UiPrefs.gridLines(appContext),
            haptics = UiPrefs.haptics(appContext),
            shutterSound = UiPrefs.shutterSound(appContext),
            appVersion = runCatching {
                appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
            }.getOrDefault(""),
            locationReady = getLocationUseCase.hasPermission(),
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SettingsUiEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: Flow<SettingsUiEvent> = _events.asSharedFlow()

    init {
        refreshCounts()
        refreshTime()
    }

    fun refreshCounts() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching { databaseRepository.getPhotoCount() }.getOrDefault(0)
            }
            _uiState.update { it.copy(photoCount = count) }
        }
    }

    fun refreshTime() {
        runCatching { trustedTimeProvider.now() }.onSuccess { now ->
            _uiState.update { it.copy(timeBadge = now.badge(), timeSourceLabel = now.source.label) }
        }.onFailure { Logger.w(TAG, "now failed: ${it.message}") }
    }

    fun syncTime() {
        if (_uiState.value.isSyncingTime) return
        _uiState.update { it.copy(isSyncingTime = true) }
        viewModelScope.launch {
            runCatching { trustedTimeProvider.syncNow(force = true) }
                .onSuccess { _events.tryEmit(SettingsUiEvent.Message("时间已校准")) }
                .onFailure { error ->
                    Logger.w(TAG, "syncNow failed: ${error.message}")
                    _events.tryEmit(SettingsUiEvent.Message("校准失败，将使用设备时间", isError = true))
                }
            _uiState.update { it.copy(isSyncingTime = false) }
            refreshTime()
        }
    }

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

    /** 清空照片：先就地确认（不用对话框），确认后才执行。 */
    fun requestClearAll() {
        _uiState.update { it.copy(confirmClearAll = true) }
    }

    fun cancelClearAll() {
        _uiState.update { it.copy(confirmClearAll = false) }
    }

    fun clearAllPhotos() {
        _uiState.update { it.copy(confirmClearAll = false) }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { databaseRepository.clearAll().isSuccess }.getOrDefault(false)
            }
            if (ok) {
                _uiState.update { it.copy(photoCount = 0) }
                _events.tryEmit(SettingsUiEvent.ClearedAll)
            } else {
                _events.tryEmit(SettingsUiEvent.Message("清空失败", isError = true))
            }
        }
    }
}
