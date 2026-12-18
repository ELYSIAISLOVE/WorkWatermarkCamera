package com.watermark.camera.ui.markup

import com.watermark.camera.ui.design.motion.rememberWmBackMotion
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.R
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmIconButton
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.components.WmSegmented
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography

private val palette = listOf(
    "红色" to 0xFFFF4848.toInt(),
    "黄色" to 0xFFFFD84D.toInt(),
    "白色" to 0xFFFFFFFF.toInt(),
)

@Composable
internal fun MarkupScreen(
    onBack: () -> Unit,
    onOpenSaved: (String) -> Unit,
    viewModel: MarkupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val theme = WmTheme.colors
    var toolIndex by rememberSaveable { mutableIntStateOf(0) }
    var colorIndex by rememberSaveable { mutableIntStateOf(0) }
    var discard by rememberSaveable { mutableStateOf(false) }

    fun exit() {
        if (state.saving) return
        if (state.strokes.isEmpty() || state.savedUri != null) onBack() else discard = true
    }

    val backMotion = rememberWmBackMotion(
        preview = !state.saving && !discard && state.strokes.isEmpty() && state.savedUri == null,
        onBack = ::exit,
    )
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("放弃这次标注？") },
        text = { Text("尚未生成副本，原照片不会改变。") },
        confirmButton = { TextButton(onClick = onBack) { Text("放弃标注") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("继续标注") } },
    )
    state.savedUri?.let { savedUri ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("标注副本已保存") },
            text = {
                Text(if (state.savedInApp) "原照未改。这张副本不带原照的验真数据或隐藏坐标。"
                else "副本已保存到系统相册，但未能加入应用相册。原照未改。")
            },
            confirmButton = { TextButton(onClick = { onOpenSaved(savedUri) }) { Text("查看副本") } },
            dismissButton = { TextButton(onClick = onBack) { Text("返回原照") } },
        )
    }

    Column(Modifier.fillMaxSize().then(backMotion).background(theme.bg).systemBarsPadding()) {
        WmTopBar(
            title = "照片标注",
            subtitle = "另存副本，不覆盖原照",
            onBack = if (state.saving) null else ::exit,
            actions = {
                WmIconButton(
                    icon = painterResource(R.drawable.ic_ui_undo),
                    contentDescription = "撤销上一笔",
                    enabled = state.strokes.isNotEmpty() && !state.saving && state.savedUri == null,
                    onClick = viewModel::undo,
                )
            },
        )
        val photo = state.photo
        val preview: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
                if (photo != null) {
                    MarkCanvas(
                        photo = photo,
                        tool = MarkTool.entries[toolIndex],
                        tint = palette[colorIndex].second,
                        strokes = state.strokes,
                        enabled = !state.saving && state.savedUri == null && state.strokes.size < MarkupViewModel.MAX_MARKS,
                        onStroke = viewModel::add,
                    )
                } else if (state.error == null) {
                    CircularProgressIndicator()
                }
            }
        }
        val controls: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.background(theme.surface).padding(WmSpace.x3)) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(WmSpace.x2),
                ) {
                    run {
                        WmSegmented(
                            options = MarkTool.entries.map { it.label },
                            selectedIndex = toolIndex,
                            onSelect = { toolIndex = it },
                            enabled = photo != null && !state.saving,
                        )
                        Text(
                            text = if (state.strokes.size == MarkupViewModel.MAX_MARKS) "已达标注上限，可撤销后继续"
                            else if (state.saving) "正在生成标注副本…"
                            else if (photo == null && state.error == null) "正在读取照片…"
                            else if (photo == null) "照片暂不可用"
                            else "在照片上拖动绘制",
                            style = WmTypography.bodySmall,
                            color = theme.onSurfaceVariant,
                        )
                        Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                            palette.forEachIndexed { index, (name, value) ->
                                val selected = index == colorIndex
                                Box(
                                    modifier = Modifier.size(48.dp).clip(CircleShape)
                                        .selectable(selected, enabled = photo != null && !state.saving, role = Role.RadioButton, onClick = { colorIndex = index })
                                        .semantics { contentDescription = name },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        Modifier.size(if (selected) 27.dp else 21.dp)
                                            .background(Color(value), CircleShape)
                                            .border(if (selected) 3.dp else 1.dp, if (selected) theme.primary else theme.outline, CircleShape),
                                    )
                                }
                            }
                        }
                        Text(
                            text = (if (state.outputDownsampled) "大图副本将等比缩小。 " else "") +
                                "副本不保留原照验真数据或隐藏坐标。",
                            style = WmTypography.bodySmall,
                            color = theme.onSurfaceVariant,
                        )
                    }
                    state.error?.let { Text(it, color = theme.onSurface, style = WmTypography.bodyMedium) }
                }
                Spacer(Modifier.height(WmSpace.x2))
                WmPrimaryButton(
                    text = "保存标注副本",
                    modifier = Modifier.fillMaxWidth(),
                    icon = painterResource(R.drawable.ic_ui_save),
                    onClick = viewModel::save,
                    enabled = photo != null && state.strokes.isNotEmpty() && state.savedUri == null,
                    busy = state.saving,
                )
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (maxWidth >= 500.dp && maxWidth > maxHeight * 1.35f) {
                val bar = minOf(maxWidth * .42f, 252.dp)
                Row(Modifier.fillMaxSize()) {
                    preview(Modifier.weight(1f).fillMaxHeight())
                    controls(Modifier.width(bar).fillMaxHeight())
                }
            } else {
                val panelHeight = maxHeight * .62f
                Column(Modifier.fillMaxSize()) {
                    preview(Modifier.weight(1f).fillMaxWidth())
                    controls(Modifier.fillMaxWidth().heightIn(max = panelHeight))
                }
            }
        }
    }
}

@Composable
private fun MarkCanvas(
    photo: MarkPhoto,
    tool: MarkTool,
    tint: Int,
    strokes: List<MarkStroke>,
    enabled: Boolean,
    onStroke: (MarkStroke) -> Unit,
) {
    val latestStroke by rememberUpdatedState(onStroke)
    var pending by remember(photo) { mutableStateOf<MarkStroke?>(null) }
    val imageRenderer = remember { MarkupRenderer() }
    val strokeRenderer = remember { MarkupRenderer() }
    Box(
        Modifier.fillMaxSize()
            .semantics { contentDescription = "照片标注画布" }
            .pointerInput(photo, tool, tint, enabled) {
                if (!enabled) return@pointerInput
                val minimum = 7.dp.toPx()
                awaitEachGesture {
                    val first = awaitFirstDown()
                    val fit = fitMarkRect(size.width.toFloat(), size.height.toFloat(), photo.width, photo.height)
                    val start = fit.normalized(first.position.x, first.position.y, clamp = false)
                        ?: return@awaitEachGesture
                    first.consume()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val finger = event.changes.firstOrNull { it.id == first.id } ?: break
                            if (finger.isConsumed || event.changes.count { it.pressed || it.previousPressed } > 1) break
                            val end = fit.normalized(finger.position.x, finger.position.y, clamp = true) ?: break
                            val candidate = MarkStroke(tool, start, end, tint)
                            finger.consume()
                            if (!finger.pressed) {
                                if (fit.meaningful(candidate, minimum)) latestStroke(candidate)
                                break
                            }
                            pending = candidate
                        }
                    } finally {
                        pending = null
                    }
                }
            },
    ) {
        ComposeCanvas(Modifier.fillMaxSize()) {
            imageRenderer.drawPhoto(
                drawContext.canvas.nativeCanvas, photo,
                fitMarkRect(size.width, size.height, photo.width, photo.height),
            )
        }
        ComposeCanvas(Modifier.fillMaxSize()) {
            strokeRenderer.drawStrokes(
                drawContext.canvas.nativeCanvas, strokes, pending,
                fitMarkRect(size.width, size.height, photo.width, photo.height),
            )
        }
    }
}
