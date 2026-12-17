package com.watermark.camera.ui.gallery

import androidx.compose.runtime.Immutable

/** 相册格子里的一条（只保留界面需要的字段，不把实体泄漏到 Compose 层）。 */
@Immutable
data class GalleryItem(
    val uri: String,
    val filePath: String?,
    val fileName: String,
    val timestamp: Long,
    val width: Int,
    val height: Int,
)

@Immutable
data class GalleryUiState(
    val items: List<GalleryItem> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val totalCount: Int = 0,
    val columns: Int = 3,
    val dateFilter: GalleryDateFilter = GalleryDateFilter.ALL,
    val projectId: String? = null,
    val selectionMode: Boolean = false,
    val selectedUris: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = !isLoading && items.isEmpty()
    val selectedCount: Int get() = selectedUris.size
    val allSelected: Boolean get() = items.isNotEmpty() && selectedUris.size == items.size
}

sealed interface GalleryUiEvent {
    data class OpenViewer(val uri: String) : GalleryUiEvent
    data class SendToCollage(val uris: List<String>) : GalleryUiEvent
    data class Message(val text: String, val isError: Boolean = false) : GalleryUiEvent
}
