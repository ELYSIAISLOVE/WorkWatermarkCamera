package com.watermark.camera.ui.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace

/**
 * 底部面板（docs/16 §3.2 / B-12）。
 *
 * 约束：全局同时只允许一个面板；自带抓手；可下滑或点遮罩关闭；
 * 宽度上限 640dp，避免平板上一行文字被拉得过长（HIG 阅读宽度）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WmBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = WmTheme.colors
    WmModalSheet(
        onDismiss = onDismiss,
        modifier = modifier,
        shape = RoundedCornerShape(topStart = WmRadius.xlarge, topEnd = WmRadius.xlarge),
        surface = colors.surfaceRaised,
        ink = colors.onSurface,
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = WmSize.sheetMaxWidth)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WmSpace.x4),
            ) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                        modifier = Modifier
                            .padding(top = WmSpace.x1, bottom = WmSpace.x0_5)
                            .semantics { heading() },
                    )
                }
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (title != null || subtitle != null) {
                    Spacer(Modifier.height(WmSpace.x3))
                }
                content()
                Spacer(Modifier.height(WmSpace.x4))
            }
        }
    }
}

/** One anchored drag/settle owner. Do not wrap in a second slide animation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WmModalSheet(
    onDismiss: () -> Unit,
    modifier: Modifier,
    shape: CornerBasedShape,
    surface: Color,
    ink: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = shape,
        containerColor = surface,
        contentColor = ink,
        scrimColor = WmTheme.colors.scrim,
        tonalElevation = 0.dp,
        dragHandle = { WmSheetHandle() },
        content = content,
    )
}

/** 抓手：32×4dp 圆角条，位于面板顶部正中，视觉与手势双重提示可下拉。 */
@Composable
fun WmSheetHandle(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(vertical = WmSpace.x2)
            .width(WmSize.sheetHandleWidth)
            .height(WmSize.sheetHandleHeight)
            .background(
                color = WmTheme.colors.onSurfaceVariant.copy(alpha = 0.4f),
                shape = RoundedCornerShape(WmRadius.full),
            ),
    )
}

/** 面板内的横向操作条：主按钮在右，次按钮在左，间距 8dp。 */
@Composable
fun WmSheetActionRow(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
