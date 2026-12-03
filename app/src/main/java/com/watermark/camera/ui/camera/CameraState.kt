package com.watermark.camera.ui.camera

import com.watermark.camera.ui.common.UiState

/**
 * Camera operation state machine.
 *
 * States:
 * - IDLE: Initial state, camera not active.
 * - PREVIEWING: Camera preview is active, ready to capture.
 * - CAPTURING: Photo capture in progress, UI locked.
 * - PROCESSING: Image processing (watermark, EXIF) in progress.
 * - SAVING: Writing to disk in progress.
 * - ERROR: An error occurred, waiting for user acknowledgment.
 */
sealed class CameraState : UiState {

    /**
     * Initial state. Camera is not bound to any lifecycle.
     */
    data object Idle : CameraState()

    /**
     * Camera preview is active and ready for capture.
     *
     * @param zoomRatio Current zoom ratio (e.g., 1.0x, 2.5x).
     * @param flashMode Current flash mode (AUTO, ON, OFF, TORCH).
     * @param isTorchOn Whether torch (flashlight) is currently on.
     * @param isLowLight Whether environment is detected as low light.
     * @param aspectRatio Current photo aspect ratio ("4:3", "16:9", "1:1").
     * @param evValue Current exposure compensation value.
     * @param isFocusLocked Whether AE/AF is locked.
     */
    data class Previewing(
        val zoomRatio: Float = 1.0f,
        val flashMode: com.watermark.camera.domain.repository.FlashMode = com.watermark.camera.domain.repository.FlashMode.AUTO,
        val isTorchOn: Boolean = false,
        val isLowLight: Boolean = false,
        val aspectRatio: String = "4:3",
        val evValue: Float = 0.0f,
        val isFocusLocked: Boolean = false
    ) : CameraState()

    /**
     * Photo capture triggered, waiting for image to be received.
     * UI should be locked during this state.
     */
    data object Capturing : CameraState()

    /**
     * Image received, applying watermark and processing.
     *
     * @param progress Processing progress from 0 to 100.
     */
    data class Processing(
        val progress: Int = 0
    ) : CameraState()

    /**
     * Processed image is being saved to storage.
     */
    data object Saving : CameraState()

    /**
     * An error occurred during camera operation.
     *
     * @param message User-friendly error message.
     * @param recoverable Whether the error can be recovered from (return to IDLE).
     */
    data class Error(
        val message: String,
        val recoverable: Boolean = true
    ) : CameraState()
}

/**
 * Camera UI events (one-time events).
 */
sealed class CameraEvent : com.watermark.camera.ui.common.UiEvent {

    /**
     * Show a lightweight message.
     *
     * @param message text shown to the user.
     * @param isError true for failure paths (save / process / capture errors). Errors are shown
     *   as a Snackbar so they are noticed even when a toast would be missed, per the audit
     *   finding that all feedback used to be silently swallowed.
     */
    data class ShowToast(
        val message: String,
        val isError: Boolean = false
    ) : CameraEvent()

    /**
     * Navigate to photo detail screen.
     */
    data class NavigateToDetail(val photoUri: String) : CameraEvent()

    /**
     * Request camera permission.
     */
    data object RequestCameraPermission : CameraEvent()

    /**
     * Request location permission.
     */
    data object RequestLocationPermission : CameraEvent()

    /**
     * Play shutter sound or visual feedback.
     */
    data object ShutterFeedback : CameraEvent()

    /** Short haptic on capture (10ms). */
    data object CaptureHaptic : CameraEvent()

    /** Blink gallery button once — save succeeded (no toast). */
    data object GalleryFlash : CameraEvent()

    /** 一张照片处理并保存完成（规范 §4.13：角标对勾 600ms 后消失）。 */
    data object PhotoSaved : CameraEvent()

    /** 保存或拍照失败：Snackbar 带「重试」，常驻到用户处理。 */
    data class SaveFailed(val message: String) : CameraEvent()

    /** 保存队列已满：内圆禁用 + 一次轻提示「正在保存，请稍候」。 */
    data object QueueFull : CameraEvent()

    data object RequestRebind : CameraEvent()
}
