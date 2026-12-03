package com.watermark.camera.ui.camera

import androidx.camera.core.Preview
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.model.TimeStyle
import com.watermark.camera.util.OrientationHelper
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.time.TrustedTimeProvider
import com.watermark.camera.domain.model.TrustedTime
import com.watermark.camera.domain.repository.CameraRepository
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.usecase.CapturePhotoUseCase
import com.watermark.camera.domain.usecase.GetLocationUseCase
import com.watermark.camera.domain.usecase.GetWatermarkConfigUseCase
import com.watermark.camera.domain.usecase.SaveWatermarkConfigUseCase
import com.watermark.camera.domain.usecase.ProcessPhotoUseCase
import com.watermark.camera.ui.common.BaseViewModel
import com.watermark.camera.util.Logger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject

/**
 * ViewModel for the camera screen.
 *
 * Manages camera state, watermark configuration, and photo capture flow.
 * Bridges UI interactions with CameraRepository and UseCases.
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
    private val databaseRepository: DatabaseRepository
) : BaseViewModel<CameraState, CameraEvent>() {

    companion object {
        private const val TAG = "CameraVM"
    }

    /** 两次拍照最小间隔（规范 §4.12：200ms），来自 integers。 */
    private val minShutterIntervalMs: Long =
        appContext.resources.getInteger(com.watermark.camera.R.integer.shutter_min_interval).toLong()

    /** 保存队列上限（规范 §4.12：10）。 */
    private val maxSaveQueue: Int =
        appContext.resources.getInteger(com.watermark.camera.R.integer.save_queue_max)

    /** 队列告警阈值（规范 §4.12：8）。 */
    private val warnSaveQueue: Int =
        appContext.resources.getInteger(com.watermark.camera.R.integer.save_queue_warn)

    override val _uiState = MutableStateFlow<CameraState>(CameraState.Idle)

    /** Chinese location for watermark overlay (updated by continuous sampling). */
    private val _locationDisplay = MutableStateFlow("定位中…")
    val locationDisplay: kotlinx.coroutines.flow.StateFlow<String> = _locationDisplay

    enum class LocationState { LOADING, OK, FAILED, DENIED }

    /** 定位三态：卡片与顶栏状态胶囊据此显示（规范 §4.5 / §4.9）。 */
    private val _locationState = MutableStateFlow(LocationState.LOADING)
    val locationState: kotlinx.coroutines.flow.StateFlow<LocationState> = _locationState

    /** 最近一张照片，用于相机页左下缩略图。 */
    private val _recentPhotoUri = MutableStateFlow<String?>(null)
    val recentPhotoUri: kotlinx.coroutines.flow.StateFlow<String?> = _recentPhotoUri

    /**
     * Latest raw fix (lat/lng/altitude/accuracy/provider/constellations).
     * Frozen at shutter time and written to EXIF GPS + Room so the photo carries
     * verifiable coordinates, not just the address text shown on the watermark.
     */
    private val _locationData = MutableStateFlow<com.watermark.camera.domain.repository.LocationData?>(null)
    /** 当前镜头朝向，默认后置；切换后按同一预览面重绑（规范 §4 镜头切换）。 */
    private var lensFacing: Int = androidx.camera.core.CameraSelector.LENS_FACING_BACK

    /** 切换前后摄像头。 */
    fun switchCamera() {
        lensFacing = if (lensFacing == androidx.camera.core.CameraSelector.LENS_FACING_BACK) {
            androidx.camera.core.CameraSelector.LENS_FACING_FRONT
        } else {
            androidx.camera.core.CameraSelector.LENS_FACING_BACK
        }
        val owner = lastLifecycleOwner ?: return
        val surface = lastPreviewSurface ?: return
        viewModelScope.launch {
            runCatching { cameraRepository.stopPreview() }
            startPreview(owner, surface)
            Logger.i(TAG, "Camera lens switched to $lensFacing")
        }
    }
    val locationData: kotlinx.coroutines.flow.StateFlow<com.watermark.camera.domain.repository.LocationData?> = _locationData

    private val _watermarkConfigDisplay = MutableStateFlow(WatermarkConfig())
    val watermarkConfigDisplay: kotlinx.coroutines.flow.StateFlow<WatermarkConfig> = _watermarkConfigDisplay

    /**
     * Trusted-time state for the watermark badge (requirement R2).
     * [TrustedTime.timeMs] is what gets burned into the photo; [TrustedTime.source] tells the
     * user whether that value is anchored to a network clock or merely projected offline.
     */
    private val _trustedTime = MutableStateFlow<TrustedTime?>(null)
    val trustedTime: kotlinx.coroutines.flow.StateFlow<TrustedTime?> = _trustedTime

    /** Human-readable badge, e.g. "可信时间" / "离线推算 09:14" / "设备时间". */
    val timeBadge: kotlinx.coroutines.flow.StateFlow<String> =
        _trustedTime.map { t ->
            if (t == null) ""
            else t.badge(
                if (t.lastSyncAtMs > 0L) {
                    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date(t.lastSyncAtMs))
                } else ""
            )
        }.stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            ""
        )

    @Volatile private var timeSyncStarted = false

    /**
     * Kick off network time sync + periodic refresh once per ViewModel lifetime.
     * Failures are silent: [TrustedTimeProvider.now] falls back to the offline anchor or the
     * device clock so the shutter never blocks on the network.
     */
    private fun startTrustedTimeSync() {
        _trustedTime.value = trustedTimeProvider.now()
        if (timeSyncStarted) return
        timeSyncStarted = true
        viewModelScope.launch {
            try {
                _trustedTime.value = trustedTimeProvider.syncNow()
            } catch (e: Exception) {
                Logger.w(TAG, "time sync failed: ${e.message}")
            }
        }
        trustedTimeProvider.startPeriodicSync(viewModelScope)
        viewModelScope.launch {
            while (isActive) {
                _trustedTime.value = trustedTimeProvider.now()
                delay(15_000L)
            }
        }
    }

    /** Re-read the clock right before drawing the watermark and return the frozen value. */
    private fun freezeTrustedTime(): TrustedTime {
        val t = trustedTimeProvider.now()
        _trustedTime.value = t
        return t
    }

    private var locationSampleJob: Job? = null

    private val saveQueueCount = AtomicInteger(0)
    /** Occupied slots 0..MAX_SAVE_QUEUE for left-side meter (accepted+processing). */
    private val _saveQueueDepth = MutableStateFlow(0)
    val saveQueueDepth: kotlinx.coroutines.flow.StateFlow<Int> = _saveQueueDepth
    val queueWarnThreshold: Int get() = warnSaveQueue
    val queueMax: Int get() = maxSaveQueue
    /** Max concurrent watermark/encode workers. 5 路并存在中低端机上容易 OOM（审计 E1）。 */
    private val processSemaphore = Semaphore(3)
    /** Serialize CameraX capture (hardware is single-shot). */
    private val captureMutex = Mutex()
    @Volatile private var lastAcceptedShutterMs = 0L

    @Volatile
    private var currentDeviceOrientation: OrientationHelper.DeviceOrientation =
        OrientationHelper.DeviceOrientation.PORTRAIT

    fun setDeviceOrientation(orientation: OrientationHelper.DeviceOrientation) {
        currentDeviceOrientation = orientation
    }
    private var lastLifecycleOwner: LifecycleOwner? = null
    private var lastPreviewSurface: Preview.SurfaceProvider? = null

    /**
     * Start camera preview.
     *
     * @param lifecycleOwner The fragment's lifecycle owner.
     * @param previewSurface The PreviewView's surface provider.
     */
    fun startPreview(
        lifecycleOwner: LifecycleOwner,
        previewSurface: Preview.SurfaceProvider
    ) {
        lastLifecycleOwner = lifecycleOwner
        lastPreviewSurface = previewSurface
        viewModelScope.launch {
            val result = cameraRepository.startPreview(
                lifecycleOwner = lifecycleOwner,
                previewSurface = previewSurface,
                lensFacing = lensFacing
            )
            result.onSuccess {
                val flashMode = (_uiState.value as? CameraState.Previewing)?.flashMode
                    ?: com.watermark.camera.domain.repository.FlashMode.AUTO
                cameraRepository.setAspectRatio("4:3")
                cameraRepository.setFlashMode(flashMode)
                startLowLightMonitoring()
                startLocationSampling()
                reloadWatermarkConfig()
                startTrustedTimeSync()
                updateState { CameraState.Previewing(flashMode = flashMode, aspectRatio = "4:3") }
            }.onFailure { e ->
                updateState { CameraState.Error("相机启动失败: ${e.message}", recoverable = true) }
            }
        }
    }

    /**
     * Stop camera preview.
     */
    fun stopPreview() {
        viewModelScope.launch {
            cameraRepository.stopPreview()
            updateState { CameraState.Idle }
        }
    }

    /**
     * Initialize camera preview (legacy method for onResume).
     */
    fun initializeCamera() {
        // Called from onResume; actual binding happens in startPreview
        if (_uiState.value is CameraState.Idle) {
            // Will be bound when Fragment calls startPreview
        }
    }

    /**
     * Trigger photo capture.
     * State transition: PREVIEWING -> CAPTURING -> PROCESSING -> SAVING -> PREVIEWING.
     */


    private val _torchOn = MutableStateFlow(false)
    val torchOn: kotlinx.coroutines.flow.StateFlow<Boolean> = _torchOn

    fun toggleTorch() {
        viewModelScope.launch {
            val next = !_torchOn.value
            val result = cameraRepository.setTorchEnabled(next)
            result.onSuccess {
                _torchOn.value = next
                // Keep flash mode in sync for state
                if (next) {
                    cameraRepository.setFlashMode(com.watermark.camera.domain.repository.FlashMode.TORCH)
                } else {
                    cameraRepository.setFlashMode(com.watermark.camera.domain.repository.FlashMode.OFF)
                }
                sendEvent(CameraEvent.ShowToast(if (next) "补光灯已开启" else "补光灯已关闭"))
            }.onFailure { e ->
                Logger.e(TAG, "torch failed", e)
                sendEvent(CameraEvent.ShowToast("补光灯不可用", isError = true))
            }
        }
    }

    fun setTorch(on: Boolean) {
        viewModelScope.launch {
            cameraRepository.setTorchEnabled(on).onSuccess {
                _torchOn.value = on
            }
        }
    }

    /**
     * 请求拍照（规范 §4.12）。
     *
     * 同步判断最小间隔与队列上限并立即返回是否受理：
     * 界面据此决定是否播放按压、闪白与触感，避免「没拍到却给了反馈」。
     */
    fun requestCapture(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastAcceptedShutterMs < minShutterIntervalMs) return false
        if (saveQueueCount.get() >= maxSaveQueue) {
            _saveQueueDepth.value = maxSaveQueue
            sendEvent(CameraEvent.QueueFull)
            return false
        }
        lastAcceptedShutterMs = now
        val depth = saveQueueCount.incrementAndGet()
        if (depth > maxSaveQueue) {
            saveQueueCount.decrementAndGet()
            _saveQueueDepth.value = maxSaveQueue
            sendEvent(CameraEvent.QueueFull)
            return false
        }
        _saveQueueDepth.value = depth.coerceIn(0, maxSaveQueue)

        val frozenConfig = _watermarkConfigDisplay.value
        val frozenLocation = _locationDisplay.value
        val frozenLocationData = _locationData.value
        val frozenOrientation = currentDeviceOrientation
        // 快门按下时冻结可信时间，而不是处理完成后取时
        val frozenTrustedTime = freezeTrustedTime()

        viewModelScope.launch {
            captureMutex.withLock {
                try {
                    val result = capturePhotoUseCase()
                    result.onSuccess { captureResult ->
                        viewModelScope.launch(Dispatchers.Default) {
                            processSemaphore.acquireUninterruptibly()
                            try {
                                val processResult = processPhotoUseCase(
                                    ProcessPhotoUseCase.Params(
                                        captureResult = captureResult,
                                        watermarkConfig = frozenConfig,
                                        locationStr = frozenLocation,
                                        locationData = frozenLocationData,
                                        deviceOrientation = frozenOrientation,
                                        trustedTime = frozenTrustedTime
                                    )
                                )
                                processResult.onSuccess {
                                    sendEvent(CameraEvent.PhotoSaved)
                                }.onFailure { e ->
                                    Logger.e(TAG, "Save failed", e)
                                    try { captureResult.close() } catch (_: Exception) {}
                                    sendEvent(
                                        CameraEvent.SaveFailed(
                                            appContext.getString(com.watermark.camera.R.string.save_failed)
                                        )
                                    )
                                }
                            } catch (e: Exception) {
                                Logger.e(TAG, "Process failed", e)
                                try { captureResult.close() } catch (_: Exception) {}
                                sendEvent(
                                    CameraEvent.SaveFailed(
                                        appContext.getString(com.watermark.camera.R.string.save_failed)
                                    )
                                )
                            } finally {
                                processSemaphore.release()
                                val left = saveQueueCount.decrementAndGet().coerceAtLeast(0)
                                _saveQueueDepth.value = left.coerceIn(0, maxSaveQueue)
                            }
                        }
                    }.onFailure { e ->
                        Logger.e(TAG, "Capture failed", e)
                        val left = saveQueueCount.decrementAndGet().coerceAtLeast(0)
                        _saveQueueDepth.value = left.coerceIn(0, maxSaveQueue)
                        sendEvent(
                            CameraEvent.SaveFailed(
                                appContext.getString(com.watermark.camera.R.string.capture_failed)
                            )
                        )
                    }
                } catch (e: Exception) {
                    Logger.e(TAG, "Capture exception", e)
                    val left = saveQueueCount.decrementAndGet().coerceAtLeast(0)
                    _saveQueueDepth.value = left.coerceIn(0, maxSaveQueue)
                }
            }
        }
        return true
    }


    /** 相机页在保存成功后记录最近一张照片，用于左下缩略图。 */
    fun setRecentPhoto(uri: String?) {
        if (uri != null) _recentPhotoUri.value = uri
    }

    /**
     * 启动时回填最近一张照片。
     *
     * 否则重开应用后左下角会显示「还没有照片」，而相册里明明有照片——这是误导性的空状态。
     */
    fun loadRecentPhoto() {
        viewModelScope.launch {
            if (!_recentPhotoUri.value.isNullOrEmpty()) return@launch
            runCatching {
                databaseRepository.getRecentPhotos(1).firstOrNull()?.uri
            }.getOrNull()?.let { _recentPhotoUri.value = it }
        }
    }

    fun setZoomRatio(ratio: Float) {
        viewModelScope.launch {
            val result = cameraRepository.setZoomRatio(ratio)
            result.onSuccess {
                val currentState = _uiState.value
                if (currentState is CameraState.Previewing) {
                    updateState { currentState.copy(zoomRatio = cameraRepository.getCurrentZoomRatio()) }
                }
            }
        }
    }

    /**
     * Cycle through flash modes: AUTO -> ON -> OFF -> TORCH -> AUTO.
     */
    fun setFlashMode(mode: com.watermark.camera.domain.repository.FlashMode) {
        viewModelScope.launch {
            val currentState = _uiState.value
            if (currentState !is CameraState.Previewing) return@launch
            cameraRepository.setFlashMode(mode)
            updateState {
                currentState.copy(
                    flashMode = mode,
                    isTorchOn = mode == com.watermark.camera.domain.repository.FlashMode.TORCH
                )
            }
        }
    }

    fun setImageSizePreset(preset: Int) {
        // 0=small 1=medium 2=large — stored for pipeline; applied next process
        imageSizePreset = preset.coerceIn(0, 2)
    }

    fun setAntiFakeWatermark(enabled: Boolean) {
        antiFakeEnabled = enabled
    }

    @Volatile var imageSizePreset: Int = 1
        private set
    @Volatile var antiFakeEnabled: Boolean = false
        private set

    fun cycleFlashMode() {
        // 规范 §4.3：关 → 自动 → 开 → 关，循环不含常亮
        viewModelScope.launch {
            val currentState = _uiState.value
            if (currentState !is CameraState.Previewing) return@launch

            val nextMode = when (currentState.flashMode) {
                com.watermark.camera.domain.repository.FlashMode.OFF ->
                    com.watermark.camera.domain.repository.FlashMode.AUTO
                com.watermark.camera.domain.repository.FlashMode.AUTO ->
                    com.watermark.camera.domain.repository.FlashMode.ON
                else -> com.watermark.camera.domain.repository.FlashMode.OFF
            }
            cameraRepository.setTorchEnabled(false)
            cameraRepository.setFlashMode(nextMode)
            _torchOn.value = false
            updateState { currentState.copy(flashMode = nextMode, isTorchOn = false) }
        }
    }

    /**
     * Turn on flash (used by low-light warning button).
     */
    fun turnOnFlash() {
        viewModelScope.launch {
            val currentState = _uiState.value
            if (currentState !is CameraState.Previewing) return@launch
            cameraRepository.setFlashMode(com.watermark.camera.domain.repository.FlashMode.ON)
            updateState { currentState.copy(flashMode = com.watermark.camera.domain.repository.FlashMode.ON, isLowLight = false) }
        }
    }

    /**
     * Start periodic low-light monitoring.
     */

    /**
     * Continuous location sampling until success or 10s timeout.
     * Updates [locationDisplay] with Chinese address (not lat/lng).
     */

    fun updateWatermarkDrag(normX: Float, normY: Float, position: WatermarkPosition) {
        // Update display flow immediately so shutter freeze sees latest drag
        val live = _watermarkConfigDisplay.value.copy(
            position = position,
            customX = normX.coerceIn(0f, 1f),
            customY = normY.coerceIn(0f, 1f),
            showLocation = true,
            
        )
        _watermarkConfigDisplay.value = live
        viewModelScope.launch(Dispatchers.IO) {
            val current = getWatermarkConfigUseCase().getOrDefault(WatermarkConfig())
            val updated = current.copy(
                position = position,
                customX = normX.coerceIn(0f, 1f),
                customY = normY.coerceIn(0f, 1f)
            )
            saveWatermarkConfigUseCase(updated)
            _watermarkConfigDisplay.value = updated
        }
    }

    fun updateWatermarkPosition(position: WatermarkPosition) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = getWatermarkConfigUseCase().getOrDefault(WatermarkConfig())
            val updated = current.copy(position = position)
            saveWatermarkConfigUseCase(updated)
            _watermarkConfigDisplay.value = updated
        }
    }


    /**
     * Apply template from camera bottom strip; persist and refresh preview flow.
     */

    fun applyTimeStyle(style: TimeStyle) {
        viewModelScope.launch {
            val current = getWatermarkConfigUseCase().getOrDefault(WatermarkConfig())
            val updated = current.copy(timeStyle = style, showLocation = true)
            saveWatermarkConfigUseCase(updated)
            _watermarkConfigDisplay.value = updated
        }
    }

    fun applyConfigFromPicker(config: WatermarkConfig) {
        val updated = config.copy(showLocation = true)
        // Sync UI immediately so preview/shutter match selection (don't wait for disk)
        _watermarkConfigDisplay.value = updated
        viewModelScope.launch {
            saveWatermarkConfigUseCase(updated)
        }
    }

    fun applyTemplate(template: WatermarkTemplate) {
        viewModelScope.launch {
            val current = getWatermarkConfigUseCase().getOrDefault(WatermarkConfig())
            val updated = current.copy(
                template = template,
                showLocation = true,
                
            )
            saveWatermarkConfigUseCase(updated)
            _watermarkConfigDisplay.value = updated
        }
    }

    /**
     * Push live overlay config into display flow (used during drag / before shutter).
     */
    fun applyLiveOverlayConfig(config: WatermarkConfig) {
        _watermarkConfigDisplay.value = config.copy(showLocation = true)
    }

    fun reloadWatermarkConfig() {
        viewModelScope.launch(Dispatchers.IO) {
            var cfg = getWatermarkConfigUseCase().getOrDefault(WatermarkConfig())
            // Ensure location line is enabled for preview/save consistency
            if (!cfg.showLocation) {
                cfg = cfg.copy(showLocation = true)
                saveWatermarkConfigUseCase(cfg)
            }
            _watermarkConfigDisplay.value = cfg.copy(showLocation = true)
        }
    }

    /** Re-apply settings + kick location when returning to camera. */
    fun onReturnToCamera() {
        reloadWatermarkConfig()
        startLocationSampling()
    }

    private fun startLocationSampling() {
        locationSampleJob?.cancel()
        locationSampleJob = viewModelScope.launch(Dispatchers.IO) {
            // Always re-fetch on open / return
            // 定位三态之一：未授权时直接把状态写在水印卡片上，而不是一直「定位中…」
            if (!getLocationUseCase.hasPermission()) {
                _locationDisplay.value = "未授权定位"
                _locationState.value = LocationState.DENIED
                return@launch
            }
            _locationDisplay.value = "定位中…"
            _locationState.value = LocationState.LOADING
            val firstDeadline = System.currentTimeMillis() + 10_000L
            var gotFix = false
            // First fix within 10s
            while (isActive && System.currentTimeMillis() < firstDeadline && !gotFix) {
                val fix = getLocationUseCase.getLocationWithText(timeoutMs = 2_000L)
                if (fix != null && fix.second.isNotBlank()) {
                    _locationData.value = fix.first
                    _locationDisplay.value = fix.second
                    _locationState.value = LocationState.OK
                    gotFix = true
                    Logger.i(TAG, "Location fixed: ${fix.first.latitude},${fix.first.longitude} @${fix.first.provider} -> ${fix.second}")
                } else {
                    delay(400L)
                }
            }
            if (!gotFix && (_locationDisplay.value == "定位中…" || _locationDisplay.value.isBlank())) {
                _locationDisplay.value = "定位失败"
                _locationState.value = LocationState.FAILED
            }
            // Keep refreshing every 20s while preview is active
            while (isActive) {
                delay(20_000L)
                val fix = getLocationUseCase.getLocationWithText(timeoutMs = 2_000L)
                if (fix != null && fix.second.isNotBlank()) {
                    _locationData.value = fix.first
                    _locationDisplay.value = fix.second
                    _locationState.value = LocationState.OK
                }
            }
        }
    }

    private fun startLowLightMonitoring() {
        viewModelScope.launch {
            while (true) {
                val currentState = _uiState.value
                if (currentState !is CameraState.Previewing) break
                val isLowLight = cameraRepository.isLowLight()
                if (isLowLight != currentState.isLowLight) {
                    updateState { currentState.copy(isLowLight = isLowLight) }
                }
                kotlinx.coroutines.delay(2000) // Check every 2 seconds
            }
        }
    }

    /**
     * Get minimum zoom ratio.
     */
    fun getMinZoomRatio(): Float = cameraRepository.getMinZoomRatio()

    /** 设备是否有补光灯；没有时界面隐藏该按钮（规范 §8）。 */
    fun hasFlashUnit(): Boolean = cameraRepository.hasFlashUnit()

    /**
     * Get maximum zoom ratio.
     */
    fun getMaxZoomRatio(): Float = cameraRepository.getMaxZoomRatio()

    /**
     * Handle tap to focus.
     *
     * @param x Normalized x coordinate (0.0 to 1.0).
     * @param y Normalized y coordinate (0.0 to 1.0).
     */
    fun tapToFocus(x: Float, y: Float) {
        viewModelScope.launch {
            cameraRepository.tapToFocus(x, y)
        }
    }

    /**
     * Toggle AE/AF lock.
     */
    fun toggleFocusLock() {
        viewModelScope.launch {
            val currentState = _uiState.value
            if (currentState !is CameraState.Previewing) return@launch

            val isLocked = currentState.isFocusLocked
            val result = if (isLocked) {
                cameraRepository.unlockFocusExposure()
            } else {
                cameraRepository.lockFocusExposure()
            }

            result.onSuccess {
                updateState {
                    currentState.copy(isFocusLocked = !isLocked)
                }
                sendEvent(CameraEvent.ShowToast(if (isLocked) "AE/AF 已解锁" else "AE/AF 已锁定"))
            }
        }
    }

    /**
     * Set exposure compensation.
     *
     * @param evValue Exposure value (-2.0 to +2.0).
     */
    fun setExposureCompensation(evValue: Float) {
        viewModelScope.launch {
            val currentState = _uiState.value
            if (currentState !is CameraState.Previewing) return@launch

            cameraRepository.setExposureCompensation(evValue).onSuccess {
                updateState { currentState.copy(evValue = evValue) }
            }
        }
    }

    /**
     * Cycle through aspect ratios: 4:3 -> 16:9 -> 1:1 -> 4:3.
     */
    fun cycleAspectRatio() {
        // Product: fixed 4:3 only — ignore manual ratio switching
        /* suppressed */ Unit
        val currentState = _uiState.value
        if (currentState is CameraState.Previewing && currentState.aspectRatio != "4:3") {
            updateState { currentState.copy(aspectRatio = "4:3") }
        }
    }

    /**
     * Handle camera error.
     */
    fun onCameraError(message: String, recoverable: Boolean = true) {
        updateState { CameraState.Error(message, recoverable) }
    }

    /**
     * Recover from error state back to idle.
     */
    fun recoverFromError() {
        val currentState = _uiState.value
        if (currentState is CameraState.Error && currentState.recoverable) {
            updateState { CameraState.Idle }
            initializeCamera()
        }
    }

    /**
     * Clean up when camera is no longer needed.
     */
    fun releaseCamera() {
        cameraRepository.release()
        updateState { CameraState.Idle }
    }

    /**
     * Called when ViewModel is about to be destroyed.
     * Shuts down the camera executor to prevent memory leaks.
     */
    override fun onCleared() {
        super.onCleared()
        (cameraRepository as? com.watermark.camera.data.repository.CameraRepositoryImpl)?.shutdown()
            ?: cameraRepository.release()
        Logger.i(TAG, "CameraViewModel cleared")
    }
}
