package com.watermark.camera.ui.collage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.R
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.ui.common.FeedbackHost
import com.watermark.camera.ui.common.rememberFeedbackState
import com.watermark.camera.ui.common.rememberPhotoThumbnail
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmEmptyState
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.components.WmSliderRow
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography

@Composable
fun CollageScreen(
    onBack: () -> Unit,
    onOpenResult: (String) -> Unit,
    viewModel: CollageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()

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

    Box(Modifier.fillMaxSize().background(WmTheme.colors.bg).systemBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            WmTopBar(title = "拼图", onBack = onBack)
            if (state.photoPaths.isEmpty()) {
                WmEmptyState(
                    icon = painterResource(R.drawable.ic_ui_collage),
                    title = "还没有选择照片",
                    message = "回到相册，长按选择至少 2 张照片。",
                    actionLabel = "返回相册",
                    onAction = onBack,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                    val sideBySide = maxWidth >= 600.dp && maxWidth > maxHeight
                    val editor = Modifier.verticalScroll(rememberScrollState()).padding(WmSpace.x4)
                    if (sideBySide) {
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            CollagePreview(state, Modifier.weight(1f).fillMaxSize())
                            Column(Modifier.weight(1f).then(editor)) { Controls(state, viewModel) }
                        }
                    } else {
                        val previewHeight = (maxHeight * 0.49f).coerceIn(150.dp, 420.dp)
                        Column(Modifier.fillMaxSize().then(editor)) {
                            CollagePreview(state, Modifier.fillMaxWidth().height(previewHeight))
                            Controls(state, viewModel)
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = WmSpace.x4, vertical = WmSpace.x3),
                    verticalArrangement = Arrangement.spacedBy(WmSpace.x2),
                ) {
                    if (state.isGenerating) {
                        Text(state.progressLabel, style = WmTypography.bodySmall)
                        LinearProgressIndicator(progress = state.progress, modifier = Modifier.fillMaxWidth())
                    } else {
                        if (!state.countSatisfied || state.usedCount < state.photoPaths.size) {
                            Text(
                                if (!state.countSatisfied) "请返回相册，至少选择 2 张可用照片。"
                                else "已选 ${state.photoPaths.size} 张，${state.template.displayName}仅使用前 ${state.usedCount} 张。",
                                style = WmTypography.bodySmall,
                                color = WmTheme.colors.warning,
                            )
                        }
                        WmPrimaryButton(
                            text = "生成拼图 · ${state.usedCount} 张",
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
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = WmSize.controlRow),
        )
    }
}

@Composable
private fun Controls(state: CollageUiState, viewModel: CollageViewModel) {
    val colors = WmTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(vertical = WmSpace.x3).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(WmSpace.x1),
    ) {
        CollageTemplate.ALL.forEach { template ->
            val selected = template == state.template
            val enough = state.photoPaths.size >= template.minimumPhotos
            val tint = when {
                !enough -> colors.onSurfaceDisabled
                selected -> colors.primaryText
                else -> colors.onSurface
            }
            val shape = RoundedCornerShape(WmRadius.medium)
            Column(
                modifier = Modifier.weight(1f).clip(shape)
                    .background(if (selected) colors.primaryContainer else colors.surface)
                    .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                    .selectable(
                        selected = selected,
                        enabled = enough && !state.isGenerating,
                        role = Role.RadioButton,
                        onClick = { viewModel.setTemplate(template) },
                    ).padding(vertical = WmSpace.x2),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(WmSpace.x1),
            ) {
                LayoutGlyph(template, tint)
                Text(
                    text = when (template) {
                        CollageTemplate.Grid2 -> "并排"
                        CollageTemplate.VerticalLong -> "长图"
                        else -> template.displayName
                    },
                    style = WmTypography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = tint,
                )
            }
        }
    }
    if (state.template == CollageTemplate.VerticalLong) {
        OutlinedTextField(
            value = state.projectText,
            onValueChange = viewModel::setProjectText,
            enabled = !state.isGenerating,
            label = { Text("项目名称（可选）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "长图底部附时间、地点和项目名称\n地点：${state.locationText.ifBlank { "未获取位置" }}",
            style = WmTypography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(vertical = WmSpace.x2),
        )
    } else {
        WmSliderRow(
            title = "间距", valueText = "${state.spacingDp.toInt()} dp",
            value = state.spacingDp, onValueChange = viewModel::setSpacing,
            valueRange = 0f..24f, enabled = !state.isGenerating,
        )
        WmSliderRow(
            title = "圆角", valueText = "${state.cornerDp.toInt()} dp",
            value = state.cornerDp, onValueChange = viewModel::setCorner,
            valueRange = 0f..32f, enabled = !state.isGenerating,
        )
    }
}

private val CollageTemplate.columns: Int
    get() = when (this) {
        CollageTemplate.VerticalLong -> 1
        CollageTemplate.Grid9 -> 3
        else -> 2
    }

@Composable
private fun LayoutGlyph(template: CollageTemplate, tint: Color) {
    Canvas(Modifier.size(32.dp)) {
        val cols = template.columns
        val rows = if (cols == 1) 3 else template.maxPhotos / cols
        val gap = 2.dp.toPx()
        val width = if (cols == 1) size.width * 0.62f else size.width
        val height = if (rows == 1) (width - gap) / 2 else size.height
        val cell = Size((width + gap) / cols - gap, (height + gap) / rows - gap)
        repeat(rows * cols) { index ->
            drawRoundRect(
                color = tint,
                topLeft = Offset(
                    (size.width - width) / 2 + index % cols * (cell.width + gap),
                    (size.height - height) / 2 + index / cols * (cell.height + gap),
                ),
                size = cell,
                cornerRadius = CornerRadius(1.5.dp.toPx()),
            )
        }
    }
}

/** 预览复用采样缩略图，拖动时仅更新几何参数，不重新解码或调用生成引擎。 */
@Composable
private fun CollagePreview(state: CollageUiState, modifier: Modifier) {
    val cols = state.template.columns
    val paths = state.photoPaths.take(state.usedCount)
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(WmRadius.medium)).background(Color(0xFF101315))
            .semantics { contentDescription = "${state.template.displayName}预览，${paths.size} 张照片" }
            .padding(WmSpace.x3),
        contentAlignment = Alignment.Center,
    ) {
        if (cols == 1) {
            Column(
                Modifier.width(minOf(maxWidth, 320.dp)).verticalScroll(rememberScrollState())
                    .background(Color.White),
                verticalArrangement = Arrangement.spacedBy(minOf(maxWidth, 320.dp) * (8f / 1440f)),
            ) {
                paths.forEach { path ->
                    val bitmap = rememberPhotoThumbnail(path, 160.dp, 160.dp)
                    val ratio = if (bitmap != null) bitmap.width.toFloat() / bitmap.height else 0.75f
                    Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(WmTheme.colors.surfaceVariant)) {
                        if (bitmap != null) {
                            Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                    }
                }
            }
        } else {
            // 引擎输出宽 1440 px，格子正方形，双图只排一行。
            val rows = state.template.maxPhotos / cols
            val density = LocalDensity.current.density
            val spacingRatio = (state.spacingDp * density).toInt() / 1440f
            val width = minOf(maxWidth, if (rows == 1) maxHeight * 2f / (1f - spacingRatio) else maxHeight)
            val gap = width * spacingRatio
            val corner = width * (state.cornerDp * density / 1440f)
            Column(Modifier.width(width).background(Color.White), verticalArrangement = Arrangement.spacedBy(gap)) {
                repeat(rows) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(cols) { col ->
                            val path = paths.getOrNull(row * cols + col)
                            val bitmap = rememberPhotoThumbnail(path, 144.dp, 144.dp)
                            Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(corner))
                                .background(WmTheme.colors.surfaceVariant)) {
                                if (bitmap != null) {
                                    Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
