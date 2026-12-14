package com.watermark.camera.ui.collage

import androidx.compose.runtime.Immutable
import com.watermark.camera.data.collage.CollageTemplate

@Immutable
data class CollageUiState(
    val photoPaths: List<String> = emptyList(),
    val template: CollageTemplate = CollageTemplate.Grid4,
    val projectText: String = "",
    val locationText: String = "",
    val spacingDp: Float = 4f,
    val cornerDp: Float = 0f,
    val isGenerating: Boolean = false,
    val progress: Float = 0f,
    val progressLabel: String = "",
    val resultUri: String? = null,
    val error: String? = null,
) {
    val canGenerate: Boolean get() = countSatisfied && !isGenerating
    val requiredCount: Int get() = template.minimumPhotos
    val usedCount: Int get() = minOf(photoPaths.size, template.maxPhotos)
    val countSatisfied: Boolean get() = photoPaths.size >= requiredCount
    val hasResult: Boolean get() = !resultUri.isNullOrEmpty()
}

internal val CollageTemplate.minimumPhotos: Int
    get() = if (this == CollageTemplate.VerticalLong) 2 else maxPhotos

sealed interface CollageUiEvent {
    data class Saved(val uri: String) : CollageUiEvent
    data class Message(val text: String, val isError: Boolean = false) : CollageUiEvent
}
