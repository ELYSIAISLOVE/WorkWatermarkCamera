package com.watermark.camera.ui.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.unit.dp
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSpace

/**
 * 确定性进度条（docs/16 §5 B-02）。
 *
 * HIG 要求进度优先用确定型、不得在环形与条形之间来回切换。
 * 这里只有条形一种形态，进度值单调递增，配套阶段文案由调用方给出。
 */
@Composable
fun WmDeterminateProgress(
    progress: Float,
    label: String?,
    modifier: Modifier = Modifier,
) {
    val colors = WmTheme.colors
    val clamped = progress.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
                liveRegion = LiveRegionMode.Polite
                if (label != null) contentDescription = label
            },
        verticalArrangement = Arrangement.spacedBy(WmSpace.x1),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(colors.surfaceVariant, RoundedCornerShape(WmRadius.full)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .background(colors.primary, RoundedCornerShape(WmRadius.full)),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(clamped * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** 取景器内的保存提示：深色胶囊 + 细进度条，不遮挡取景主体。 */
@Composable
fun WmOverlayProgress(
    progress: Float,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = WmTheme.colors
    val clamped = progress.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .background(androidx.compose.ui.graphics.Color(0x99000000), RoundedCornerShape(WmRadius.medium))
            .width(180.dp)
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
                liveRegion = LiveRegionMode.Polite
                contentDescription = label
            },
    ) {
        Column(modifier = Modifier.padding(WmSpace.x3)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.overlayOn,
            )
            Spacer(Modifier.height(WmSpace.x1))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(colors.overlayOutline, RoundedCornerShape(WmRadius.full)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clamped)
                        .fillMaxHeight()
                        .background(colors.overlayOn, RoundedCornerShape(WmRadius.full)),
                )
            }
        }
    }
}
