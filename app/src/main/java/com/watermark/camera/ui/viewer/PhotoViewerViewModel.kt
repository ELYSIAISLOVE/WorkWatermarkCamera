package com.watermark.camera.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Size
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.data.repository.PhotoMedia
import com.watermark.camera.domain.repository.MetadataRepository
import com.watermark.camera.domain.repository.StorageRepository
import com.watermark.camera.domain.repository.VerificationResult
import com.watermark.camera.ui.common.PhotoLocator
import com.watermark.camera.ui.navigation.Routes
import com.watermark.camera.ui.gallery.GalleryDateFilter
import com.watermark.camera.ui.gallery.galleryDateRange
import com.watermark.camera.util.Logger
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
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
    private val savedStateHandle: SavedStateHandle,
    private val databaseRepository: DatabaseRepository,
    private val metadataRepository: MetadataRepository,
    private val storageRepository: StorageRepository,
    private val media: PhotoMedia,
) : ViewModel() {

    private companion object {
        const val TAG = "PhotoViewerVM"
        const val CURRENT_URI = "currentViewerUri"
    }

    // Navigation 已解码路由参数，保留 file:// 自身的转义序列以匹配 Room 原始键。
    private val initialUri = savedStateHandle.get<String>(Routes.ARG_URI).orEmpty()
    private val projectId = savedStateHandle.get<String>(Routes.ARG_PROJECT)
    private val filter = savedStateHandle.get<String>(Routes.ARG_FILTER)?.let { name ->
        GalleryDateFilter.entries.firstOrNull { it.name == name }
    }

    private val _uiState = MutableStateFlow(PhotoViewerUiState(uri = savedStateHandle.get<String>(CURRENT_URI) ?: initialUri))
    val uiState: StateFlow<PhotoViewerUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<PhotoViewerUiEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: Flow<PhotoViewerUiEvent> = _events.asSharedFlow()

    private var browserOrder = emptyList<String>()
    private var loadJob: Job? = null
    private var verificationJob: Job? = null
    private var orderJob: Job? = null

    fun load() {
        refreshOrder()
        loadPhoto(_uiState.value.uri)
    }

    private fun refreshOrder() {
        val dateFilter = filter ?: return
        orderJob?.cancel()
        orderJob = viewModelScope.launch {
            try {
                val range = galleryDateRange(dateFilter)
                browserOrder = when {
                    projectId != null -> databaseRepository.visibleProjectUris(projectId,
                        range?.first ?: Long.MIN_VALUE, range?.second ?: Long.MAX_VALUE)
                    range != null -> databaseRepository.visibleUrisBetween(range.first, range.second)
                    else -> databaseRepository.visibleUris()
                }
                _uiState.update { it.withNeighbors() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(TAG, "viewer order unavailable: ${e.message}")
            }
        }
    }

    private fun PhotoViewerUiState.withNeighbors(): PhotoViewerUiState {
        val index = browserOrder.indexOf(uri)
        return copy(hasPrevious = index > 0, hasNext = index >= 0 && index < browserOrder.lastIndex)
    }

    /** Only the indicated neighbor, and only a small image. Do not stage a whole content:// file. */
    internal suspend fun peekThumbnail(fromUri: String, step: Int): Bitmap? {
        if (_uiState.value.uri != fromUri) return null
        val adjacent = adjacentViewerUri(browserOrder, fromUri, step) ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val parsed = Uri.parse(adjacent)
                if (parsed.scheme == "content" && Build.VERSION.SDK_INT >= 29) {
                    appContext.contentResolver.loadThumbnail(parsed, Size(256, 256), null)
                } else {
                    val path = databaseRepository.getPhotoByUri(adjacent)?.filePath?.takeIf { it.isNotBlank() }
                        ?: when (parsed.scheme) {
                            "file" -> parsed.path
                            null -> adjacent
                            else -> null
                        }
                    path?.let(::decodePeekFile)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null  // Showing the full next page is independent of its preview.
            } catch (_: OutOfMemoryError) {
                null
            }
        }
    }

    private fun decodePeekFile(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val longSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (longSide.toLong() > 256L * sample) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }

    fun move(fromUri: String, step: Int): Boolean {
        val current = _uiState.value
        if (current.uri != fromUri || current.isDeleting) return false
        val next = adjacentViewerUri(browserOrder, current.uri, step) ?: return false
        loadPhoto(next, step)
        return true
    }

    private fun loadPhoto(uri: String, pageStep: Int = 0) {
        val current = _uiState.value
        if (current.isDeleting) return
        loadJob?.cancel()
        verificationJob?.cancel()
        savedStateHandle[CURRENT_URI] = uri
        _uiState.value = PhotoViewerUiState(uri = uri, chromeVisible = current.chromeVisible, pageStep = pageStep).withNeighbors()
        loadJob = viewModelScope.launch {
            val photo = try {
                withContext(Dispatchers.IO) {
                    if (media.visible(listOf(uri)).isEmpty()) return@withContext null
                    val entity = databaseRepository.getPhotoByUri(uri)
                    val path = PhotoLocator.resolve(appContext, uri, entity?.filePath) ?: return@withContext null
                    PhotoViewerUiState(
                        uri = uri,
                        filePath = path,
                        fileName = entity?.fileName ?: PhotoLocator.displayName(appContext, uri),
                        timestamp = entity?.timestamp ?: 0L,
                        width = entity?.width ?: 0,
                        height = entity?.height ?: 0,
                        latitude = entity?.latitude,
                        longitude = entity?.longitude,
                        isLoading = false,
                        verification = if (entity?.hasExifVerification == true) VerificationUi.Checking else VerificationUi.Unverified,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(TAG, "photo unavailable: ${e.message}")
                null
            }
            if (_uiState.value.uri != uri) return@launch
            _uiState.update { state ->
                (photo ?: PhotoViewerUiState(uri = uri, isLoading = false, missing = true))
                    .copy(chromeVisible = state.chromeVisible, pageStep = state.pageStep)
                    .withNeighbors()
            }
            if (photo == null) return@launch
            verify(uri)
            try {
                metadataRepository.readExif(Uri.parse(uri)).onSuccess { metadata ->
                    coroutineContext.ensureActive()
                    _uiState.update { if (it.uri == uri) it.copy(metadata = metadata) else it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(TAG, "readExif failed: ${e.message}")
            }
        }
    }

    fun verify(uri: String) {
        val state = _uiState.value
        if (state.uri != uri || state.isLoading || state.missing || state.isDeleting ||
            state.verification is VerificationUi.Unverified) return
        verificationJob?.cancel()
        verificationJob = viewModelScope.launch {
            _uiState.update { if (it.uri == uri) it.copy(verification = VerificationUi.Checking) else it }
            val verification = try {
                when (val result = metadataRepository.verifyIntegrity(Uri.parse(uri)).getOrThrow()) {
                    is VerificationResult.Authentic -> VerificationUi.Authentic("照片内时间记录一致")
                    is VerificationResult.Tampered -> VerificationUi.Tampered(result.reason)
                    is VerificationResult.Failed -> VerificationUi.Failed(result.reason)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(TAG, "verifyIntegrity failed: ${e.message}")
                VerificationUi.Failed(e.message ?: "校验异常")
            }
            coroutineContext.ensureActive()
            _uiState.update { if (it.uri == uri) it.copy(verification = verification) else it }
        }
    }

    fun toggleChrome() {
        _uiState.update { it.copy(chromeVisible = !it.chromeVisible) }
    }

    fun delete(uri: String) {
        val target = _uiState.value
        if (target.uri != uri || target.isDeleting || target.isLoading || target.missing || target.filePath == null) return
        _uiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            val parsed = runCatching { Uri.parse(uri) }.getOrNull()
            val ok = withContext(Dispatchers.IO) {
                parsed != null && runCatching {
                    storageRepository.deletePhoto(parsed, target.fileName).getOrThrow()
                    databaseRepository.deletePhoto(uri).onFailure { Logger.w(TAG, "索引清理失败") }
                    true
                }.getOrDefault(false)
            }
            if (ok) {
                _events.tryEmit(PhotoViewerUiEvent.Deleted(uri))
            } else {
                _uiState.update { it.copy(isDeleting = false) }
                load()
                _events.tryEmit(PhotoViewerUiEvent.Message("删除失败，请检查相册权限", isError = true))
            }
        }
    }

    /** 分享用：界面层据此拼接 FileProvider Intent。 */
    fun sharePath(uri: String): String? = _uiState.value.takeIf {
        it.uri == uri && !it.isLoading && !it.missing && !it.isDeleting
    }?.filePath
}
