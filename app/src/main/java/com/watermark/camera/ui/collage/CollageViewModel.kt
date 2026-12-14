package com.watermark.camera.ui.collage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.data.collage.CollageEngine
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.domain.usecase.CreateCollageUseCase
import com.watermark.camera.domain.usecase.GetLocationUseCase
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
 * 拼图页 ViewModel（docs/16 §4 P-06）。
 *
 * 引擎只暴露「生成中/已保存」两个可观测阶段，进度按确定性两段式呈现（B-02），
 * 不编造细分百分比。
 */
@HiltViewModel
class CollageViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val createCollageUseCase: CreateCollageUseCase,
    private val getLocationUseCase: GetLocationUseCase,
) : ViewModel() {

    private companion object {
        const val TAG = "CollageVM"
    }

    private val _uiState = MutableStateFlow(CollageUiState())
    val uiState: StateFlow<CollageUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<CollageUiEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: Flow<CollageUiEvent> = _events.asSharedFlow()

    /** 从相册带入的选中照片；content:// 统一翻译成引擎能解码的文件路径。 */
    fun setPhotos(uris: List<String>) {
        viewModelScope.launch {
            val paths = withContext(Dispatchers.IO) {
                uris.mapNotNull { PhotoLocator.resolve(appContext, it) }.distinct()
            }
            if (paths.isEmpty()) {
                _events.tryEmit(CollageUiEvent.Message("所选照片不可用", isError = true))
                return@launch
            }
            _uiState.update { state ->
                state.copy(
                    photoPaths = paths,
                    template = if (paths.size >= state.template.maxPhotos) {
                        state.template
                    } else {
                        bestTemplateFor(paths.size)
                    },
                    error = null,
                )
            }
            refreshLocation()
        }
    }

    private fun bestTemplateFor(count: Int): CollageTemplate =
        CollageTemplate.ALL.filter { it.maxPhotos <= count }.maxByOrNull { it.maxPhotos }
            ?: CollageTemplate.Grid2

    private fun refreshLocation() {
        if (!getLocationUseCase.hasPermission()) return
        viewModelScope.launch {
            val text = runCatching { getLocationUseCase.getLocationString() }.getOrDefault("")
            if (text.isNotEmpty()) _uiState.update { it.copy(locationText = text) }
        }
    }

    fun setTemplate(template: CollageTemplate) {
        _uiState.update { it.copy(template = template, error = null) }
    }

    fun setProjectText(text: String) {
        _uiState.update { it.copy(projectText = text.take(24)) }
    }

    fun setSpacing(dp: Float) {
        _uiState.update { it.copy(spacingDp = dp.coerceIn(0f, 24f)) }
    }

    fun setCorner(dp: Float) {
        _uiState.update { it.copy(cornerDp = dp.coerceIn(0f, 32f)) }
    }

    fun generate() {
        val state = _uiState.value
        if (state.isGenerating) return
        if (state.photoPaths.size < 2) {
            _events.tryEmit(CollageUiEvent.Message("请至少选择 2 张照片", isError = true))
            return
        }
        if (!state.countSatisfied) {
            _events.tryEmit(
                CollageUiEvent.Message(
                    "${state.template.displayName}需要 ${state.requiredCount} 张照片",
                    isError = true,
                )
            )
            return
        }

        val density = appContext.resources.displayMetrics.density
        val style = CollageEngine.CollageStyle(
            spacingPx = (state.spacingDp * density).toInt(),
            cornerRadiusPx = state.cornerDp * density,
        )
        val paths = state.photoPaths.take(state.requiredCount)

        _uiState.update {
            it.copy(
                isGenerating = true,
                progress = 0.3f,
                progressLabel = "正在合成拼图",
                error = null,
                resultUri = null,
            )
        }
        viewModelScope.launch {
            val result = runCatching {
                createCollageUseCase(
                    CreateCollageUseCase.Params(
                        photoPaths = paths,
                        template = state.template,
                        projectText = state.projectText,
                        locationText = state.locationText,
                        style = style,
                    )
                )
            }.getOrElse { Result.failure(it) }

            result.onSuccess { uri ->
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        progress = 1f,
                        progressLabel = "已保存",
                        resultUri = uri.toString(),
                    )
                }
                _events.tryEmit(CollageUiEvent.Saved(uri.toString()))
            }.onFailure { error ->
                Logger.e(TAG, "generate failed", error)
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        progress = 0f,
                        progressLabel = "",
                        error = error.message ?: "拼图生成失败",
                    )
                }
                _events.tryEmit(CollageUiEvent.Message(error.message ?: "拼图生成失败", isError = true))
            }
        }
    }
}
