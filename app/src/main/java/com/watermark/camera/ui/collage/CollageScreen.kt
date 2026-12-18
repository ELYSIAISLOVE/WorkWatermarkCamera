package com.watermark.camera.ui.collage

import com.watermark.camera.ui.design.motion.rememberWmBackMotion
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.onSizeChanged
import com.watermark.camera.R
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.SheetResult
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.guide.GuidedContent
import com.watermark.camera.ui.guide.guideTarget
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.ui.design.components.WmActionButton
import com.watermark.camera.ui.design.components.WmSliderRow
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.components.WmSheetHandle
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmTypography
import com.watermark.camera.ui.design.motion.rememberWmMotionSpecs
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
    // Keep the previous saved-state type so an upgrade can safely restore the draft screen.
    var activeSheet by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = state.isGenerating || state.isImporting
    val guidePrefs = UiPrefs.get(LocalContext.current)
    var guideIndex by rememberSaveable {
        val first = !guidePrefs.getBoolean(COLLAGE_GUIDE_SEEN, false)
        mutableIntStateOf(if (first) CollageGuideStep.ADD.ordinal else -1)
    }
    val selectedIndex = state.photoPaths.indexOfFirst { it == selectedPath }
    var discard by rememberSaveable { mutableStateOf(false) }
    val canShowGuide = !state.resumePrompt && !discard && activeSheet == null && !busy
    val guideStep = CollageGuideStep.entries.getOrNull(guideIndex).takeIf { canShowGuide }
    val finishGuide = {
        guidePrefs.edit().putBoolean(COLLAGE_GUIDE_SEEN, true).apply()
        guideIndex = -1
    }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var previewEpoch by remember { mutableIntStateOf(0) }
    val motion = rememberWmMotionSpecs()
    var finishedDrop by remember { mutableStateOf<CollageDropFeedback?>(null) }
    var undoOrder by remember { mutableStateOf<CollageOrderUndo?>(null) }
    var pendingDrop by remember { mutableStateOf<CollagePendingDrop?>(null) }
    var pendingTurn by remember { mutableStateOf<CollagePendingTurn?>(null) }
    var finishedTurn by remember { mutableStateOf<CollagePhotoTurn?>(null) }
    var pendingHeader by remember { mutableStateOf<CollagePendingHeader?>(null) }
    var previewWidth by remember { mutableIntStateOf(0) }
    var workspaceSize by remember { mutableStateOf(IntSize.Zero) }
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
        activeSheet = null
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
    val back = {
        pendingDrop = null
        pendingTurn = null
        pendingHeader = null
        if (selectedPath != null && !state.resumePrompt && !busy) viewModel.select(null) else exit()
    }
    val backMotion = rememberWmBackMotion(
        preview = !busy && guideStep == null && activeSheet == null && !discard &&
            selectedPath == null && pendingDrop == null && pendingTurn == null && pendingHeader == null,
        onBack = back,
    )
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
    val immediateKey = CollageImmediateKey(state.photoPaths, state.template, state.frame, state.turns,
        state.resumePrompt, previewEpoch, previewWidth)
    val previewKey = CollagePreviewKey(immediateKey, state.heading, state.spacingDp, state.cornerDp)
    var previousImmediateKey by remember { mutableStateOf<CollageImmediateKey?>(null) }
    var lastGoodPreview by remember { mutableStateOf<Pair<List<String>, SheetResult>?>(null) }
    val preview by produceState<Pair<CollagePreviewKey, Result<SheetResult>>?>(null, previewKey) {
        if (state.photoPaths.isNotEmpty() && !state.resumePrompt && previewWidth > 0) {
            val textOrSliderEdit = previousImmediateKey == immediateKey
            previousImmediateKey = immediateKey
            if (textOrSliderEdit) delay(140)
            val rendered = try { Result.success(viewModel.preview(state, previewWidth)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
            rendered.getOrNull()?.let { lastGoodPreview = state.photoPaths to it }
            value = previewKey to rendered
        } else {
            value = null
            lastGoodPreview = null
        }
    }
    val currentPreview = preview?.takeIf { it.first == previewKey }?.second
    val result = currentPreview?.getOrNull()
    val observedDrop = pendingDrop
    val activeDrop = observedDrop?.takeIf { it.previewKey == previewKey }
    val observedTurn = pendingTurn
    val activeTurn = observedTurn?.takeIf { it.target == previewKey && currentPreview?.isFailure != true }
    val observedHeader = pendingHeader
    val headerReady = observedHeader?.takeIf {
        result != null && previewKey.matchesFrameChange(it.fromKey, it.destination)
    }
    val shownHeader = headerReady?.feedback
    val visiblePreview = if (state.photoPaths.isNotEmpty() && !state.resumePrompt) {
        activeTurn?.let { state.photoPaths to it.previous }
            ?: headerReady?.takeIf { it.feedback.removingHeader }?.let { state.photoPaths to it.previous }
            ?: activeDrop?.previous?.takeIf { currentPreview?.isFailure != true }
            ?: result?.let { state.photoPaths to it } ?: lastGoodPreview
    } else null
    val shownDrop = activeDrop?.feedback?.takeIf { currentPreview?.isFailure != true }

    LaunchedEffect(observedTurn, previewKey, result, currentPreview?.isFailure, finishedTurn) {
        val turn = observedTurn ?: return@LaunchedEffect
        if (pendingTurn === turn && (
                (previewKey != turn.from && previewKey != turn.target)
                    || currentPreview?.isFailure == true
                    || (result != null && previewKey == turn.target && finishedTurn === turn.feedback)
            )) pendingTurn = null
    }
    LaunchedEffect(observedTurn) {
        val turn = observedTurn ?: return@LaunchedEffect
        // A stalled decoder must not leave a fake rotated position on screen forever.
        delay(2_500)
        if (pendingTurn === turn) pendingTurn = null
    }
    LaunchedEffect(observedHeader, previewKey, currentPreview?.isFailure) {
        val header = observedHeader ?: return@LaunchedEffect
        if (pendingHeader === header && (
                (previewKey != header.fromKey && !previewKey.matchesFrameChange(header.fromKey, header.destination))
                    || currentPreview?.isFailure == true
            )) pendingHeader = null
    }
    LaunchedEffect(observedHeader) {
        val header = observedHeader ?: return@LaunchedEffect
        delay(2_500)
        if (pendingHeader === header) pendingHeader = null
    }
    fun rotatePhoto(path: String) {
        val previous = result ?: return
        if (previous.missing.isNotEmpty() && state.photoPaths.indexOf(path) in previous.missing) return
        pendingDrop = null
        pendingHeader = null
        finishedTurn = null
        pendingTurn = if (motion.medium > 0) CollagePendingTurn(
            CollagePhotoTurn(path, collagePaperColor(state.frame)),
            previous, previewKey, previewKey.forQuarterTurn(path),
        ) else null
        viewModel.rotate(path)
    }
    fun changeFrame(frame: CollageFrame) {
        if (frame == state.frame) return
        val preceding = pendingHeader?.takeIf { previewKey.matchesFrameChange(it.fromKey, it.destination) }
        val from = if (result == null) preceding?.fromKey else previewKey
        val previous = result ?: preceding?.previous
        pendingDrop = null
        pendingTurn = null
        pendingHeader = if (motion.medium > 0 && from != null && previous != null && frame != from.immediate.frame) {
            val removing = frame == CollageFrame.PLAIN
            CollagePendingHeader(previous, from, frame,
                CollageHeaderTurn(previous, removing, collagePaperColor(frame)))
        } else null
        viewModel.setFrame(frame)
    }
    LaunchedEffect(observedDrop, activeDrop, currentPreview, finishedDrop) {
        if (observedDrop != null && pendingDrop === observedDrop &&
            (activeDrop == null || currentPreview?.isFailure == true ||
                (result != null && finishedDrop === activeDrop.feedback))) pendingDrop = null
    }
    LaunchedEffect(activeDrop) {
        if (activeDrop != null) {
            // If there is no new raster (or the motion is interrupted), leave a usable
            // last-good preview. Saving still requires the matching current render.
            delay(2_500)
            if (pendingDrop === activeDrop) pendingDrop = null
        }
    }
    LaunchedEffect(state.photoPaths) {
        if (undoOrder?.after != state.photoPaths) undoOrder = null
    }
    GuidedContent(guideStep, onNext = {
        if (guideStep != null && guideIndex == guideStep.ordinal) {
            if (guideStep.isLast) finishGuide() else guideIndex++
        }
    }, onSkip = finishGuide) {
        Column(Modifier.fillMaxSize().then(backMotion).background(WmTheme.colors.bg).systemBarsPadding().imePadding()) {
            val hasSelection = selectedIndex >= 0 && !state.resumePrompt
            WmTopBar(title = if (hasSelection) "已选第 ${selectedIndex + 1} 张" else "拼图 · ${state.photoPaths.size} 张", onBack = back, actions = {
                WmActionButton("引导", R.drawable.ic_ui_info,
                    onClick = { guideIndex = CollageGuideStep.ADD.ordinal }, enabled = canShowGuide)
                if (!hasSelection && state.photoPaths.isNotEmpty() && !state.resumePrompt) {
                    WmActionButton("丢弃草稿", R.drawable.ic_ui_delete, { discard = true }, enabled = !busy)
                }
            })
            if (!state.resumePrompt && state.photoPaths.isNotEmpty()) {
                // Keep the preview steady when a long press selects a photo or a move completes.
                Row(
                    Modifier.fillMaxWidth().height(48.dp).guideTarget(CollageGuideStep.EDIT)
                        .background(WmTheme.colors.surfaceRaised)
                        .horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasSelection) {
                        WmActionButton("替换", R.drawable.ic_ui_replace, { pick(selectedIndex) }, enabled = !busy)
                        WmActionButton("旋转 90°", R.drawable.ic_ui_rotate,
                            { selectedPath?.let(::rotatePhoto) },
                            enabled = !busy && pendingTurn == null && shownDrop == null &&
                                result?.missing?.contains(selectedIndex) == false)
                        WmActionButton("移除", R.drawable.ic_ui_delete,
                            { viewModel.remove(selectedIndex) }, enabled = !busy)
                    } else {
                        val hint = when {
                            result?.missing?.isNotEmpty() == true -> "有照片缺失，可长按后替换"
                            state.photoPaths.size == 1 -> "再添加一张即可保存"
                            else -> "长按松手选中 · 长按后拖动排序"
                        }
                        Text(hint, style = WmTypography.bodySmall, maxLines = 1)
                    }
                    undoOrder?.takeIf { it.after == state.photoPaths }?.let { undo ->
                        WmActionButton("撤销排序", R.drawable.ic_ui_undo, {
                            pendingDrop = null
                            viewModel.undoOrder(undo)
                            undoOrder = null
                        }, enabled = !busy)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).onSizeChanged {
                if (workspaceSize != IntSize.Zero && workspaceSize != it) {
                    pendingDrop = null
                    pendingTurn = null
                    pendingHeader = null
                }
                workspaceSize = it
                if (it.width > 0) previewWidth = ((it.width + 63) / 64 * 64).coerceAtMost(1800)
            }) {
                if (visiblePreview != null) {
                    val (displayedPaths, displayedResult) = visiblePreview
                    CollageWorkspace(displayedResult, displayedPaths, selectedPath,
                        enabled = !busy && shownDrop == null && shownHeader == null && pendingTurn == null &&
                            result != null && guideStep == null && activeSheet == null && !discard,
                        onSelect = viewModel::select,
                        onMove = { drop ->
                            viewModel.movePhoto(drop.source, drop.target)?.let { order ->
                                finishedDrop = null
                                pendingDrop = if (motion.medium > 0) CollagePendingDrop(
                                    drop, order, displayedPaths to displayedResult,
                                    previewKey.forOrder(order.after),
                                ) else null
                                undoOrder = order
                            }
                        },
                        pendingDrop = shownDrop,
                        animateGrid = state.template == CollageTemplate.Grid9 ||
                            state.template == CollageTemplate.Grid2 || state.template == CollageTemplate.Grid4,
                        fixedCellGeometry = state.template == CollageTemplate.Grid2 || state.template == CollageTemplate.Grid4,
                        photoTurn = activeTurn?.feedback,
                        onPhotoTurnFinished = { finishedTurn = it },
                        headerTurn = shownHeader,
                        onHeaderTurnFinished = { if (pendingHeader?.feedback === it) pendingHeader = null },
                        onDropAnimationFinished = { finishedDrop = it },
                        modifier = Modifier.fillMaxSize())
                    if (currentPreview?.isFailure == true) {
                        Column(
                            Modifier.align(Alignment.TopCenter).padding(8.dp)
                                .background(WmTheme.colors.surface, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val reason = currentPreview.exceptionOrNull()?.message?.takeIf { it.startsWith("可用内存") }
                            Text(reason ?: "预览更新失败，显示的是上一次效果。", color = WmTheme.colors.error,
                                maxLines = 3, overflow = TextOverflow.Ellipsis)
                            WmActionButton("重试预览", R.drawable.ic_ui_rotate, { previewEpoch++ }, enabled = !busy)
                        }
                    } else if (result == null) {
                        CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp))
                    }
                } else if (!state.resumePrompt) {
                    Column(Modifier.align(Alignment.Center).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            state.photoPaths.isEmpty() -> {
                                Text("选至少 2 张照片开始拼图", modifier = Modifier.guideTarget(CollageGuideStep.EDIT))
                                WmActionButton("从手机相册选照片", R.drawable.ic_ui_photo, { pick() }, enabled = !busy)
                            }
                            currentPreview?.isFailure == true -> {
                                Text(currentPreview.exceptionOrNull()?.message?.takeIf { it.startsWith("可用内存") }
                                    ?: "照片无法预览，请尝试替换。", color = WmTheme.colors.error)
                                WmActionButton("重试预览", R.drawable.ic_ui_rotate, { previewEpoch++ }, enabled = !busy)
                            }
                            else -> CircularProgressIndicator(Modifier.size(28.dp))
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                (state.error ?: message)?.let { Text(it, color = WmTheme.colors.error, maxLines = 2) }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stacked = stackCollageFooter(maxWidth.value, LocalDensity.current.fontScale)
                    val actions: @Composable () -> Unit = {
                        WmActionButton("添加", R.drawable.ic_ui_add, { pick() },
                            enabled = !busy && !state.resumePrompt, modifier = Modifier.guideTarget(CollageGuideStep.ADD))
                        WmActionButton("样式", R.drawable.ic_ui_style, { activeSheet = "style" },
                            enabled = !busy && !state.resumePrompt && state.photoPaths.size >= 2,
                            modifier = Modifier.guideTarget(CollageGuideStep.STYLE))
                    }
                    val save: @Composable (Modifier) -> Unit = { modifier ->
                        WmPrimaryButton(text = when {
                            state.isGenerating -> "保存中…"
                            state.isImporting -> "读取中…"
                            else -> "保存拼图"
                        }, onClick = { message = null; viewModel.generate() },
                            enabled = state.canGenerate && result?.missing?.isEmpty() == true && !state.resumePrompt &&
                                shownDrop == null && pendingTurn == null && shownHeader == null,
                            icon = painterResource(R.drawable.ic_ui_save),
                            busy = busy, modifier = modifier.guideTarget(CollageGuideStep.SAVE))
                    }
                    if (stacked) Column {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)) { actions() }
                        save(Modifier.fillMaxWidth())
                    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        actions()
                        save(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    if (activeSheet == "style" && !state.resumePrompt) {
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = WmTheme.colors.surfaceRaised,
            contentColor = WmTheme.colors.onSurface,
            scrimColor = WmTheme.colors.scrim,
            dragHandle = { WmSheetHandle() },
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = WmSize.sheetMaxWidth).fillMaxWidth().imePadding()
                    .navigationBarsPadding().padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("版式与外框", style = WmTypography.bodyMedium, modifier = Modifier.weight(1f),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        WmActionButton("完成", R.drawable.ic_ui_check, { activeSheet = null })
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("照片版式", style = WmTypography.bodyMedium)
                        if (state.template == CollageTemplate.Grid9) {
                            Text("每行 3 张，最多 27 张；保留整张照片。", style = WmTypography.bodySmall)
                        }
                        CollageLayoutPicker(state.template, state.photoPaths.size, enabled = !busy,
                            onSelect = viewModel::setTemplate)
                        Text("表头与外框", style = WmTypography.bodyMedium)
                        CollageFramePicker(state.frame, enabled = !busy, onSelect = ::changeFrame)
                        if (state.frame != CollageFrame.PLAIN) {
                            val h = state.heading
                            OutlinedTextField(h.title, { viewModel.setHeading(h.copy(title = it)) }, label = { Text("标题") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(h.project, { viewModel.setHeading(h.copy(project = it)) }, label = { Text("项目（可选）") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(h.note, { viewModel.setHeading(h.copy(note = it)) }, label = { Text("备注（可选）") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                        }
                        WmActionButton(if (showMore) "收起更多" else "更多", R.drawable.ic_ui_chevron_down, { showMore = !showMore })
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
    }
    if (state.resumePrompt && !discard) AlertDialog(
        onDismissRequest = onBack, title = { Text("继续上次拼图？") },
        text = { Text("上次的照片顺序、表头和样式已保存在本机。继续时会尝试加入本次在相册勾选的照片。") },
        confirmButton = { WmActionButton("继续上次拼图", R.drawable.ic_ui_redo, viewModel::resume) },
        dismissButton = { WmActionButton("丢弃并新建", R.drawable.ic_ui_delete, { discard = true }) },
    )
    if (discard) AlertDialog(
        onDismissRequest = { discard = false }, title = { Text("丢弃这份草稿？") },
        text = { Text("已选照片和版式不会保留，原照片不会删除。") },
        confirmButton = { WmActionButton("丢弃草稿", R.drawable.ic_ui_delete, { viewModel.discard(); discard = false }) },
        dismissButton = { WmActionButton("取消", R.drawable.ic_ui_close, { discard = false }) },
    )
}


private data class CollagePendingDrop(
    val feedback: CollageDropFeedback,
    val order: CollageOrderUndo,
    val previous: Pair<List<String>, SheetResult>,
    val previewKey: CollagePreviewKey,
)

private data class CollagePendingTurn(
    val feedback: CollagePhotoTurn,
    val previous: SheetResult,
    val from: CollagePreviewKey,
    val target: CollagePreviewKey,
)

private data class CollagePendingHeader(
    val previous: SheetResult,
    val fromKey: CollagePreviewKey,
    val destination: CollageFrame,
    val feedback: CollageHeaderTurn,
)
