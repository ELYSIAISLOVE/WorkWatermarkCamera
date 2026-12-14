package com.watermark.camera.ui.collage

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.R
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.ui.common.FeedbackHost
import com.watermark.camera.ui.common.rememberFeedbackState
import com.watermark.camera.ui.common.rememberPhotoThumbnail
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmChip
import com.watermark.camera.ui.design.components.WmEmptyState
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.components.WmSectionHeader
import com.watermark.camera.ui.design.components.WmSliderRow
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography

/**
 * P-05 拼图页（docs/16 §4）。
 *
 * 照片由相册页经 [CollageHandoff] 交接进来；模板、文字、间距、圆角四项在
 * 一屏内完成，生成过程用确定型进度条，不出现环形转圈。
 */
@Composable
fun CollageScreen(
    onBack: () -> Unit,
    onOpenResult: (String) -> Unit,
    viewModel: CollageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()
    val scroll = rememberScrollState()

    LaunchedEffect(Unit) {
        val pending = CollageHandoff.take()
        if (pending.isNotEmpty()) viewModel.setPhotos(pending)
        viewModel.events.collect { event ->
            when (event) {
                is CollageUiEvent.Saved -> onOpenResult(event.uri)
                is CollageUiEvent.Message ->
                    if (event.isError) feedback.error(event.text) else feedback.show(event.text)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            WmTopBar(title = "拼图", onBack = onBack)

            if (state.photoPaths.isEmpty()) {
                WmEmptyState(
                    icon = painterResource(R.drawable.ic_ui_collage),
                    title = "还没有选择照片",
                    message = "回到相册，长按选择 2 张以上照片后再点拼图。",
                    actionLabel = "返回相册",
                    onAction = onBack,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(scroll)
                        .padding(bottom = WmSpace.x6),
                ) {
                    PhotoStrip(paths = state.photoPaths)

                    WmSectionHeader(
                        title = "版式",
                        trailing = "需要 ${state.requiredCount} 张",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = WmSpace.x4),
                        horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
                    ) {
                        CollageTemplate.ALL.forEach { template ->
                            WmChip(
                                text = template.displayName,
                                selected = state.template == template,
                                onClick = { viewModel.setTemplate(template) },
                                minHeight = WmSize.templateChip,
                            )
                        }
                    }

                    WmSectionHeader(title = "文字")
                    OutlinedTextField(
                        value = state.projectText,
                        onValueChange = viewModel::setProjectText,
                        label = { Text("项目名称（可选）") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = WmSpace.x4),
                    )
                    Spacer(Modifier.height(WmSpace.x2))
                    Text(
                        text = "地点：${state.locationText.ifEmpty { "定位中…" }}",
                        style = WmTypography.bodySmall,
                        color = WmTheme.colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = WmSpace.x4),
                    )

                    WmSectionHeader(title = "排版")
                    WmSliderRow(
                        title = "间距",
                        valueText = "${state.spacingDp.toInt()} dp",
                        value = state.spacingDp,
                        onValueChange = viewModel::setSpacing,
                        valueRange = 0f..24f,
                        modifier = Modifier.padding(horizontal = WmSpace.x4),
                    )
                    WmSliderRow(
                        title = "圆角",
                        valueText = "${state.cornerDp.toInt()} dp",
                        value = state.cornerDp,
                        onValueChange = viewModel::setCorner,
                        valueRange = 0f..32f,
                        modifier = Modifier.padding(horizontal = WmSpace.x4),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = WmSpace.x4, vertical = WmSpace.x3),
                    verticalArrangement = Arrangement.spacedBy(WmSpace.x2),
                ) {
                    if (state.isGenerating) {
                        Text(
                            text = state.progressLabel.ifEmpty { "正在生成…" },
                            style = WmTypography.bodySmall,
                            color = WmTheme.colors.onSurfaceVariant,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(WmRadius.small))
                                .background(WmTheme.colors.onSurfaceVariant.copy(alpha = 0.2f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(state.progress.coerceIn(0f, 1f))
                                    .height(4.dp)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    } else {
                        if (!state.countSatisfied) {
                            Text(
                                text = "已选 ${state.photoPaths.size} 张，${state.template.displayName} 需要 ${state.requiredCount} 张。",
                                style = WmTypography.bodySmall,
                                color = WmTheme.colors.onSurfaceVariant,
                            )
                        }
                        WmPrimaryButton(
                            text = "生成拼图",
                            onClick = viewModel::generate,
                            enabled = state.canGenerate,
                            modifier = Modifier.fillMaxWidth(),
                        )
                }
                }
            }
        }

        FeedbackHost(
            state = feedback,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(bottom = WmSize.controlRow),
        )
    }
}

@Composable
private fun PhotoStrip(paths: List<String>) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = WmSpace.x3),
        contentPadding = PaddingValues(horizontal = WmSpace.x4),
        horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
    ) {
        items(items = paths, key = { it }) { path ->
            val bitmap = rememberPhotoThumbnail(path, width = 56.dp, height = 56.dp)
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(WmRadius.medium))
                    .background(WmTheme.colors.surfaceRaised),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
