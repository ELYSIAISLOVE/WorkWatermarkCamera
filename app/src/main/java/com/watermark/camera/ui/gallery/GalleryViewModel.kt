package com.watermark.camera.ui.gallery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.data.local.PhotoEntity
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.repository.StorageRepository
import com.watermark.camera.ui.common.PhotoLocator
import com.watermark.camera.util.Logger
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
 * 相册页 ViewModel（docs/16 §4 P-04）。
 *
 * 分页策略与 v3 一致（每页 60），Room 仍是唯一事实来源（审计 C3）。
 */
@HiltViewModel
class GalleryViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val databaseRepository: DatabaseRepository,
    private val storageRepository: StorageRepository,
) : ViewModel() {

    private companion object {
        const val TAG = "GalleryVM"
        const val PAGE_SIZE = 60
        const val PREFS = "gallery_ui"
        const val KEY_COLUMNS = "grid_columns"
        const val COLUMNS_AUTO = 0
        const val DEFAULT_COLUMNS = 3
        const val MAX_COLUMNS = 8
    }

    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        GalleryUiState(
            columns = (prefs.getInt(KEY_COLUMNS, COLUMNS_AUTO)).let {
                if (it in 2..MAX_COLUMNS) it else DEFAULT_COLUMNS
            },
        )
    )
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<GalleryUiEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: Flow<GalleryUiEvent> = _events.asSharedFlow()

    private var loadedCount = 0

    init {
        refresh()
    }

    fun onViewerDeleted(uri: String) {
        if (_uiState.value.items.none { it.uri == uri }) return
        loadedCount = (loadedCount - 1).coerceAtLeast(0)
        _uiState.update { state ->
            state.copy(
                items = state.items.filterNot { it.uri == uri },
                totalCount = (state.totalCount - 1).coerceAtLeast(0),
            )
        }
        if (_uiState.value.hasMore) loadMore()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                val page = withContext(Dispatchers.IO) { databaseRepository.getPage(PAGE_SIZE, 0) }
                val total = withContext(Dispatchers.IO) { databaseRepository.getPhotoCount() }
                // uri -> 可解码文件路径的翻译要读 MediaStore，放到 IO 线程做
                val items = withContext(Dispatchers.IO) { page.map { it.toItem() } }
                loadedCount = page.size
                _uiState.update { state ->
                    state.copy(
                        items = items,
                        isLoading = false,
                        isLoadingMore = false,
                        hasMore = page.size == PAGE_SIZE,
                        totalCount = total,
                        // 刷新后剔除已经不存在的选中项
                        selectedUris = state.selectedUris.intersect(items.map { i -> i.uri }.toSet()),
                    )
                }
            }.onFailure { error ->
                Logger.e(TAG, "refresh failed", error)
                _uiState.update { it.copy(isLoading = false) }
                emit(GalleryUiEvent.Message("读取相册失败", isError = true))
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            runCatching {
                val page = withContext(Dispatchers.IO) { databaseRepository.getPage(PAGE_SIZE, loadedCount) }
                page to withContext(Dispatchers.IO) { page.map { entity -> entity.toItem() } }
            }.onSuccess { (page, newItems) ->
                loadedCount += page.size
                _uiState.update {
                    it.copy(
                        items = it.items + newItems,
                        isLoadingMore = false,
                        hasMore = page.size == PAGE_SIZE,
                    )
                }
            }.onFailure { error ->
                Logger.e(TAG, "loadMore failed", error)
                _uiState.update { it.copy(isLoadingMore = false, hasMore = false) }
                emit(GalleryUiEvent.Message("加载更多失败", isError = true))
            }
        }
    }

    fun open(uri: String) {
        if (_uiState.value.selectionMode) {
            toggleSelection(uri)
            return
        }
        emit(GalleryUiEvent.OpenViewer(uri))
    }

    fun toggleSelection(uri: String) {
        _uiState.update { state ->
            val selected = state.selectedUris.toMutableSet()
            if (!selected.add(uri)) selected.remove(uri)
            state.copy(
                selectedUris = selected,
                selectionMode = selected.isNotEmpty(),
            )
        }
    }

    fun enterSelection(uri: String) {
        _uiState.update { it.copy(selectionMode = true, selectedUris = setOf(uri)) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectionMode = false, selectedUris = emptySet()) }
    }

    fun selectAll() {
        _uiState.update { state ->
            val all = state.items.map { it.uri }.toSet()
            state.copy(
                selectedUris = if (state.selectedUris.size == all.size) emptySet() else all,
                selectionMode = state.selectedUris.size != all.size,
            )
        }
    }

    /** 删除选中项：先删文件再删索引，失败逐条计数后统一汇报（B-13）。 */
    fun deleteSelected() {
        val state = _uiState.value
        val uris = state.selectedUris.toList()
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val removed = mutableSetOf<String>()
            withContext(Dispatchers.IO) {
                uris.forEach { uri ->
                    val ok = runCatching {
                        storageRepository.deletePhoto(android.net.Uri.parse(uri)).isSuccess &&
                            databaseRepository.deletePhoto(uri).isSuccess
                    }.getOrDefault(false)
                    if (ok) removed.add(uri)
                }
            }
            val deleted = removed.size
            val failed = uris.size - deleted
            _uiState.update { current ->
                current.copy(
                    items = current.items.filterNot { it.uri in removed },
                    selectedUris = emptySet(),
                    selectionMode = false,
                    totalCount = (current.totalCount - deleted).coerceAtLeast(0),
                )
            }
            loadedCount = (loadedCount - deleted).coerceAtLeast(0)
            when {
                failed == 0 -> emit(GalleryUiEvent.Message("已删除 $deleted 张"))
                deleted == 0 -> emit(GalleryUiEvent.Message("删除失败（$failed 张），请检查相册权限", isError = true))
                else -> emit(GalleryUiEvent.Message("已删除 $deleted 张，$failed 张失败", isError = true))
            }
            // 删除后可能露出新的一页
            if (_uiState.value.hasMore) loadMore()
        }
    }

    fun sendSelectionToCollage() {
        // 拼图引擎只吃文件路径：入库时记录的 filePath 才是磁盘上的真实文件，
        // content:// URI 交给 BitmapFactory 会直接解码失败（表现为拼图页 0 张照片）。
        val state = _uiState.value
        val paths = state.items
            .filter { it.uri in state.selectedUris }
            .mapNotNull { it.filePath }
            .distinct()
        if (paths.size < 2) {
            emit(GalleryUiEvent.Message("请至少选择 2 张照片", isError = true))
            return
        }
        clearSelection()
        emit(GalleryUiEvent.SendToCollage(paths))
    }

    fun setColumns(columns: Int) {
        val clamped = columns.coerceIn(2, MAX_COLUMNS)
        prefs.edit().putInt(KEY_COLUMNS, clamped).apply()
        _uiState.update { it.copy(columns = clamped) }
    }

    private fun emit(event: GalleryUiEvent) {
        _events.tryEmit(event)
    }

    private fun PhotoEntity.toItem() = GalleryItem(
        uri = uri,
        filePath = PhotoLocator.resolve(appContext, uri, filePath),
        fileName = fileName,
        timestamp = timestamp,
        width = width,
        height = height,
    )
}
