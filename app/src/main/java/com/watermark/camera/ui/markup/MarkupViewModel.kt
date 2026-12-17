package com.watermark.camera.ui.markup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.data.local.PhotoEntity
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.repository.StorageRepository
import com.watermark.camera.ui.common.PhotoLocator
import com.watermark.camera.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class MarkupState(
    val photo: MarkPhoto? = null,
    val outputDownsampled: Boolean = false,
    val strokes: List<MarkStroke> = emptyList(),
    val saving: Boolean = false,
    val error: String? = null,
    val savedUri: String? = null,
    val savedInApp: Boolean = true,
)

@HiltViewModel
internal class MarkupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val database: DatabaseRepository,
    private val storage: StorageRepository,
) : ViewModel() {
    private val uri = savedStateHandle.get<String>(Routes.ARG_URI).orEmpty()
    private var sourcePath: String? = null
    private var source: PhotoEntity? = null
    private val _state = MutableStateFlow(MarkupState())
    val state: StateFlow<MarkupState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val entity = database.getPhotoByUri(uri)
                    val path = PhotoLocator.resolve(context, uri, entity?.filePath) ?: error("照片已移动或不可读")
                    val photo = decodeMarkupPhoto(path, maxPixels = 1_350_000L, maxSide = 1920)
                    Triple(path, entity, photo) to sourceNeedsMarkupResize(path)
                }
                sourcePath = result.first.first
                source = result.first.second
                _state.value = MarkupState(photo = result.first.third, outputDownsampled = result.second)
            } catch (e: CancellationException) {
                throw e
            } catch (_: OutOfMemoryError) {
                _state.value = MarkupState(error = "内存不足，无法打开这张照片进行标注。")
            } catch (_: Exception) {
                _state.value = MarkupState(error = "照片已移动或不可读，无法标注。")
            }
        }
    }

    fun add(stroke: MarkStroke) {
        val current = _state.value
        if (!current.saving && current.savedUri == null && current.strokes.size < MAX_MARKS) {
            _state.value = current.copy(strokes = current.strokes + stroke, error = null)
        }
    }

    fun undo() {
        val current = _state.value
        if (!current.saving && current.savedUri == null) _state.value = current.copy(strokes = current.strokes.dropLast(1), error = null)
    }

    fun save() {
        val path = sourcePath ?: return
        val current = _state.value
        if (current.saving || current.strokes.isEmpty() || current.savedUri != null) return
        _state.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    check(storage.hasStoragePermission()) { "请先允许保存照片" }
                    check(storage.hasEnoughSpace(12L * 1024 * 1024)) { "设备空间不足" }
                    val fileName = storage.generateFileName().replaceFirst("WM_", "WM_MARK_")
                    val photo = decodeMarkupPhoto(path, MARKUP_MAX_PIXELS, MARKUP_MAX_SIDE)
                    val output = try {
                        val bitmap = Bitmap.createBitmap(photo.width, photo.height, Bitmap.Config.ARGB_8888)
                        try {
                            val canvas = Canvas(bitmap)
                            canvas.drawColor(Color.WHITE)
                            val rect = MarkRect(0f, 0f, photo.width.toFloat(), photo.height.toFloat())
                            MarkupRenderer().apply {
                                drawPhoto(canvas, photo, rect)
                                drawStrokes(canvas, current.strokes, null, rect)
                            }
                            bitmap
                        } catch (error: Throwable) {
                            bitmap.recycle()
                            throw error
                        }
                    } finally {
                        photo.bitmap.recycle()
                    }
                    val width = output.width
                    val height = output.height
                    val saved = try {
                        storage.savePhoto(output, fileName).getOrThrow().toString()
                    } finally {
                        output.recycle()
                    }
                    // Deliberately no source coordinates, signatures, watermark configuration or EXIF copying.
                    val indexed = try {
                        database.insertPhoto(
                            PhotoEntity(
                                uri = saved,
                                filePath = null,
                                fileName = fileName,
                                timestamp = System.currentTimeMillis(),
                                width = width,
                                height = height,
                                hasWatermark = source?.hasWatermark ?: false,
                                hasExifVerification = false,
                                workProjectId = source?.workProjectId,
                            ),
                        ).isSuccess
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                    saved to indexed
                }
                _state.value = current.copy(savedUri = result.first, savedInApp = result.second)
            } catch (e: CancellationException) {
                throw e
            } catch (_: OutOfMemoryError) {
                _state.value = current.copy(error = "内存不足，未保存副本。原照未改。")
            } catch (_: Exception) {
                _state.value = current.copy(error = "副本保存失败，请检查存储权限和空间。原照未改。")
            }
        }
    }

    companion object {
        const val MAX_MARKS = 80
    }
}
