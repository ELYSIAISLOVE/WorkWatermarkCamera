package com.watermark.camera.ui.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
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
import com.watermark.camera.ui.design.components.WmIconButton
import com.watermark.camera.ui.design.components.WmSecondaryButton
import com.watermark.camera.ui.design.components.WmEmptyState
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography

/**
 * P-02 相册页（docs/16 §4）。
 *
 * 网格按列数自适应；长按进入选择态，选择态底部只给「删除 / 取消」两个动作，
 * 拼图入口放顶栏，避免底部动作超过两项。
 */
@Composable
fun GalleryScreen(
    consumeDeletedUri: () -> String?,
    onBack: () -> Unit,
    onOpenViewer: (String) -> Unit,
    onSendToCollage: (List<String>) -> Unit,
    viewModel: GalleryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()
    val confirmed = state.selectedUris
    val deletion = androidx.compose.runtime.key(confirmed) { rememberDeleteRequest() }
    val gridState = rememberLazyGridState()
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        consumeDeletedUri()?.let(viewModel::onViewerDeleted)
        viewModel.refresh()
    }

    BackHandler { if (state.selectionMode) viewModel.clearSelection() else onBack() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is GalleryUiEvent.OpenViewer -> onOpenViewer(event.uri)
                is GalleryUiEvent.SendToCollage -> onSendToCollage(event.uris)
                is GalleryUiEvent.Message ->
                    if (event.isError) feedback.error(event.text) else feedback.show(event.text)
            }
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

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            WmTopBar(
                title = if (state.selectionMode) "已选 ${state.selectedCount} 张" else "相册",
                onBack = if (state.selectionMode) viewModel::clearSelection else onBack,
                subtitle = if (state.selectionMode) null else "共 ${state.totalCount} 张",
                actions = {
                    WmIconButton(
                        icon = painterResource(R.drawable.ic_ui_collage),
                        contentDescription = "拼图",
                        onClick = viewModel::sendSelectionToCollage,
                        enabled = state.selectedCount >= 2,
                    )
                },
            )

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
                            title = "还没有照片",
                            message = "拍摄后的照片会按时间顺序出现在这里。",
                            actionLabel = "返回拍摄",
                            onAction = onBack,
                        )
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(state.columns),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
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
                                onLongClick = { viewModel.enterSelection(item.uri) },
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
                onCancel = viewModel::clearSelection,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        if (deletion.count > 0) {
            DeleteFeedback(
                request = deletion,
                onDelete = { viewModel.deleteSelected(confirmed) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = if (state.selectionMode) 88.dp else WmSpace.x4),
            )
        } else {
            FeedbackHost(
                state = feedback,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = if (state.selectionMode) 88.dp else WmSpace.x4),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCell(
    item: GalleryItem,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = WmTheme.colors
    val bitmap = rememberPhotoThumbnail(item.filePath)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(colors.surfaceRaised)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics(mergeDescendants = true) {
                contentDescription = item.fileName
                if (selectionMode) {
                    this.selected = selected
                    stateDescription = if (selected) "已选中" else "未选中"
                }
            },
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (selectionMode) {
            if (selected) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                )
            }
            Icon(
                painter = painterResource(
                    if (selected) R.drawable.ic_ui_check_circle else R.drawable.ic_ui_check
                ),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(WmSpace.x1)
                    .size(WmSize.iconBadge + 6.dp),
            )
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WmTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .systemBarsPadding()
            .padding(horizontal = WmSpace.x4, vertical = WmSpace.x2),
    ) {
        Text(
            text = "已选 $count 张",
            style = WmTypography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(WmSpace.x2))
        Row(horizontalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
            WmSecondaryButton(
                text = if (allSelected) "取消全选" else "全选",
                onClick = onSelectAll,
                modifier = Modifier.weight(1f),
            )
            WmSecondaryButton(
                text = "删除",
                onClick = onDelete,
                modifier = Modifier.weight(1f),
            )
            WmSecondaryButton(
                text = "取消",
                onClick = onCancel,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
