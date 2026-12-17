package com.watermark.camera.ui.collage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.PreviewBudget
import com.watermark.camera.data.collage.SheetResult
import com.watermark.camera.data.collage.bounded
import com.watermark.camera.data.collage.collagePreviewBudget
import com.watermark.camera.data.collage.samplePreviewResources
import com.watermark.camera.data.collage.loadCollagePhoto
import com.watermark.camera.data.collage.renderCollageSheet
import com.watermark.camera.domain.usecase.CreateCollageUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltViewModel
class CollageViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val export: CreateCollageUseCase,
) : ViewModel() {
    private val prefs = context.getSharedPreferences("collage_draft", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(restore() ?: CollageUiState())
    val uiState = _uiState.asStateFlow()
    private val _events = MutableSharedFlow<CollageUiEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()
    private var incoming = emptyList<String>()
    private val renderGate = Mutex()

    fun setPhotos(values: List<String>) {
        if (_uiState.value.resumePrompt) incoming = values else add(values)
    }
    fun resume() {
        val pending = incoming
        incoming = emptyList()
        _uiState.update { it.copy(resumePrompt = false) }
        if (pending.isNotEmpty()) add(pending)
    }
    fun discard() {
        if (_uiState.value.isGenerating || _uiState.value.isImporting) return
        val discarded = _uiState.value.photoPaths
        prefs.edit().remove("v1").apply()
        _uiState.value = CollageUiState()
        deleteOwnedCopiesLater(discarded)
        val pending = incoming
        incoming = emptyList()
        add(pending)
    }
    fun importPhotos(uris: List<Uri>, replacePath: String? = null) {
        val all = if (replacePath != null) uris.take(1) else uris.distinct()
        if (all.isEmpty() || _uiState.value.isGenerating || _uiState.value.isImporting) return
        if (replacePath == null && _uiState.value.photoPaths.size + all.count { it.toString() !in _uiState.value.photoPaths } > CollageTemplate.MAX_PHOTOS) {
            notice("拼图最多支持 ${CollageTemplate.MAX_PHOTOS} 张照片，请减少选图数量")
            return
        }
        _uiState.update { it.copy(isImporting = true) }
        viewModelScope.launch {
            val chosen = mutableListOf<String>()
            try {
                for (uri in all) chosen += withContext(Dispatchers.IO) { durableSource(uri) }
                if (replacePath == null) add(chosen) else chosen.firstOrNull()?.let { path ->
                    if (path != replacePath && path in _uiState.value.photoPaths) notice("这张照片已经在拼图里")
                    else edit { it.replacePhoto(replacePath, path) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notice("有照片无法读取或太大，本次未添加，请重新选择")
            } finally {
                val unused = chosen.filterNot { it in _uiState.value.photoPaths }
                withContext(NonCancellable + Dispatchers.IO) { unused.forEach(::deleteOwnedCopy) }
                _uiState.update { it.copy(isImporting = false) }
            }
        }
    }

    /** Providers without persistent read grants are copied into private draft storage, never cache. */
    private suspend fun durableSource(uri: Uri): String {
        require(uri.scheme == "content" && uri.toString().length <= 4096)
        if (runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.isSuccess) return uri.toString()
        val directory = File(context.filesDir, "collage_draft_sources")
        check(directory.isDirectory || directory.mkdirs())
        val file = File.createTempFile("draft-photo-", ".img", directory)
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                file.outputStream().buffered().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    var emptyReads = 0
                    var nextSpaceCheck = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) {
                            check(++emptyReads <= 8)
                            continue
                        }
                        emptyReads = 0
                        if (total >= nextSpaceCheck) {
                            check(directory.usableSpace > 40L * 1024 * 1024)
                            nextSpaceCheck = total + 1024L * 1024
                        }
                        total += read
                        check(total <= 32L * 1024 * 1024)
                        output.write(buffer, 0, read)
                    }
                    check(total > 0L)
                }
            }
            return file.absolutePath
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }
    private fun deleteOwnedCopy(path: String) {
        if (path.startsWith("content://")) return
        runCatching {
            val directory = File(context.filesDir, "collage_draft_sources").canonicalFile
            val file = File(path).canonicalFile
            if (file.parentFile == directory && file.name.startsWith("draft-photo-")) file.delete()
        }
    }
    private fun deleteOwnedCopiesLater(paths: List<String>) {
        viewModelScope.launch(Dispatchers.IO) { paths.forEach(::deleteOwnedCopy) }
    }
    private fun add(values: List<String>) {
        val old = _uiState.value
        val all = (old.photoPaths + values.filter { it.isNotBlank() }).distinct()
        if (all.size > CollageTemplate.MAX_PHOTOS) { notice("拼图最多支持 ${CollageTemplate.MAX_PHOTOS} 张照片，请减少选图数量"); return }
        if (all != old.photoPaths) edit { it.copy(photoPaths = all, template = if (it.photoPaths.isNotEmpty() && it.template.fitsPhotoCount(all.size)) it.template else recommendedCollageTemplate(all.size)) }
    }
    fun remove(index: Int) = edit {
        if (index !in it.photoPaths.indices) it else {
            val photos = it.photoPaths.toMutableList()
            val old = photos.removeAt(index)
            it.copy(photoPaths = photos, turns = it.turns - old, selectedPath = it.selectedPath.takeUnless { path -> path == old },
                template = if (it.template.fitsPhotoCount(photos.size)) it.template else recommendedCollageTemplate(photos.size))
        }
    }
    fun move(path: String, by: Int) {
        val index = _uiState.value.photoPaths.indexOf(path)
        if (index >= 0) move(index, by)
    }
    internal fun movePhoto(sourcePath: String, targetPath: String): CollageOrderUndo? {
        val state = _uiState.value
        if (state.isGenerating || state.isImporting || state.resumePrompt) return null
        val reordered = moveCollagePhoto(state.photoPaths, sourcePath, targetPath)
        if (reordered == state.photoPaths) return null
        edit { it.copy(photoPaths = reordered, selectedPath = sourcePath) }
        return CollageOrderUndo(state.photoPaths, reordered)
    }
    internal fun undoOrder(undo: CollageOrderUndo) {
        val state = _uiState.value
        if (state.isGenerating || state.isImporting || state.resumePrompt) return
        val prior = undo.restore(state.photoPaths) ?: return
        edit { it.copy(photoPaths = prior) }
    }
    fun move(index: Int, by: Int) {
        val photos = _uiState.value.photoPaths
        val source = photos.getOrNull(index) ?: return
        val target = photos.getOrNull(index + by) ?: return
        movePhoto(source, target)
    }
    fun select(path: String?) = edit { state ->
        if (path == null || path in state.photoPaths) state.copy(selectedPath = path) else state
    }
    fun rotate(path: String) = edit { state ->
        if (path !in state.photoPaths) state else {
            val turn = ((state.turns[path] ?: 0) + 1) % 4
            state.copy(turns = if (turn == 0) state.turns - path else state.turns + (path to turn))
        }
    }
    fun setTemplate(template: CollageTemplate) = edit { if (template.fitsPhotoCount(it.photoPaths.size)) it.copy(template = template) else it }
    fun setFrame(frame: CollageFrame) = edit {
        val date = it.heading.date.ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()) }
        it.copy(frame = frame, heading = it.heading.copy(date = date))
    }
    fun setHeading(heading: CollageHeading) = edit { it.copy(heading = heading.bounded()) }
    fun setSpacing(value: Float) = edit { it.copy(spacingDp = (value.takeIf(Float::isFinite) ?: it.spacingDp).coerceIn(0f, 24f)) }
    fun setCorner(value: Float) = edit { it.copy(cornerDp = (value.takeIf(Float::isFinite) ?: it.cornerDp).coerceIn(0f, 24f)) }

    private fun edit(change: (CollageUiState) -> CollageUiState) {
        if (_uiState.value.isGenerating) return
        val before = _uiState.value
        val next = change(before).copy(error = null)
        _uiState.value = next
        if (next.photoPaths.isEmpty()) {
            prefs.edit().remove("v1").apply()
            deleteOwnedCopiesLater(before.photoPaths)
            return
        }
        val draft = CollageDraft(
            next.photoPaths, CollageTemplate.ALL.indexOf(next.template), next.frame,
            next.heading, next.turns, next.spacingDp, next.cornerDp, next.selectedPath,
        )
        prefs.edit().putString("v1", draft.encode()).apply()
        deleteOwnedCopiesLater(before.photoPaths.filterNot { it in next.photoPaths })
    }

    fun flushDraft() {
        // commit waits for prior asynchronous writes to settle before leaving the editor.
        val pending = prefs.getString("v1", null) ?: return
        if (!prefs.edit().putString("v1", pending).commit()) notice("拼图草稿暂未存好")
    }

    private fun restore(): CollageUiState? {
        val snapshot = prefs.getString("v1", null)?.let { CollageDraft.decode(it) } ?: return null
        if (snapshot.photos.isEmpty()) return null
        var template = CollageTemplate.fromIndex(snapshot.template)
        if (!template.fitsPhotoCount(snapshot.photos.size)) template = recommendedCollageTemplate(snapshot.photos.size)
        return CollageUiState(
            photoPaths = snapshot.photos, template = template, frame = snapshot.frame,
            heading = snapshot.heading, turns = snapshot.turns,
            spacingDp = snapshot.spacing, cornerDp = snapshot.corner, resumePrompt = true, selectedPath = snapshot.selectedPath,
        )
    }
    internal suspend fun preview(state: CollageUiState, widthPx: Int): SheetResult = withContext(Dispatchers.IO) {
        renderGate.withLock {
            suspend fun render(budget: PreviewBudget) = renderCollageSheet(context, state.photoPaths,
                state.template, state.frame, state.heading, state.turns, true, state.spacingDp, state.cornerDp, budget)
            try {
                render(collagePreviewBudget(widthPx, samplePreviewResources(context)))
            } catch (_: OutOfMemoryError) {
                currentCoroutineContext().ensureActive()
                try {
                    render(PreviewBudget.Recovery)
                } catch (_: OutOfMemoryError) {
                    throw IllegalStateException("可用内存不足，暂时无法预览；草稿仍保留")
                }
            }
        }
    }
    internal suspend fun thumbnail(path: String, turns: Int) = withContext(Dispatchers.IO) {
        runCatching { loadCollagePhoto(context, path, turns, 150) }.getOrNull()
    }
    private fun notice(text: String) { _events.tryEmit(CollageUiEvent.Message(text, true)) }
    fun generate() {
        val state = _uiState.value
        if (!state.canGenerate || state.resumePrompt) return
        _uiState.value = state.copy(isGenerating = true, progressLabel = "正在保存拼图")
        viewModelScope.launch {
            try {
                val result = renderGate.withLock { export(CreateCollageUseCase.Params(photoPaths = state.photoPaths, template = state.template,
                    frame = state.frame, heading = state.heading, turns = state.turns,
                    spacing = state.spacingDp, corner = state.cornerDp)) }
                if (result.isSuccess) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        if (prefs.edit().remove("v1").commit()) state.photoPaths.forEach(::deleteOwnedCopy)
                    }
                    val uri = result.getOrThrow().toString()
                    _uiState.value = CollageUiState(resultUri = uri)
                    _events.emit(CollageUiEvent.Saved(uri))
                } else _uiState.update { it.copy(isGenerating = false, error = result.exceptionOrNull()?.message ?: "保存失败") }
            } catch (e: CancellationException) { throw e }
            catch (_: OutOfMemoryError) {
                _uiState.update { it.copy(isGenerating = false, error = "可用内存不足，拼图草稿已保留") }
            }
            catch (e: Exception) { _uiState.update { it.copy(isGenerating = false, error = e.message ?: "保存失败") } }
        }
    }
}
