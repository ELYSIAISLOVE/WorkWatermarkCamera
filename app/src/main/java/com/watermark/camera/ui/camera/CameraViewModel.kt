package com.watermark.camera.ui.camera

import android.content.Context
import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.R
import com.watermark.camera.data.model.TimeStyle
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.time.TrustedTimeProvider
import com.watermark.camera.domain.model.ProcessingState
import com.watermark.camera.domain.repository.CameraRepoState
import com.watermark.camera.domain.repository.CameraRepository
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.repository.FlashMode
import com.watermark.camera.domain.repository.LocationData
import com.watermark.camera.domain.usecase.CapturePhotoUseCase
import com.watermark.camera.domain.usecase.GetLocationUseCase
import com.watermark.camera.domain.usecase.GetWatermarkConfigUseCase
import com.watermark.camera.domain.usecase.ProcessPhotoUseCase
import com.watermark.camera.domain.usecase.SaveWatermarkConfigUseCase
import com.watermark.camera.util.Logger
import com.watermark.camera.util.OrientationHelper
import com.watermark.camera.util.UiPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger

/**
 * 相机页 ViewModel（docs/16 §4 P-01）。
 *
 * 与旧实现的差异只在「怎么显示」：状态收敛为一个 [CameraUiState]；
 * 拍摄、冻结参数、保存队列、可信时间等计算逻辑保持与 v3 一致（红线 1）。
 */
@HiltViewModel
class CameraViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val cameraRepository: CameraRepository,
    private val capturePhotoUseCase: CapturePhotoUseCase,
    private val processPhotoUseCase: ProcessPhotoUseCase,
    private val getWatermarkConfigUseCase: GetWatermarkConfigUseCase,
    private val saveWatermarkConfigUseCase: SaveWatermarkConfigUseCase,
    private val getLocationUseCase: GetLocationUseCase,
    private val trustedTimeProvider: TrustedTimeProvider,
    private val databaseRepository: DatabaseRepository,
) : ViewModel() {

    private companion object {
        const val TAG = "CameraVM"

        /** 进度条延迟显示阈值：短于 1.2s 的保存不闪一下进度条（B-02）。 */
        const val PROGRESS_DELAY_MS = 1200L

        /** 定位轮询间隔：位置变化慢，30s 足够，避免耗电。 */
        const val LOCATION_REFRESH_MS = 30_000L
    }

    private val maxSaveQueue: Int = appContext.resources.getInteger(R.integer.save_queue_max)
    private val tickMs: Long = appContext.resources.getInteger(R.integer.watermark_tick).toLong()

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<CameraUiEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: Flow<CameraUiEvent> = _events.asSharedFlow()

    private val saveQueueCount = AtomicInteger(0)
    private val processSemaphore = Semaphore(1)
    private val captureMutex = Mutex()

    private var deviceOrientation: OrientationHelper.DeviceOrientation =
        OrientationHelper.DeviceOrientation.PORTRAIT

    private var locationData: LocationData? = null

    private var clockJob: Job? = null
    private var locationJob: Job? = null
    private val locationRefresh = MutableStateFlow(0L)
    private var progressJob: Job? = null

    init {
        _uiState.update {
            it.copy(
                cameraPermissionGranted = cameraRepository.hasCameraPermission(),
                dragHintVisible = !UiPrefs.hintDragSeen(appContext),
            )
        }
        observeCameraState()
        observeProcessingState()
        loadConfig()
        loadRecentPhoto()
        startClock()
    }

    // ---------------------------------------------------------------- 状态订阅

    private fun observeCameraState() {
        viewModelScope.launch {
            cameraRepository.cameraState.collect { state ->
                when (state) {
                    is CameraRepoState.Idle ->
                        _uiState.update { it.copy(phase = CameraPhase.STARTING) }
                    is CameraRepoState.Initializing ->
                        _uiState.update { it.copy(phase = CameraPhase.STARTING) }
                    is CameraRepoState.Previewing -> {
                        refreshCameraCapabilities()
                        _uiState.update { it.copy(phase = CameraPhase.READY, errorMessage = null) }
                    }
                    is CameraRepoState.Capturing -> Unit
                    is CameraRepoState.Error ->
                        _uiState.update { it.copy(phase = CameraPhase.ERROR, errorMessage = state.message) }
                }
            }
        }
    }

    private fun refreshCameraCapabilities() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val hasFlash = cameraRepository.hasFlashUnit()
                val minZoom = cameraRepository.getMinZoomRatio()
                val maxZoom = cameraRepository.getMaxZoomRatio()
                val current = cameraRepository.getCurrentZoomRatio()
                _uiState.update {
                    it.copy(
                        hasFlash = hasFlash,
                        minZoom = minZoom,
                        maxZoom = maxZoom,
                        zoomRatio = current.coerceIn(minZoom, maxZoom),
                        isLowLight = cameraRepository.isLowLight(),
                    )
                }
            }.onFailure { Logger.w(TAG, "refreshCameraCapabilities failed: ${it.message}") }
        }
    }

    /**
     * 进度只做粗粒度阶段映射：ProcessPhotoUseCase 只暴露阶段，不暴露百分比，
     * 因此这里给出确定型单调进度（B-02：不得用不确定的循环动画糊弄）。
     */
    private fun observeProcessingState() {
        viewModelScope.launch {
            processPhotoUseCase.processingState.collect { state ->
                val mapped = when (state) {
                    is ProcessingState.Idle -> return@collect
                    is ProcessingState.Decoding -> 0.2f to "正在解码"
                    is ProcessingState.ApplyingWatermark -> 0.4f to "正在合成水印"
                    is ProcessingState.Encoding -> 0.55f to "正在编码"
                    is ProcessingState.WritingMetadata -> 0.7f to "正在写入拍摄信息"
                    is ProcessingState.Saving -> 0.8f to "正在保存"
                    is ProcessingState.Indexing -> 0.9f to "正在归档"
                    is ProcessingState.Success -> 1f to "已保存"
                    is ProcessingState.Error -> return@collect
                }
                _uiState.update {
                    it.copy(
                        progress = maxOf(it.progress, mapped.first),
                        progressLabel = mapped.second,
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- 配置与水印

    private fun loadConfig() {
        viewModelScope.launch {
            val config = getWatermarkConfigUseCase().getOrElse { WatermarkConfig() }
            _uiState.update { it.copy(config = config) }
        }
    }

    /** 统一入口：先更新界面（即时反馈），再异步落盘（不阻塞取景）。 */
    private fun updateConfig(
        persist: Boolean = true,
        transform: (WatermarkConfig) -> WatermarkConfig,
    ) {
        val updated = transform(_uiState.value.config)
        _uiState.update { it.copy(config = updated) }
        if (!persist) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { saveWatermarkConfigUseCase(updated) }
                .onFailure { Logger.w(TAG, "save config failed: ${it.message}") }
        }
    }

    fun applyTemplate(template: WatermarkTemplate) =
        updateConfig { it.copy(template = template) }

    fun applyTimeStyle(style: TimeStyle) = updateConfig { it.copy(timeStyle = style) }

    fun setTransparency(value: Float) =
        updateConfig { it.copy(transparency = value).let { c -> c.copy(transparency = c.clampedTransparency()) } }

    fun setFontScale(value: Float) =
        updateConfig { it.copy(fontScale = value).let { c -> c.copy(fontScale = c.clampedFontScale()) } }

    fun setPosition(position: WatermarkPosition) =
        updateConfig { it.copy(position = position) }

    /** 拖动卡片落位：归一化坐标 + 吸附后的槽位一起存，和成片保持一致。 */
    fun applyLiveOverlayConfig(normX: Float, normY: Float, slot: WatermarkPosition) {
        updateConfig {
            it.copy(
                position = slot,
                customX = normX.coerceIn(0f, 1f),
                customY = normY.coerceIn(0f, 1f),
            )
        }
        markDragHintSeen()
    }

    fun toggleField(key: String, visible: Boolean) =
        updateConfig { it.withFieldVisible(key, visible) }

    fun setTextFields(name: String? = null, projectName: String? = null, remark: String? = null) =
        updateConfig {
            it.copy(
                name = name ?: it.name,
                projectName = projectName ?: it.projectName,
                remark = remark ?: it.remark,
            )
        }

    fun markDragHintSeen() {
        if (!_uiState.value.dragHintVisible) return
        UiPrefs.setHintDragSeen(appContext, true)
        _uiState.update { it.copy(dragHintVisible = false) }
    }

    // ---------------------------------------------------------------- 时钟与定位

    private fun startClock() {
        if (clockJob?.isActive == true) return
        clockJob = viewModelScope.launch {
            while (isActive) {
                val trusted = trustedTimeProvider.now()
                _uiState.update { it.copy(timeMs = trusted.timeMs, timeBadge = trusted.badge()) }
                delay(tickMs)
            }
        }
    }

    fun isLocationEnabled(): Boolean = getLocationUseCase.isLocationEnabled()

    fun refreshLocation() {
        locationRefresh.update { it + 1 }
    }

    private fun observeLocation(owner: LifecycleOwner) {
        locationJob?.cancel()
        locationJob = viewModelScope.launch {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    locationRefresh.collectLatest {
                        while (isActive) {
                            fetchLocationOnce()
                            delay(LOCATION_REFRESH_MS)
                        }
                    }
                } finally {
                    locationData = null
                    _uiState.update { it.copy(locationState = LocationUiState.LOADING, locationText = "定位中…") }
                }
            }
        }
    }

    private fun locationUnavailable(): Boolean {
        val denied = !getLocationUseCase.hasPermission()
        if (!denied && isLocationEnabled()) return false
        locationData = null
        _uiState.update {
            it.copy(
                locationState = if (denied) LocationUiState.DENIED else LocationUiState.FAILED,
                locationText = if (denied) "未授权定位" else "系统定位已关闭",
            )
        }
        return true
    }

    private suspend fun fetchLocationOnce() {
        if (locationUnavailable()) return
        if (locationData == null) {
            _uiState.update { it.copy(locationState = LocationUiState.LOADING, locationText = "定位中…") }
        }
        val pair = try {
            getLocationUseCase.getLocationWithText { fix ->
                if (!locationUnavailable()) {
                    locationData = fix
                    _uiState.update { it.copy(locationState = LocationUiState.OK, locationText = fix.coordinates()) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Location request failed", e)
            null
        }
        if (locationUnavailable()) return
        locationData = pair?.first
        if (pair != null) {
            _uiState.update {
                it.copy(locationState = LocationUiState.OK, locationText = pair.second)
            }
        } else {
            _uiState.update {
                it.copy(
                    locationState = LocationUiState.FAILED,
                    locationText = "定位失败",
                )
            }
        }
    }

    fun setDeviceOrientation(orientation: OrientationHelper.DeviceOrientation) {
        deviceOrientation = orientation
    }

    // ---------------------------------------------------------------- 取景与相机

    fun startPreview(lifecycleOwner: LifecycleOwner, surfaceProvider: Preview.SurfaceProvider) {
        _uiState.update { it.copy(cameraPermissionGranted = cameraRepository.hasCameraPermission()) }
        if (!cameraRepository.hasCameraPermission()) return
        viewModelScope.launch {
            runCatching { cameraRepository.startPreview(lifecycleOwner, surfaceProvider) }
                .onFailure {
                    Logger.e(TAG, "startPreview failed", it)
                    _uiState.update { s -> s.copy(phase = CameraPhase.ERROR, errorMessage = it.message) }
                }
        }
        observeLocation(lifecycleOwner)
    }

    fun stopPreview() {
        viewModelScope.launch { runCatching { cameraRepository.stopPreview() } }
        locationJob?.cancel()
        locationJob = null
    }

    fun recoverFromError() {
        _uiState.update { it.copy(phase = CameraPhase.STARTING, errorMessage = null) }
        viewModelScope.launch { runCatching { cameraRepository.stopPreview() } }
    }

    fun setZoomRatio(ratio: Float) {
        val state = _uiState.value
        val clamped = ratio.coerceIn(state.minZoom, state.maxZoom)
        _uiState.update { it.copy(zoomRatio = clamped) }
        viewModelScope.launch(Dispatchers.IO) { runCatching { cameraRepository.setZoomRatio(clamped) } }
    }

    fun toggleFlash() {
        val next = when (_uiState.value.flashMode) {
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.OFF
            FlashMode.OFF -> FlashMode.TORCH
            FlashMode.TORCH -> FlashMode.AUTO
        }
        _uiState.update { it.copy(flashMode = next) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                cameraRepository.setFlashMode(next)
                cameraRepository.setTorchEnabled(next == FlashMode.TORCH)
            }.onFailure { Logger.w(TAG, "setFlashMode failed: ${it.message}") }
        }
    }

    fun tapToFocus(normX: Float, normY: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { cameraRepository.tapToFocus(normX, normY) }
        }
    }

    // ---------------------------------------------------------------- 拍摄

    fun capture() {
        if (!_uiState.value.canCapture) return
        if (!capturePhotoUseCase.isCaptureAvailable()) return

        val depth = saveQueueCount.incrementAndGet()
        if (depth > maxSaveQueue) {
            saveQueueCount.decrementAndGet()
            emit(CameraUiEvent.Message("保存队列已满，请稍候", isError = true))
            return
        }
        _uiState.update { it.copy(saveQueueCount = depth.coerceIn(0, maxSaveQueue)) }

        // 快门按下即冻结水印参数、位置、朝向与可信时间（成片必须与预览一致）
        locationUnavailable()
        val frozen = _uiState.value
        val frozenConfig = frozen.config
        val frozenLocation = frozen.locationText
        val frozenLocationData = locationData
        val frozenOrientation = deviceOrientation
        val frozenTrustedTime = trustedTimeProvider.now()

        beginProgress()
        processPhotoUseCase.resetState()

        viewModelScope.launch {
            captureMutex.withLock {
                val captureResult = runCatching { capturePhotoUseCase() }
                    .getOrElse { Result.failure(it) }

                captureResult.onSuccess { result ->
                    withContext(Dispatchers.Default) {
                        processSemaphore.acquireUninterruptibly()
                        try {
                            val processed = processPhotoUseCase(
                                ProcessPhotoUseCase.Params(
                                    captureResult = result,
                                    watermarkConfig = frozenConfig,
                                    locationStr = frozenLocation,
                                    locationData = frozenLocationData,
                                    deviceOrientation = frozenOrientation,
                                    trustedTime = frozenTrustedTime,
                                )
                            )
                            processed.onSuccess { uri ->
                                emit(CameraUiEvent.Saved(uri.toString()))
                            }.onFailure { error ->
                                Logger.e(TAG, "Save failed", error)
                                runCatching { result.close() }
                                emit(CameraUiEvent.Message(appContext.getString(R.string.save_failed), isError = true))
                            }
                        } catch (error: Exception) {
                            Logger.e(TAG, "Process failed", error)
                            runCatching { result.close() }
                            emit(CameraUiEvent.Message(appContext.getString(R.string.save_failed), isError = true))
                        } finally {
                            processSemaphore.release()
                            finishQueueSlot()
                        }
                    }
                }.onFailure { error ->
                    Logger.e(TAG, "Capture failed", error)
                    emit(CameraUiEvent.Message(appContext.getString(R.string.capture_failed), isError = true))
                    finishQueueSlot()
                }
            }
        }
    }

    private fun beginProgress() {
        progressJob?.cancel()
        _uiState.update {
            it.copy(isProcessing = true, progress = 0.1f, progressVisible = false, progressLabel = "正在保存")
        }
        progressJob = viewModelScope.launch {
            delay(PROGRESS_DELAY_MS)
            if (_uiState.value.isProcessing) {
                _uiState.update { it.copy(progressVisible = true) }
            }
        }
    }

    private fun finishQueueSlot() {
        val left = saveQueueCount.decrementAndGet().coerceAtLeast(0)
        progressJob?.cancel()
        progressJob = null
        _uiState.update {
            it.copy(
                saveQueueCount = left.coerceIn(0, maxSaveQueue),
                isProcessing = false,
                progress = 0f,
                progressVisible = false,
                progressLabel = "",
            )
        }
    }

    // ---------------------------------------------------------------- 最近照片

    fun setRecentPhoto(uri: String?) {
        if (!uri.isNullOrEmpty()) _uiState.update { it.copy(recentPhotoUri = uri) }
    }

    fun loadRecentPhoto() {
        viewModelScope.launch {
            if (!_uiState.value.recentPhotoUri.isNullOrEmpty()) return@launch
            runCatching { databaseRepository.getRecentPhotos(1).firstOrNull()?.uri }
                .getOrNull()
                ?.let { uri -> _uiState.update { it.copy(recentPhotoUri = uri) } }
        }
    }

    private fun emit(event: CameraUiEvent) {
        _events.tryEmit(event)
    }

    override fun onCleared() {
        clockJob?.cancel()
        locationJob?.cancel()
        progressJob?.cancel()
        viewModelScope.launch { runCatching { cameraRepository.release() } }
        super.onCleared()
    }
}

/** 一次性事件：只在 Snackbar / 导航处消费，不参与界面状态。 */
sealed interface CameraUiEvent {
    data class Saved(val uri: String) : CameraUiEvent
    data class Message(val text: String, val isError: Boolean = false) : CameraUiEvent
}
