package com.watermark.camera.ui.viewer

import androidx.compose.runtime.Immutable
import com.watermark.camera.domain.repository.PhotoMetadata

/** 证据校验结果的四态展示（B-15）：校验中、通过、不通过、无法校验。 */
sealed interface VerificationUi {
    data object Checking : VerificationUi
    data object Unverified : VerificationUi
    data class Authentic(val detail: String) : VerificationUi
    data class Tampered(val reason: String) : VerificationUi
    data class Failed(val reason: String) : VerificationUi
}

@Immutable
data class PhotoViewerUiState(
    val uri: String = "",
    val filePath: String? = null,
    val fileName: String = "",
    val timestamp: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val metadata: PhotoMetadata? = null,
    val verification: VerificationUi = VerificationUi.Checking,
    val isLoading: Boolean = true,
    val missing: Boolean = false,
    val chromeVisible: Boolean = true,
    val isDeleting: Boolean = false,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    val pageStep: Int = 0,
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height else 3f / 4f
}

sealed interface PhotoViewerUiEvent {
    data class Message(val text: String, val isError: Boolean = false) : PhotoViewerUiEvent
    data class Deleted(val uri: String) : PhotoViewerUiEvent
}
