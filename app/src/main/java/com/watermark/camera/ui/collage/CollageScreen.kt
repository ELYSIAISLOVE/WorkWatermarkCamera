package com.watermark.camera.ui.collage

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.SheetResult
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.components.WmSliderRow
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.tokens.WmTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CollageScreen(onBack: () -> Unit, onOpenResult: (String) -> Unit, viewModel: CollageViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    var replace by rememberSaveable { mutableStateOf<String?>(null) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    val selectedPath = state.selectedPath
    var tool by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = state.isGenerating || state.isImporting
    val selectedIndex = state.photoPaths.indexOfFirst { it == selectedPath }
    var discard by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var previewEpoch by remember { mutableIntStateOf(0) }
    // A photo can be removed in the system gallery while this draft is in the background.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        previewEpoch++
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        viewModel.importPhotos(it)
    }
    val replacementPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = replace
        if (uri != null && target != null) viewModel.importPhotos(listOf(uri), target)
        replace = null
    }
    fun pick(index: Int = -1) {
        tool = null
        if (index < 0) picker.launch(arrayOf("image/*"))
        else {
            replace = state.photoPaths.getOrNull(index) ?: return
            replacementPicker.launch(arrayOf("image/*"))
        }
    }
    val exit = {
        if (!state.isGenerating && !state.isImporting) {
            viewModel.flushDraft()
            onBack()
        }
    }
    val back = { if (selectedPath != null && !state.resumePrompt && !busy) viewModel.select(null) else exit() }
    BackHandler(onBack = back)
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        if (!state.isGenerating && !state.isImporting) viewModel.flushDraft()
    }
    LaunchedEffect(Unit) {
        CollageHandoff.take().takeIf { it.isNotEmpty() }?.let(viewModel::setPhotos)
        viewModel.events.collect { event ->
            when (event) {
                is CollageUiEvent.Saved -> onOpenResult(event.uri)
                is CollageUiEvent.Message -> message = event.text
            }
        }
    }
    val previewKey = listOf(state.photoPaths, state.template, state.frame, state.heading, state.turns,
        state.resumePrompt, state.spacingDp, state.cornerDp, state.error.orEmpty(), previewEpoch)
    val preview by produceState<Pair<List<Any>, Result<SheetResult>>?>(null, previewKey) {
        if (state.photoPaths.isNotEmpty() && !state.resumePrompt) {
            delay(140)
            value = previewKey to try { Result.success(viewModel.preview(state)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
        } else value = null
    }
    val currentPreview = preview?.takeIf { it.first == previewKey }?.second
    val result = currentPreview?.getOrNull()
    val visiblePreview = if (state.photoPaths.isNotEmpty() && !state.resumePrompt) preview?.second?.getOrNull() else null
    Column(Modifier.fillMaxSize().background(WmTheme.colors.bg).systemBarsPadding().imePadding()) {
        val hasSelection = selectedIndex >= 0 && !state.resumePrompt
        WmTopBar(title = if (hasSelection) "已选第 ${selectedIndex + 1} 张" else "拼图 · ${state.photoPaths.size} 张", onBack = back, actions = {
            if (hasSelection) {
                TextButton(onClick = { pick(selectedIndex) }, enabled = !busy) {
                    Text("替换", color = if (busy) WmTheme.colors.onSurfaceVariant else WmTheme.colors.primary)
                }
                TextButton(onClick = { selectedPath?.let(viewModel::rotate) },
                    enabled = !busy && result?.missing?.contains(selectedIndex) == false) { Text("旋转 90°") }
            } else if (state.photoPaths.isNotEmpty() && !state.resumePrompt) {
                TextButton(onClick = { discard = true }, enabled = !busy) { Text("丢弃草稿") }
            }
        })
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (visiblePreview != null) {
                val displayedPaths = if (result != null) state.photoPaths else emptyList()
                CollageWorkspace(visiblePreview, displayedPaths, selectedPath, !busy && result != null,
                    onSelect = viewModel::select, onMove = viewModel::movePhoto,
                    modifier = Modifier.fillMaxSize())
                if (currentPreview?.isFailure == true) {
                    Column(
                        Modifier.align(Alignment.TopCenter).padding(8.dp)
                            .background(WmTheme.colors.surface, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("预览更新失败，显示的是上一次效果。", color = WmTheme.colors.error)
                        TextButton(onClick = { previewEpoch++ }, enabled = !busy) { Text("重试预览") }
                    }
                } else if (result == null) {
                    CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp))
                }
            } else if (!state.resumePrompt) {
                Column(Modifier.align(Alignment.Center).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        state.photoPaths.isEmpty() -> {
                            Text("选至少 2 张照片开始拼图")
                            TextButton(onClick = { pick() }, enabled = !busy) { Text("从手机相册选照片") }
                        }
                        currentPreview?.isFailure == true -> {
                            Text("照片无法预览，请尝试替换。", color = WmTheme.colors.error)
                            TextButton(onClick = { previewEpoch++ }, enabled = !busy) { Text("重试预览") }
                        }
                        else -> CircularProgressIndicator(Modifier.size(28.dp))
                    }
                }
            }
        }
        if (!state.resumePrompt && state.photoPaths.isNotEmpty()) {
            val hint = when {
                result?.missing?.isNotEmpty() == true -> "有照片缺失，可长按后替换"
                selectedIndex >= 0 -> "已选第 ${selectedIndex + 1} 张 · 长按后拖动可排序"
                state.photoPaths.size == 1 -> "再添加一张即可保存"
                else -> "长按松手选中 · 长按后拖动排序"
            }
            Text(hint, style = WmTypography.bodySmall, maxLines = 1,
                modifier = Modifier.padding(start = 12.dp, top = 4.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            (state.error ?: message)?.let { Text(it, color = WmTheme.colors.error, maxLines = 2) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = { pick() }, enabled = !busy && !state.resumePrompt) { Text("添加") }
                TextButton(onClick = { tool = "photos" }, enabled = !busy && !state.resumePrompt && state.photoPaths.isNotEmpty()) { Text("照片") }
                TextButton(onClick = { tool = "style" }, enabled = !busy && !state.resumePrompt && state.photoPaths.size >= 2) { Text("样式") }
                WmPrimaryButton(text = when {
                    state.isGenerating -> "保存中…"
                    state.isImporting -> "读取中…"
                    else -> "保存拼图"
                }, onClick = { message = null; viewModel.generate() },
                    enabled = state.canGenerate && result?.missing?.isEmpty() == true && !state.resumePrompt,
                    modifier = Modifier.weight(1f))
            }
        }
    }
    if (tool != null && !state.resumePrompt) {
        ModalBottomSheet(onDismissRequest = { tool = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (tool == "photos") "照片顺序" else "版式与外框", style = WmTypography.bodyMedium)
                    TextButton(onClick = { tool = null }) { Text("完成") }
                }
                if (tool == "photos") {
                    Text("也可以回到预览，直接长按照片拖动。", style = WmTypography.bodySmall)
                    state.photoPaths.forEachIndexed { index, path ->
                        val missing = result?.missing?.contains(index) == true
                        if (selectedIndex < 0 || selectedPath == path || missing) {
                            Text((if (selectedPath == path) "已选 · " else "") + "第 ${index + 1} 张" + if (missing) " · 照片缺失" else "",
                                color = if (missing) WmTheme.colors.error else WmTheme.colors.onSurface, style = WmTypography.bodyMedium)
                            FlowRow {
                                TextButton(onClick = { viewModel.move(index, -1) }, enabled = index > 0 && !busy) { Text("前移") }
                                TextButton(onClick = { viewModel.move(index, 1) }, enabled = index < state.photoPaths.lastIndex && !busy) { Text("后移") }
                                TextButton(onClick = { viewModel.rotate(path); tool = null }, enabled = !busy && !missing) { Text("旋转 90°") }
                                TextButton(onClick = { pick(index) }, enabled = !busy) { Text("替换") }
                                TextButton(onClick = { viewModel.remove(index); viewModel.select(null); tool = null }, enabled = !busy) { Text("移除") }
                            }
                        }
                    }
                    if (selectedIndex >= 0) TextButton(onClick = { viewModel.select(null) }) { Text("显示全部照片") }
                } else {
                    Text("照片版式", style = WmTypography.bodyMedium)
                    if (state.template == CollageTemplate.Grid9) {
                        Text("每行 3 张，最多 27 张；保留整张照片。", style = WmTypography.bodySmall)
                    }
                    FlowRow {
                        CollageTemplate.ALL.forEach { layout ->
                            TextButton(onClick = { viewModel.setTemplate(layout) }, enabled = !busy && layout.fitsPhotoCount(state.photoPaths.size)) {
                                Text((if (state.template == layout) "✓ " else "") + layout.displayName)
                            }
                        }
                    }
                    Text("拼图外框", style = WmTypography.bodyMedium)
                    FlowRow {
                        CollageFrame.entries.forEach { frame ->
                            TextButton(onClick = { viewModel.setFrame(frame) }, enabled = !busy) {
                                Text((if (state.frame == frame) "✓ " else "") + frame.label)
                            }
                        }
                    }
                    if (state.frame != CollageFrame.PLAIN) {
                        val h = state.heading
                        OutlinedTextField(h.title, { viewModel.setHeading(h.copy(title = it.take(32))) }, label = { Text("标题") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(h.project, { viewModel.setHeading(h.copy(project = it.take(38))) }, label = { Text("项目（可选）") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(h.note, { viewModel.setHeading(h.copy(note = it.take(38))) }, label = { Text("备注（可选）") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { showMore = !showMore }) { Text(if (showMore) "收起更多" else "更多") }
                    if (showMore) {
                        WmSliderRow("照片间距", valueText = state.spacingDp.toInt().toString(), value = state.spacingDp,
                            onValueChange = viewModel::setSpacing, valueRange = 0f..24f, enabled = !busy)
                        if (state.frame != CollageFrame.PLAIN) {
                            WmSliderRow("外框圆角", valueText = state.cornerDp.toInt().toString(), value = state.cornerDp,
                                onValueChange = viewModel::setCorner, valueRange = 0f..24f, enabled = !busy)
                        }
                    }
                }
            }
        }
    }
    if (state.resumePrompt && !discard) AlertDialog(
        onDismissRequest = onBack, title = { Text("继续上次拼图？") },
        text = { Text("上次的照片顺序、表头和样式已保存在本机。继续时会尝试加入本次在相册勾选的照片。") },
        confirmButton = { TextButton(onClick = viewModel::resume) { Text("继续上次拼图") } },
        dismissButton = { TextButton(onClick = { discard = true }) { Text("丢弃并新建") } },
    )
    if (discard) AlertDialog(
        onDismissRequest = { discard = false }, title = { Text("丢弃这份草稿？") },
        text = { Text("已选照片和版式不会保留，原照片不会删除。") },
        confirmButton = { TextButton(onClick = { viewModel.discard(); discard = false }) { Text("丢弃草稿") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("取消") } },
    )
}
