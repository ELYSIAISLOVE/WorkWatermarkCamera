package com.watermark.camera.ui.collage

import androidx.compose.runtime.Immutable
import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageTemplate

@Immutable
data class CollageUiState(
    val photoPaths: List<String> = emptyList(),
    val template: CollageTemplate = CollageTemplate.Dense,
    val projectText: String = "",
    val locationText: String = "",
    val spacingDp: Float = 2f,
    val cornerDp: Float = 0f,
    val isGenerating: Boolean = false,
    val isImporting: Boolean = false,
    val progress: Float = 0f,
    val progressLabel: String = "",
    val resultUri: String? = null,
    val error: String? = null,
    val frame: CollageFrame = CollageFrame.PLAIN,
    val heading: CollageHeading = CollageHeading(),
    val turns: Map<String, Int> = emptyMap(),
    val resumePrompt: Boolean = false,
    val selectedPath: String? = null,
) {
    val canGenerate: Boolean get() = countSatisfied && !isGenerating && !isImporting
    val requiredCount: Int get() = template.minimumPhotos
    val usedCount: Int get() = photoPaths.size
    val countSatisfied: Boolean get() = template.fitsPhotoCount(photoPaths.size)
    val hasResult: Boolean get() = !resultUri.isNullOrEmpty()
}

sealed interface CollageUiEvent {
    data class Saved(val uri: String) : CollageUiEvent
    data class Message(val text: String, val isError: Boolean = false) : CollageUiEvent
}

/** Replacing a source changes the selected identity (if selected), but never its slot. */
internal fun CollageUiState.replacePhoto(old: String, new: String): CollageUiState {
    val index = photoPaths.indexOf(old)
    if (index < 0 || new in photoPaths || new.isBlank()) return this
    val paths = photoPaths.toMutableList().apply { this[index] = new }
    return copy(photoPaths = paths, turns = turns - old, selectedPath = if (selectedPath == old) new else selectedPath)
}
