package com.watermark.camera.ui.camera

import android.content.Context
import com.watermark.camera.data.local.WatermarkConfigDataSource
import com.watermark.camera.data.location.OfflinePoi.MAX_MATCH_AGE_MS
import com.watermark.camera.data.location.OfflinePoiStore
import android.location.Location
import android.os.SystemClock
import androidx.camera.core.Preview
import androidx.camera.core.ViewPort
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
import com.watermark.camera.data.project.WorkProject
import com.watermark.camera.data.project.WorkProjects
import com.watermark.camera.data.project.projectLabel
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
import kotlinx.coroutines.channels.Channel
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
    private val configDataSource: WatermarkConfigDataSource,
    private val getLocationUseCase: GetLocationUseCase,
    private val offlinePoi: OfflinePoiStore,
    private val trustedTimeProvider: TrustedTimeProvider,
    private val databaseRepository: DatabaseRepository,
) : ViewModel() {

    private companion object {
        const val TAG = "CameraVM"

        /** 进度条延迟显示阈值：短于 1.2s 的保存不闪一下进度条（B-02）。 */
        const val PROGRESS_DELAY_MS = 1200L

        /** 定位轮询间隔：每 20s 复核一次；开启离线店名时不长期保留旧标签。 */
        const val LOCATION_REFRESH_MS = 20_000L
    }

    private val maxSaveQueue: Int = appContext.resources.getInteger(R.integer.save_queue_max)
    private val tickMs: Long = appContext.resources.getInteger(R.integer.watermark_tick).toLong()

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val zoomUpdates = Channel<Float>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            for (target in zoomUpdates) {
                cameraRepository.setZoomRatio(target)
                // Keep preview updates ordered and discard superseded pointer positions.
                delay(16)
            }
        }
    }


    private val _events = MutableSharedFlow<CameraUiEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: Flow<CameraUiEvent> = _events.asSharedFlow()

    private val saveQueueCount = AtomicInteger(0)
    private val processSemaphore = Semaphore(1)
    private val captureMutex = Mutex()
    private val previewMutex = Mutex()

    private val projectStore = WorkProjects(appContext)
    internal val workProjects = MutableStateFlow(projectStore.load())
    internal val activeProject = MutableStateFlow<WorkProject?>(null)
    private var ungroupedConfig = _uiState.value.config

    internal fun saveWorkProject(name: String, place: String) {
        val safe = projectLabel(name)
        val current = workProjects.value
        if (safe.isBlank() || current.size >= WorkProjects.MAX_PROJECTS || current.any { it.name == safe }) {
            emit(CameraUiEvent.Message("请填写不同的项目名称，最多保存 12 个项目"))
            return
        }
        val all = projectStore.load(includeRemoved = true)
        if (all.size >= WorkProjects.MAX_RECORDS) {
            emit(CameraUiEvent.Message("项目记录已达到上限", isError = true))
            return
        }
        val entry = projectStore.preset(safe, place, _uiState.value.config.template)
        projectStore.save(listOf(entry) + all)
        workProjects.value = listOf(entry) + current
        switchWorkProject(entry)
    }

    internal fun removeWorkProject(id: String) {
        if (!projectStore.remove(id)) return
        workProjects.value = workProjects.value.filterNot { it.id == id }
        if (activeProject.value?.id == id) switchWorkProject(null)
        emit(CameraUiEvent.Message("项目已删除，照片保留在相册"))
    }

    internal fun editWorkProject(id: String, name: String, place: String) {
        val entry = projectStore.renameOrMove(id, name, place) ?: return
        workProjects.value = workProjects.value.map { if (it.id == id) entry else it }
        val before = activeProject.value?.takeIf { it.id == id } ?: return
        activeProject.value = entry
        val placeChanged = before.place != entry.place
        if (placeChanged) {
            locationData = null
            placeAnchor = null
        }
        _uiState.update { state ->
            state.copy(
                config = state.config.copy(
                    projectName = if (state.config.projectName == before.name) entry.name else state.config.projectName,
                    customTitle = if (state.config.customTitle == before.name) entry.name else state.config.customTitle,
                ),
                manualPlace = if (placeChanged) entry.place.ifBlank { null } else state.manualPlace,
                autoPlace = if (placeChanged) null else state.autoPlace,
                locationText = if (placeChanged) "定位中…" else state.locationText,
                locationState = if (placeChanged) LocationUiState.LOADING else state.locationState,
            )
        }
        if (placeChanged) refreshLocation()
    }

    internal fun switchWorkProject(project: WorkProject?) {
        if (project?.removed == true || project?.id == activeProject.value?.id) return
        if (activeProject.value == null) ungroupedConfig = _uiState.value.config
        activeProject.value = project
        // Set location and config together. A place label is never GPS evidence.
        locationData = null
        placeAnchor = null
        _uiState.update {
            it.copy(
                config = project?.applyTo(ungroupedConfig) ?: ungroupedConfig,
                manualPlace = project?.place?.ifBlank { null },
                autoPlace = null,
                locationText = "定位中…",
                locationState = LocationUiState.LOADING,
            )
        }
        refreshLocation()
    }

    private var locationData: LocationData? = null
    private var placeAnchor: LocationData? = null
    private val placePrefs = appContext.getSharedPreferences("watermark_places", Context.MODE_PRIVATE)

    private fun readRecentPlaces(): List<String> = runCatching {
        val data = org.json.JSONArray(placePrefs.getString("names_v1", "[]") ?: "[]")
        List(data.length().coerceAtMost(12)) { data.getString(it) }.filter { it.isNotBlank() }.distinct()
    }.getOrDefault(emptyList())

    fun useManualPlace(label: String) {
        val clean = label.trim().replace(Regex("[\\r\\n]+"), " ").take(48)
        if (clean.isBlank()) return
        placeAnchor = currentEvidenceFix()?.takeIf(::canMatchPlace)
        val recent = (listOf(clean) + _uiState.value.recentPlaces).distinct().take(12)
        placePrefs.edit().putString("names_v1", org.json.JSONArray(recent).toString()).apply()
        _uiState.update { it.copy(manualPlace = clean, recentPlaces = recent) }
    }

    fun clearManualPlace() {
        placeAnchor = null
        _uiState.update { it.copy(manualPlace = null) }
    }

    private fun canMatchPlace(fix: LocationData): Boolean =
        fix.accuracy?.let { it in 0f..80f } == true

    private fun currentEvidenceFix(): LocationData? = locationData?.takeIf { fix ->
        fix.elapsedRealtimeNanos?.let { SystemClock.elapsedRealtimeNanos() - it in 0L..30_000_000_000L } == true
    }

    private fun checkManualPlace(fix: LocationData) {
        if (_uiState.value.manualPlace == null || !canMatchPlace(fix)) return
        val origin = placeAnchor
        if (origin == null) {
            placeAnchor = fix
            return
        }
        val distance = FloatArray(1)
        Location.distanceBetween(origin.latitude, origin.longitude, fix.latitude, fix.longitude, distance)
        val margin = (origin.accuracy ?: 0f) + (fix.accuracy ?: 0f)
        if (distance[0] > maxOf(120f, margin * 1.5f)) {
            if (activeProject.value != null) switchWorkProject(null) else clearManualPlace()
            emit(CameraUiEvent.Message("位置已变化，请重新选择地点"))
        }
    }

    private var clockJob: Job? = null
    private var locationJob: Job? = null
    private var offlinePlaceJob: Job? = null
    private val locationRefresh = MutableStateFlow(0L)
    private var progressJob: Job? = null

    init {
        _uiState.update {
            it.copy(
                cameraPermissionGranted = cameraRepository.hasCameraPermission(),
                dragHintVisible = !UiPrefs.hintDragSeen(appContext),
                recentPlaces = readRecentPlaces(),
                autoPlaceEnabled = placePrefs.getBoolean("offline_auto_place", true),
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
            val config = configDataSource.restoreAppearance(getWatermarkConfigUseCase().getOrElse { WatermarkConfig() })
            ungroupedConfig = config
            _uiState.update { it.copy(config = activeProject.value?.applyTo(config) ?: config) }
        }
    }

    /** 统一入口：先更新界面（即时反馈），再异步落盘（不阻塞取景）。 */
    private fun updateConfig(
        persist: Boolean = true,
        transform: (WatermarkConfig) -> WatermarkConfig,
    ) {
        val updated = transform(_uiState.value.config)
        _uiState.update { it.copy(config = updated) }
        if (activeProject.value != null || !persist) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { saveWatermarkConfigUseCase(updated) }
                .onFailure { Logger.w(TAG, "save config failed: ${it.message}") }
        }
    }

    fun applyTemplate(template: WatermarkTemplate) =
        updateConfig { if (it.template.activeDesign() == template) it else it.copy(template = template) }

    fun applyTimeStyle(style: TimeStyle) = updateConfig { it.copy(timeStyle = style) }

    fun setTransparency(value: Float) {
        if (!value.isFinite()) return
        val opacity = value.coerceIn(WatermarkConfig.MIN_TRANSPARENCY, WatermarkConfig.MAX_TRANSPARENCY)
        configDataSource.rememberOpacity(opacity)
        ungroupedConfig = ungroupedConfig.copy(transparency = opacity)
        updateConfig(persist = false) { it.copy(transparency = opacity) }
    }

    fun setFontScale(value: Float) {
        if (!value.isFinite()) return
        val size = value.coerceIn(WatermarkConfig.MIN_FONT_SCALE, WatermarkConfig.MAX_FONT_SCALE)
        configDataSource.rememberSize(size)
        ungroupedConfig = ungroupedConfig.copy(fontScale = size)
        updateConfig(persist = false) { it.copy(fontScale = size) }
    }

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

    fun setOfflineAutoPlace(enabled: Boolean) {
        placePrefs.edit().putBoolean("offline_auto_place", enabled).apply()
        _uiState.update { it.copy(autoPlaceEnabled = enabled, autoPlace = null) }
        offlinePlaceJob?.cancel()
        if (enabled) refreshLocation()
    }

    private fun autoPlaceAgeMs(fix: LocationData): Long? =
        fix.elapsedRealtimeNanos?.let { (SystemClock.elapsedRealtimeNanos() - it) / 1_000_000 }

    private fun resolveOfflinePlace(fix: LocationData, request: Long) {
        if (!_uiState.value.autoPlaceEnabled) return
        offlinePlaceJob?.cancel()
        offlinePlaceJob = viewModelScope.launch {
            val name = offlinePoi.find(fix, download = true) ?: return@launch
            val age = autoPlaceAgeMs(fix) ?: return@launch
            if (request != locationRefresh.value || locationData !== fix ||
                !_uiState.value.autoPlaceEnabled || locationUnavailable() || age !in 0L..MAX_MATCH_AGE_MS)
                return@launch
            _uiState.update { it.copy(autoPlace = name) }
            delay(MAX_MATCH_AGE_MS + 1 - age)
            if (locationData === fix) _uiState.update { it.copy(autoPlace = null) }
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
                    offlinePlaceJob?.cancel()
                    locationData = null
                    if (activeProject.value == null) clearManualPlace()
                    _uiState.update { it.copy(locationState = LocationUiState.LOADING, locationText = "定位中…", autoPlace = null) }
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
                autoPlace = null,
                locationState = if (denied) LocationUiState.DENIED else LocationUiState.FAILED,
                locationText = if (denied) "未授权定位" else "系统定位已关闭",
            )
        }
        return true
    }

    private suspend fun fetchLocationOnce() {
        if (locationUnavailable()) return
        if (locationData == null) {
            _uiState.update { it.copy(locationState = LocationUiState.LOADING, locationText = "定位中…", autoPlace = null) }
        }
        offlinePlaceJob?.cancel()
        _uiState.update { it.copy(autoPlace = null) }
        val request = locationRefresh.value
        val pair = try {
            getLocationUseCase.getLocationWithText { fix ->
                if (request == locationRefresh.value && !locationUnavailable()) {
                    locationData = fix
                    checkManualPlace(fix)
                    if (request == locationRefresh.value) _uiState.update { it.copy(locationState = LocationUiState.OK, locationText = fix.coordinates()) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Location request failed", e)
            null
        }
        if (request != locationRefresh.value || locationUnavailable()) return
        locationData = pair?.first
        if (pair != null) {
            _uiState.update {
                it.copy(locationState = LocationUiState.OK, locationText = pair.second)
            }
            resolveOfflinePlace(pair.first, request)
        } else {
            _uiState.update {
                it.copy(
                    locationState = LocationUiState.FAILED,
                    locationText = "定位失败",
                )
            }
        }
    }

    fun updatePreviewRotation(rotation: Int) = cameraRepository.updatePreviewRotation(rotation)

    // ---------------------------------------------------------------- 取景与相机

    fun startPreview(
        lifecycleOwner: LifecycleOwner,
        surfaceProvider: Preview.SurfaceProvider,
        viewport: ViewPort?,
        retry: Boolean = false,
    ) {
        val granted = cameraRepository.hasCameraPermission()
        _uiState.update { it.copy(cameraPermissionGranted = granted) }
        if (!granted) return
        viewModelScope.launch {
            previewMutex.withLock {
                if (lifecycleOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) return@withLock
                _uiState.update { it.copy(phase = CameraPhase.STARTING, errorMessage = null) }
                try {
                    if (retry) cameraRepository.stopPreview()
                    cameraRepository.startPreview(lifecycleOwner, surfaceProvider, viewport).getOrThrow()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Logger.e(TAG, "startPreview failed", error)
                    _uiState.update { it.copy(phase = CameraPhase.ERROR, errorMessage = error.message) }
                }
            }
        }
        if (!retry) observeLocation(lifecycleOwner)
    }

    fun stopPreview() {
        zoomUpdates.tryReceive()
        viewModelScope.launch {
            previewMutex.withLock { cameraRepository.stopPreview() }
        }
        locationJob?.cancel()
        locationJob = null
    }

    fun setZoomRatio(ratio: Float) {
        if (!ratio.isFinite()) return
        val state = _uiState.value
        val clamped = ratio.coerceIn(state.minZoom, state.maxZoom)
        _uiState.update { it.copy(zoomRatio = clamped) }
        zoomUpdates.trySend(clamped)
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

    fun capture(targetRotation: Int) {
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
        val frozenProjectId = activeProject.value?.id
        val frozenLocationData = currentEvidenceFix()
        val frozenLocation = when {
            frozen.manualPlace != null -> frozen.watermarkLocationText
            frozenLocationData != null && frozen.locationState == LocationUiState.OK ->
                if (autoPlaceAgeMs(frozenLocationData)?.let { it in 0L..MAX_MATCH_AGE_MS } == true)
                    frozen.watermarkLocationText else frozen.locationText
            frozen.locationState == LocationUiState.DENIED ||
                frozen.locationState == LocationUiState.FAILED -> frozen.watermarkLocationText
            else -> "未获取位置"
        }
        val frozenTrustedTime = trustedTimeProvider.now()

        beginProgress()
        processPhotoUseCase.resetState()

        viewModelScope.launch {
            captureMutex.withLock {
                val captureResult = runCatching { capturePhotoUseCase(targetRotation) }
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
                                    deviceOrientation = OrientationHelper.DeviceOrientation.PORTRAIT,
                                    trustedTime = frozenTrustedTime,
                                    workProjectId = frozenProjectId,
                                )
                            )
                            processed.onSuccess { photo ->
                                val uri = photo.uri.toString()
                                _uiState.update { it.copy(recentPhotoUri = uri) }
                                emit(CameraUiEvent.Saved(uri, captureSavedWarning(photo.exifWritten, photo.indexed)))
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

/** 一次性保存、异常或提示事件，不参与取景状态。 */
sealed interface CameraUiEvent {
    data class Saved(val uri: String, val warning: String?) : CameraUiEvent
    data class Message(val text: String, val isError: Boolean = false) : CameraUiEvent
}


internal fun captureSavedWarning(exifWritten: Boolean, indexed: Boolean): String? = when {
    !exifWritten && !indexed -> "照片已存到系统相册，但未写入校验信息，应用相册可能暂不可见"
    !exifWritten -> "照片已保存，但未写入校验信息"
    !indexed -> "照片已存到系统相册，应用相册可能暂不可见"
    else -> null
}
