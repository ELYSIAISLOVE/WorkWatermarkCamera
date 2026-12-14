package com.watermark.camera.ui.viewer

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.R
import com.watermark.camera.ui.common.DeleteFeedback
import com.watermark.camera.ui.common.rememberDeleteRequest
import com.watermark.camera.ui.common.FeedbackHost
import com.watermark.camera.ui.common.rememberFeedbackState
import com.watermark.camera.ui.common.rememberPhotoFull
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmCard
import com.watermark.camera.ui.design.components.WmIconButton
import com.watermark.camera.ui.design.components.WmSecondaryButton
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * P-03 查看器（docs/16 §4）。
 *
 * 画面恒深色、单击切换信息层；校验结果用文字明示来源与结论，
 * 不使用「司法认可 / 不可篡改」一类表述。
 */
@Composable
fun PhotoViewerScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: PhotoViewerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()
    val deletion = rememberDeleteRequest()
    val interaction = remember { MutableInteractionSource() }

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        viewModel.load()
    }
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is PhotoViewerUiEvent.Deleted -> onDeleted()
                is PhotoViewerUiEvent.Message ->
                    if (event.isError) feedback.error(event.text) else feedback.show(event.text)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = viewModel::toggleChrome,
            )
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = rememberPhotoFull(
                path = state.filePath,
                width = maxWidth,
                height = maxHeight,
            )
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = state.fileName.ifEmpty { "照片" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (state.isLoading) {
                CircularProgressIndicator()
            } else if (state.missing) {
                Text("照片已移除或暂时无法读取", color = Color.White)
            }
        }

        if (state.chromeVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .systemBarsPadding()
                    .padding(horizontal = WmSpace.x1, vertical = WmSpace.x1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WmIconButton(
                    icon = painterResource(R.drawable.ic_ui_back),
                    contentDescription = "返回",
                    onClick = onBack,
                    tint = Color.White,
                )
                Spacer(Modifier.weight(1f))
                WmIconButton(
                    icon = painterResource(R.drawable.ic_ui_share),
                    contentDescription = "分享",
                    enabled = !state.isLoading && !state.missing,
                    onClick = {
                        val path = viewModel.sharePath()
                        if (path == null) {
                            feedback.error("找不到照片文件")
                        } else {
                            val file = File(path)
                            if (!file.exists()) {
                                feedback.error("照片已被移动或删除")
                            } else {
                                runCatching {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        context.packageName + ".fileprovider",
                                        file,
                                    )
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/jpeg"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(intent, "分享照片")
                                    )
                                }.onFailure { feedback.error("无法分享：${it.message}") }
                            }
                        }
                    },
                    tint = Color.White,
                )
                WmIconButton(
                    icon = painterResource(R.drawable.ic_ui_delete),
                    contentDescription = "删除",
                    enabled = !state.isLoading && !state.missing,
                    onClick = { deletion.start(1) },
                    tint = Color.White,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .systemBarsPadding()
                    .padding(horizontal = WmSpace.x3, vertical = WmSpace.x3),
                verticalArrangement = Arrangement.spacedBy(WmSpace.x2),
            ) {
                Text(
                    text = state.fileName.ifEmpty { "照片" },
                    style = WmTypography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                )
                if (state.timestamp > 0L) {
                    Text(
                        text = formatTime(state.timestamp),
                        style = WmTypography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(WmSpace.x3)) {
                    if (state.width > 0 && state.height > 0) {
                        Text(
                            text = "${state.width} × ${state.height}",
                            style = WmTypography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                    val lat = state.latitude
                    val lon = state.longitude
                    if (lat != null && lon != null) {
                        Text(
                            text = String.format(Locale.US, "%.5f, %.5f", lat, lon),
                            style = WmTypography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }
                if (!state.missing) VerificationRow(ui = state.verification, onVerify = viewModel::verify)
            }
        }

        if (deletion.count > 0) {
            DeleteFeedback(
                request = deletion,
                onDelete = viewModel::delete,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = 120.dp),
            )
        } else {
            FeedbackHost(
                state = feedback,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = 120.dp),
            )
        }
    }
}

@Composable
private fun VerificationRow(ui: VerificationUi, onVerify: () -> Unit) {
    when (ui) {
        VerificationUi.Checking -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.height(16.dp).padding(end = WmSpace.x2),
                    strokeWidth = 2.dp,
                )
                Text(
                    text = "正在校验卡面自验码…",
                    style = WmTypography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }

        is VerificationUi.Authentic -> {
            Text(
                text = "校验通过 · ${ui.detail}",
                style = WmTypography.bodyMedium,
                color = Color(0xFF6EE7A8),
            )
        }

        is VerificationUi.Tampered -> {
            Text(
                text = "校验不通过 · ${ui.reason}",
                style = WmTypography.bodyMedium,
                color = Color(0xFFFF9A9A),
            )
        }

        is VerificationUi.Failed -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
            ) {
                Text(
                    text = "校验未完成 · ${ui.reason}",
                    style = WmTypography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.weight(1f),
                )
                WmSecondaryButton(text = "重试", onClick = onVerify)
            }
        }

        VerificationUi.Unverified -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
            ) {
                Text(
                    text = "此照片没有自验码",
                    style = WmTypography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0L) return "时间未知"
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
    return format.format(Date(ms))
}
