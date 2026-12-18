package com.watermark.camera.ui.gallery

import com.watermark.camera.ui.design.motion.rememberWmBackMotion
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.watermark.camera.ui.design.components.WmBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.AlertDialog
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import com.watermark.camera.ui.guide.GuideStep
import com.watermark.camera.ui.guide.guideTarget
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.R
import com.watermark.camera.ui.common.DeleteFeedback
import com.watermark.camera.ui.common.rememberDeleteRequest
import com.watermark.camera.ui.common.FeedbackHost
import com.watermark.camera.ui.common.rememberFeedbackState
import com.watermark.camera.ui.common.rememberPhotoThumbnail
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmSegmented
import com.watermark.camera.ui.design.components.WmActionButton
import com.watermark.camera.ui.design.components.drawPhotoSelectionMarker
import com.watermark.camera.ui.design.components.WmEmptyState
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.components.WmIconButton
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * P-02 相册页（docs/16 §4）。
 *
 * 网格按列数适配；长按进入选择态，拼图入口保留在顶栏。
 */
@Composable
fun GalleryScreen(
    consumeDeletedUri: () -> String?,
    onBack: () -> Unit,
    onOpenViewer: (String, GalleryDateFilter, String?) -> Unit,
    onSendToCollage: (List<String>) -> Unit,
    viewModel: GalleryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()
    val photoMotion = LocalGalleryPhotoMotion.current
    val enabled by rememberUpdatedState(WmTheme.motion.long > 0)
    val tileBounds = remember { mutableMapOf<String, GalleryTileBounds>() }
    var visibleGrid by remember { mutableStateOf(Rect.Zero) }
    val viewerCallback by rememberUpdatedState(onOpenViewer)
    val dateFilter by rememberUpdatedState(state.dateFilter)
    val projectId by rememberUpdatedState(state.projectId)
    val projects by viewModel.workProjects.collectAsState()
    var projectSheet by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shareOptions by rememberSaveable { mutableStateOf(false) }
    var sharing by androidx.compose.runtime.remember { mutableStateOf(false) }
    fun startShare(privateCopies: Boolean) {
        val targets = state.items.filter { it.uri in state.selectedUris }
        if (sharing || targets.isEmpty() || targets.size > MAX_BATCH_SHARE) return
        shareOptions = false
        sharing = true
        scope.launch {
            try {
                shareGallerySelection(context, targets, privateCopies)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                feedback.error("无法准备全部选中照片，未发送任何文件")
            } finally {
                sharing = false
            }
        }
    }
    val confirmed = state.selectedUris
    val deletion = androidx.compose.runtime.key(confirmed) { rememberDeleteRequest() }
    val gridState = rememberLazyGridState()
    val closingUri = photoMotion?.closingUri
    LaunchedEffect(closingUri, state.items, state.isLoading) {
        if (closingUri != null && !state.isLoading && state.items.none { it.uri == closingUri }) photoMotion?.reset()
    }
    var openingViewer by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    var selectionHeightPx by remember { mutableIntStateOf(0) }
    val selectionHeight = if (state.selectionMode && selectionHeightPx > 0) {
        with(density) { selectionHeightPx.toDp() }
    } else if (state.selectionMode) 88.dp else 0.dp
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        openingViewer = false
        consumeDeletedUri()?.let(viewModel::onViewerDeleted)
        viewModel.refresh()
    }

    val backMotion = rememberWmBackMotion(
        preview = !state.selectionMode && !projectSheet && !shareOptions && deletion.count == 0,
        onBack = { if (state.selectionMode) viewModel.clearSelection() else onBack() },
    )

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is GalleryUiEvent.OpenViewer -> {
                    if (openingViewer) return@collect
                    openingViewer = true
                    val visibleKeys = gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.toSet()
                    val inViewport = tileBounds.filterValues { tile ->
                        visibleGrid.contains(tile.rect.topLeft) &&
                            visibleGrid.right >= tile.rect.right && visibleGrid.bottom >= tile.rect.bottom
                    }
                    photoMotion?.prepare(event.uri, inViewport, visibleKeys, enabled && !gridState.isScrollInProgress)
                    viewerCallback(event.uri, dateFilter, projectId)
                }
                is GalleryUiEvent.SendToCollage -> onSendToCollage(event.uris)
                is GalleryUiEvent.Message ->
                    if (event.isError) feedback.error(event.text) else feedback.show(event.text)
            }
        }
    }

    var lastFilter by rememberSaveable { mutableStateOf(state.dateFilter.name) }
    var lastProject by rememberSaveable { mutableStateOf(state.projectId) }
    LaunchedEffect(state.dateFilter, state.projectId) {
        if (lastFilter != state.dateFilter.name || lastProject != state.projectId) {
            lastFilter = state.dateFilter.name
            lastProject = state.projectId
            gridState.scrollToItem(0)
        }
    }

    LaunchedEffect(gridState, state.hasMore, state.isLoading) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                if (last >= 0 && state.items.isNotEmpty() && last >= state.items.size - 6) {
                    viewModel.loadMore()
                }
            }
    }

    Box(modifier = Modifier.fillMaxSize().then(backMotion).background(WmTheme.colors.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            WmTopBar(
                title = if (state.selectionMode) "已选 ${state.selectedCount} 张" else "相册",
                onBack = if (state.selectionMode) viewModel::clearSelection else onBack,
                subtitle = when {
                    state.selectionMode -> null
                    state.isLoading -> "正在读取照片…"
                    else -> "共 ${state.totalCount} 张"
                },
                actions = {
                    WmActionButton("拼图", R.drawable.ic_ui_collage, viewModel::sendSelectionToCollage,
                        enabled = !state.selectionMode || state.selectedCount >= 2,
                        modifier = Modifier.guideTarget(GuideStep.COLLAGE))

                },
            )

            Column(Modifier.fillMaxWidth().padding(horizontal = WmSpace.x4, vertical = WmSpace.x2)) {
                WmSegmented(
                    options = GalleryDateFilter.entries.map { it.label },
                    selectedIndex = state.dateFilter.ordinal,
                    onSelect = { index -> GalleryDateFilter.entries.getOrNull(index)?.let(viewModel::setDateFilter) },
                    enabled = !state.selectionMode,
                )
                // Keep height stable when a long-press initiates range selection so tiles do not
                // jump beneath the active pointer. The project action stays visible but disabled.
                if (projects.isNotEmpty()) {
                    TextButton(onClick = { projectSheet = true }, enabled = !state.selectionMode) {
                        val name = projects.firstOrNull { it.id == state.projectId }?.let { it.name + if (it.removed) "（已删除）" else "" }
                        Text(if (name == null) "筛选项目" else "项目：$name", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            when {
                state.isLoading && state.items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                state.isEmpty -> {
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                        WmEmptyState(
                            icon = painterResource(R.drawable.ic_ui_photo),
                            title = if (state.projectId != null) "该项目在所选日期没有照片" else if (state.dateFilter == GalleryDateFilter.ALL) "还没有照片" else "这个日期范围没有照片",
                            message = if (state.dateFilter == GalleryDateFilter.ALL) "拍摄后的照片会按时间顺序出现在这里。" else "您可以切回全部照片。",
                            actionLabel = if (state.projectId != null) "清除项目筛选" else if (state.dateFilter == GalleryDateFilter.ALL) "返回拍摄" else "查看全部",
                            onAction = {
                                if (state.projectId != null) viewModel.setProjectFilter(null)
                                else if (state.dateFilter == GalleryDateFilter.ALL) onBack()
                                else viewModel.setDateFilter(GalleryDateFilter.ALL)
                            },
                        )
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(state.columns),
                        state = gridState,
                        modifier = Modifier.fillMaxSize()
                            .onGloballyPositioned { visibleGrid = it.boundsInRoot() }
                            .dragSelectPhotos(gridState, viewModel),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            bottom = selectionHeight,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(WmSize.galleryGap),
                        verticalArrangement = Arrangement.spacedBy(WmSize.galleryGap),
                    ) {
                        items(items = state.items, key = { it.uri }) { item ->
                            PhotoCell(
                                item = item,
                                selectionMode = state.selectionMode,
                                selected = state.selectedUris.contains(item.uri),
                                onClick = {
                                    if (state.selectionMode) {
                                        viewModel.toggleSelection(item.uri)
                                    } else {
                                        viewModel.open(item.uri)
                                    }
                                },
                                onSelect = { viewModel.enterSelection(item.uri) },
                                onThumbnailBounds = { bounds ->
                                    if (bounds == null) tileBounds.remove(item.uri)
                                    else {
                                        tileBounds[item.uri] = bounds
                                        photoMotion?.validateClosingTile(item.uri, bounds.clipped)
                                    }
                                },
                            )
                        }
                        if (state.isLoadingMore) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(WmSize.controlRow),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.selectionMode) {
            SelectionBar(
                count = state.selectedCount,
                allSelected = state.allSelected,
                onSelectAll = viewModel::selectAll,
                onDelete = { deletion.start(state.selectedCount) },
                onShare = { shareOptions = true },
                sharing = sharing,
                onCancel = viewModel::clearSelection,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                    .onSizeChanged { selectionHeightPx = it.height },
            )
        }

        if (deletion.count > 0) {
            DeleteFeedback(
                request = deletion,
                onDelete = { viewModel.deleteSelected(confirmed) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = if (state.selectionMode) selectionHeight else WmSpace.x4),
            )
        } else {
            FeedbackHost(
                state = feedback,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = if (state.selectionMode) selectionHeight else WmSpace.x4),
            )
        }
    }
    if (shareOptions && state.selectedCount > 0) {
        AlertDialog(
            onDismissRequest = { shareOptions = false },
            title = { Text("分享 ${state.selectedCount} 张照片") },
            text = { Text("隐私副本移除文件里的定位和校验信息，照片上已印出来的地址仍可见。") },
            confirmButton = { TextButton(onClick = { startShare(true) }) { Text("分享隐私副本") } },
            dismissButton = { TextButton(onClick = { startShare(false) }) { Text("分享原照片") } },
        )
    }
    if (projectSheet) {
        WmBottomSheet(onDismiss = { projectSheet = false }, title = "筛选项目", subtitle = "日期筛选继续生效。") {
            TextButton(onClick = { viewModel.setProjectFilter(null); projectSheet = false }) {
                Text(if (state.projectId == null) "✓ 全部项目" else "全部项目")
            }
            val visibleProjects = androidx.compose.runtime.remember(projects) { projects.sortedBy { it.removed } }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                items(visibleProjects.size, key = { visibleProjects[it].id }) { index ->
                    val item = visibleProjects[index]
                    TextButton(onClick = { viewModel.setProjectFilter(item.id); projectSheet = false }) {
                        Text((if (state.projectId == item.id) "✓ " else "") + item.name +
                            if (item.removed) "（已删除）" else "")
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoCell(
    item: GalleryItem,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onSelect: () -> Unit,
    onThumbnailBounds: (GalleryTileBounds?) -> Unit,
) {
    val colors = WmTheme.colors
    val movingPhoto = LocalGalleryPhotoMotion.current?.leg?.uri == item.uri
    val markDuration = WmTheme.motion.short
    val markProgress by animateFloatAsState(
        if (selected) 1f else 0f,
        animationSpec = if (markDuration == 0) snap() else tween(markDuration, easing = FastOutSlowInEasing),
        label = "Gallery selection",
    )
    val bitmap = rememberPhotoThumbnail(item.filePath)
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val reportBounds by rememberUpdatedState(onThumbnailBounds)
    val geometry = remember(item.uri) { GalleryTileGeometry() }
    DisposableEffect(item.uri, image) {
        reportBounds(geometry.withImage(image))
        onDispose { reportBounds(null) }
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .onGloballyPositioned { coordinates ->
                val p = coordinates.positionInRoot()
                geometry.rect = Rect(p.x, p.y, p.x + coordinates.size.width, p.y + coordinates.size.height)
                geometry.clipped = coordinates.boundsInRoot()
                reportBounds(geometry.withImage(image))
            }
            .background(colors.surfaceRaised)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                onLongClick(label = "选择照片") { onSelect(); true }
                contentDescription = item.fileName
                if (selectionMode) {
                    this.selected = selected
                    stateDescription = if (selected) "已选中" else "未选中"
                }
            },
    ) {
        if (image != null && !movingPhoto) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (selectionMode) {
            val tint = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxSize()) {
                drawRect(tint.copy(alpha = markProgress * 0.28f))
            }
            Canvas(Modifier.align(Alignment.TopEnd).padding(WmSpace.x1).size(WmSize.iconBadge + 6.dp)) {
                drawPhotoSelectionMarker(center, size.minDimension / 2f, checked = selected, progress = markProgress)
            }
        }
    }
}

/** Do not invalidate composition on every scrolling pixel. */
private class GalleryTileGeometry {
    var rect = Rect.Zero
    var clipped = Rect.Zero
    fun withImage(image: androidx.compose.ui.graphics.ImageBitmap?) =
        image?.takeIf { rect.width > 0 && rect.height > 0 }?.let { GalleryTileBounds(rect, clipped, it) }
}

@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    sharing: Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WmTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .padding(horizontal = WmSpace.x4, vertical = WmSpace.x2),
    ) {
        Text(
            text = when { sharing -> "正在准备分享"; count > MAX_BATCH_SHARE -> "每次最多分享 $MAX_BATCH_SHARE 张"; else -> "已选 $count 张" },
            style = WmTypography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(WmSpace.x2))
        val selectLabel = if (allSelected) "取消全选" else "全选"
        val canShare = !sharing && count in 1..MAX_BATCH_SHARE
        val canDelete = count > 0 && !sharing
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 338.dp || density.fontScale > 1.2f) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    WmIconButton(painterResource(R.drawable.ic_ui_select_all), selectLabel, onSelectAll)
                    WmIconButton(painterResource(R.drawable.ic_ui_share), "分享", onShare, enabled = canShare)
                    WmIconButton(painterResource(R.drawable.ic_ui_delete), "删除", onDelete, enabled = canDelete)
                    WmIconButton(painterResource(R.drawable.ic_ui_close), "取消", onCancel)
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    WmActionButton(selectLabel, R.drawable.ic_ui_select_all, onSelectAll)
                    WmActionButton("分享", R.drawable.ic_ui_share, onShare, enabled = canShare)
                    WmActionButton("删除", R.drawable.ic_ui_delete, onDelete, enabled = canDelete)
                    WmActionButton("取消", R.drawable.ic_ui_close, onCancel)
                }
            }
        }
    }
}

/** Long press selects the first tile; continuing the same gesture paints over adjacent tiles. */
private fun Modifier.dragSelectPhotos(
    grid: LazyGridState,
    viewModel: GalleryViewModel,
) = pointerInput(grid) {
    val edge = 48.dp.toPx()
    val scrollSpeed = 10.dp.toPx()
    coroutineScope {
        var finger: Offset? = null
        var scrolling: Job? = null
        var anchor: Int? = null

        fun hit(from: Offset, to: Offset): Int? =
            grid.layoutInfo.visibleItemsInfo.mapNotNull { tile ->
                if (tile.key !is String) return@mapNotNull null
                val entry = galleryTileEntry(
                    from.x, from.y, to.x, to.y,
                    tile.offset.x.toFloat(), tile.offset.y.toFloat(),
                    (tile.offset.x + tile.size.width).toFloat(), (tile.offset.y + tile.size.height).toFloat(),
                )
                if (entry == null) null else entry to tile.index
            }.maxByOrNull { it.first }?.second

        fun extend(from: Offset, to: Offset) {
            val start = anchor ?: return
            val target = hit(to, to) ?: hit(from, to) ?: return
            viewModel.extendDragSelection(start, target)
        }

        fun finish() {
            finger = null
            scrolling?.cancel()
            scrolling = null
            anchor = null
            viewModel.finishDragSelection()
        }

        detectDragGesturesAfterLongPress(
            onDragStart = { at ->
                finish()
                val index = hit(at, at) ?: return@detectDragGesturesAfterLongPress
                anchor = index
                finger = at
                viewModel.beginDragSelection(index)
                scrolling = launch {
                    while (true) {
                        delay(16)
                        val position = finger ?: break
                        val bottom = (grid.layoutInfo.viewportEndOffset - grid.layoutInfo.afterContentPadding).toFloat()
                        val speed = when {
                            position.y < edge ->
                                -scrollSpeed * ((edge - position.y) / edge).coerceIn(0f, 1f)
                            position.y > bottom - edge ->
                                scrollSpeed * ((position.y - bottom + edge) / edge).coerceIn(0f, 1f)
                            else -> 0f
                        }
                        if (speed != 0f && grid.scrollBy(speed) != 0f) {
                            val target = position.copy(y = position.y.coerceIn(0f, (bottom - 1).coerceAtLeast(0f)))
                            extend(target, target)
                        }
                    }
                }
            },
            onDragEnd = ::finish,
            onDragCancel = ::finish,
        ) { change, _ ->
            val position = change.position
            extend(finger ?: position, position)
            finger = position
            change.consume()
        }
    }
}
