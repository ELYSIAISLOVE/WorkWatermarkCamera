package com.watermark.camera.ui.viewer

import android.content.Context
import android.annotation.SuppressLint
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.repository.MetadataRepository
import com.watermark.camera.domain.repository.PhotoMetadata
import com.watermark.camera.domain.repository.VerificationResult
import com.watermark.camera.util.Logger
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 照片查看 ViewModel（规范 §7）。
 *
 * 只负责读取元数据、验真、删除与分享所需的 URI；判定逻辑完全沿用现有实现。
 */
@HiltViewModel
// @ApplicationContext 注入的是进程级 Context，不随 Activity 泄漏；
// lint 不认识 Hilt 限定符，也不看构造参数上的注解，所以在类级别抑制这个误报（规范 §17）。
@SuppressLint("StaticFieldLeak")
class PhotoViewerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val metadataRepository: MetadataRepository,
    private val databaseRepository: DatabaseRepository
) : ViewModel() {

    private val _photoUri = MutableStateFlow<Uri?>(null)
    val photoUri: StateFlow<Uri?> = _photoUri.asStateFlow()

    private val _uriList = MutableStateFlow<List<String>>(emptyList())
    val uriList: StateFlow<List<String>> = _uriList.asStateFlow()

    private val _index = MutableStateFlow(0)
    val index: StateFlow<Int> = _index.asStateFlow()

    private val _fromCamera = MutableStateFlow(false)
    val fromCamera: StateFlow<Boolean> = _fromCamera.asStateFlow()

    private val _metadata = MutableStateFlow<PhotoMetadata?>(null)
    val metadata: StateFlow<PhotoMetadata?> = _metadata.asStateFlow()

    private val _verification = MutableStateFlow<VerificationResult?>(null)
    val verification: StateFlow<VerificationResult?> = _verification.asStateFlow()

    private val _isVerifying = MutableStateFlow(false)
    val isVerifying: StateFlow<Boolean> = _isVerifying.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _shareUri = MutableStateFlow<Uri?>(null)
    val shareUri: StateFlow<Uri?> = _shareUri.asStateFlow()

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun setPhotoList(startUri: String, all: List<String>, fromCamera: Boolean) {
        val list = (if (all.isEmpty()) listOf(startUri) else all).distinct()
        _uriList.value = list
        _fromCamera.value = fromCamera
        _index.value = list.indexOf(startUri).coerceAtLeast(0)
        showAt(_index.value)
    }

    fun next() = move(1)

    fun prev() = move(-1)

    private fun move(delta: Int) {
        val list = _uriList.value
        if (list.isEmpty()) return
        var i = _index.value
        repeat(list.size) {
            i = (i + delta + list.size) % list.size
            if (exists(list[i])) {
                _index.value = i
                showAt(i)
                return
            }
        }
        _error.value = context.getString(com.watermark.camera.R.string.feedback_invalid_photo)
    }

    private fun exists(uri: String): Boolean = runCatching {
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { true } ?: false
    }.getOrDefault(false)

    fun showAt(i: Int) {
        val list = _uriList.value
        if (i !in list.indices) return
        val uriStr = list[i]
        if (!exists(uriStr)) {
            val cleaned = list.filter { exists(it) }
            _uriList.value = cleaned
            if (cleaned.isEmpty()) {
                _deleted.value = true
                return
            }
            val ni = i.coerceAtMost(cleaned.lastIndex)
            _index.value = ni
            showAt(ni)
            return
        }
        val uri = Uri.parse(uriStr)
        _photoUri.value = uri
        _verification.value = null
        loadMetadata(uri)
    }

    private fun loadMetadata(uri: Uri) {
        viewModelScope.launch {
            _isLoading.value = true
            metadataRepository.readExif(uri).fold(
                onSuccess = { _metadata.value = it },
                onFailure = {
                    _metadata.value = null
                    Logger.e("PhotoViewerVM", "readExif failed", it)
                }
            )
            _isLoading.value = false
        }
    }

    fun verifyPhoto() {
        val uri = _photoUri.value ?: return
        viewModelScope.launch {
            _isVerifying.value = true
            _verification.value = null
            metadataRepository.verifyIntegrity(uri).fold(
                onSuccess = { _verification.value = it },
                onFailure = { _error.value = context.getString(com.watermark.camera.R.string.viewer_verify_failed) }
            )
            _isVerifying.value = false
        }
    }

    fun clearVerification() {
        _verification.value = null
    }

    fun requestShare() {
        val uri = _photoUri.value ?: return
        if (!exists(uri.toString())) {
            _error.value = context.getString(com.watermark.camera.R.string.viewer_share_failed)
            return
        }
        _shareUri.value = uri
    }

    fun consumeShare() {
        _shareUri.value = null
    }

    fun clearError() {
        _error.value = null
    }

    fun deleteCurrent() {
        val uri = _photoUri.value ?: return
        val uriStr = uri.toString()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                runCatching { databaseRepository.deletePhoto(uriStr) }
            }
            val list = _uriList.value.toMutableList()
            list.removeAll { it == uriStr }
            if (list.isEmpty()) {
                _uriList.value = emptyList()
                _deleted.value = true
            } else {
                _uriList.value = list
                val i = _index.value.coerceAtMost(list.lastIndex)
                _index.value = i
                showAt(i)
            }
        }
    }

    /** 文件大小（字节）。 */
    fun fileSize(uri: Uri): Long = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
    }.getOrNull() ?: 0L
}
