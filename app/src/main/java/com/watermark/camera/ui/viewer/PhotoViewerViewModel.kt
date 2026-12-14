package com.watermark.camera.ui.viewer

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.repository.MetadataRepository
import com.watermark.camera.domain.repository.StorageRepository
import com.watermark.camera.domain.repository.VerificationResult
import com.watermark.camera.ui.common.PhotoLocator
import com.watermark.camera.ui.navigation.Routes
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
 * 照片查看页 ViewModel（docs/16 §4 P-05）。
 *
 * 证据校验走受保护的 MetadataRepository.verifyIntegrity（M2），界面只呈现结论，
 * 不做任何「司法认可」类表述。
 */
@HiltViewModel
class PhotoViewerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
    private val databaseRepository: DatabaseRepository,
    private val metadataRepository: MetadataRepository,
    private val storageRepository: StorageRepository,
) : ViewModel() {

    private companion object {
        const val TAG = "PhotoViewerVM"
    }

    private val rawUri: String = savedStateHandle.get<String>(Routes.ARG_URI).orEmpty()
    private val uri: String = runCatching { Uri.decode(rawUri) }.getOrDefault(rawUri)

    private val _uiState = MutableStateFlow(PhotoViewerUiState(uri = uri))
    val uiState: StateFlow<PhotoViewerUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<PhotoViewerUiEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: Flow<PhotoViewerUiEvent> = _events.asSharedFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val entity = withContext(Dispatchers.IO) {
                runCatching { databaseRepository.getPhotoByUri(uri) }.getOrNull()
            }
            if (entity == null) {
                // 拼图结果只写媒体库、不入 photos 表：这里按 uri 直接解析出文件路径，
                // 让结果页仍然能看图/分享/删除，只是不显示证据校验（本来就没有 WC1 自验码）。
                val fallbackPath = withContext(Dispatchers.IO) { PhotoLocator.resolve(appContext, uri) }
                if (fallbackPath == null) {
                    _uiState.update { it.copy(isLoading = false, missing = true) }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        filePath = fallbackPath,
                        fileName = PhotoLocator.displayName(appContext, uri),
                        timestamp = 0L,
                        width = 0,
                        height = 0,
                        isLoading = false,
                        missing = false,
                        verification = VerificationUi.Unverified,
                    )
                }
                loadMetadata()
                return@launch
            }
            val resolvedPath = withContext(Dispatchers.IO) {
                PhotoLocator.resolve(appContext, entity.uri, entity.filePath)
            }
            _uiState.update {
                it.copy(
                    filePath = resolvedPath,
                    fileName = entity.fileName,
                    timestamp = entity.timestamp,
                    width = entity.width,
                    height = entity.height,
                    latitude = entity.latitude,
                    longitude = entity.longitude,
                    isLoading = false,
                    missing = false,
                    verification = if (entity.hasExifVerification) {
                        VerificationUi.Checking
                    } else {
                        VerificationUi.Unverified
                    },
                )
            }
            loadMetadata()
            verify()
        }
    }

    private suspend fun loadMetadata() {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return
        runCatching { metadataRepository.readExif(parsed) }
            .onSuccess { result ->
                result.onSuccess { meta -> _uiState.update { it.copy(metadata = meta) } }
            }
            .onFailure { Logger.w(TAG, "readExif failed: ${it.message}") }
    }

    fun verify() {
        if (_uiState.value.verification is VerificationUi.Unverified) return
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(verification = VerificationUi.Checking) }
            val outcome = runCatching { metadataRepository.verifyIntegrity(parsed) }
            outcome.onSuccess { result ->
                result.onSuccess { value ->
                    val ui = when (value) {
                        is VerificationResult.Authentic ->
                            VerificationUi.Authentic("拍摄时间与原始坐标一致")
                        is VerificationResult.Tampered -> VerificationUi.Tampered(value.reason)
                        is VerificationResult.Failed -> VerificationUi.Failed(value.reason)
                    }
                    _uiState.update { it.copy(verification = ui) }
                }.onFailure { error ->
                    Logger.w(TAG, "verifyIntegrity failed: ${error.message}")
                    _uiState.update {
                        it.copy(verification = VerificationUi.Failed(error.message ?: "校验失败"))
                    }
                }
            }.onFailure { error ->
                Logger.e(TAG, "verifyIntegrity threw", error)
                _uiState.update {
                    it.copy(verification = VerificationUi.Failed(error.message ?: "校验异常"))
                }
            }
        }
    }

    fun toggleChrome() {
        _uiState.update { it.copy(chromeVisible = !it.chromeVisible) }
    }

    fun delete() {
        viewModelScope.launch {
            val parsed = runCatching { Uri.parse(uri) }.getOrNull()
            val ok = withContext(Dispatchers.IO) {
                val fileDeleted = parsed?.let { runCatching { storageRepository.deletePhoto(it) }.getOrNull() }
                val rowDeleted = runCatching { databaseRepository.deletePhoto(uri) }.getOrNull()
                rowDeleted?.isSuccess == true && (fileDeleted == null || fileDeleted.isSuccess)
            }
            if (ok) {
                _events.tryEmit(PhotoViewerUiEvent.Deleted)
            } else {
                _events.tryEmit(PhotoViewerUiEvent.Message("删除失败，请检查相册权限", isError = true))
            }
        }
    }

    /** 分享用：界面层据此拼接 FileProvider Intent。 */
    fun sharePath(): String? = _uiState.value.filePath
}
