package com.watermark.camera.ui.camera

import androidx.compose.runtime.Immutable
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.domain.repository.FlashMode

/** 相机页三态：启动中 / 可用 / 出错（出错时给出重试入口，不弹对话框）。 */
enum class CameraPhase { STARTING, READY, ERROR }

/** 定位三态（docs/16 §5 B-11）：未授权、获取中、失败都必须有明确文案。 */
enum class LocationUiState { LOADING, OK, FAILED, DENIED }

/**
 * 相机页完整界面状态。
 *
 * 原则：一个不可变快照描述整屏，避免旧实现里 ViewModel + Fragment + 自定义 View
 * 三处各持一份导致的水印预览与成片不一致。
 */
@Immutable
data class CameraUiState(
    val phase: CameraPhase = CameraPhase.STARTING,
    val errorMessage: String? = null,
    val config: WatermarkConfig = WatermarkConfig(),
    val locationText: String = "定位中…",
    val autoPlace: String? = null,
    val autoPlaceEnabled: Boolean = true,
    val manualPlace: String? = null,
    val recentPlaces: List<String> = emptyList(),
    val locationState: LocationUiState = LocationUiState.LOADING,
    val timeMs: Long = System.currentTimeMillis(),
    val timeBadge: String = "",
    val flashMode: FlashMode = FlashMode.AUTO,
    val hasFlash: Boolean = true,
    val zoomRatio: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val isLowLight: Boolean = false,
    val saveQueueCount: Int = 0,
    val isProcessing: Boolean = false,
    val progress: Float = 0f,
    val progressVisible: Boolean = false,
    val progressLabel: String = "",
    val recentPhotoUri: String? = null,
    val cameraPermissionGranted: Boolean = false,
    val dragHintVisible: Boolean = false,
) {
    val watermarkLocationText: String get() = manualPlace?.let { "手填 · $it" } ?: autoPlace?.let { "离线 · $it" } ?: locationText
    val canCapture: Boolean get() = phase == CameraPhase.READY && !isProcessing
}
