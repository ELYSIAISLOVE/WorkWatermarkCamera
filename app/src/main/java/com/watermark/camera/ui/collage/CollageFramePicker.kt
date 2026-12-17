package com.watermark.camera.ui.collage

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.watermark.camera.R
import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.data.collage.drawCollageFrameThumbnail
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.tokens.WmTypography

@Composable
internal fun CollageFramePicker(current: CollageFrame, enabled: Boolean, onSelect: (CollageFrame) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = current.ordinal.coerceAtMost(CollageFrame.entries.size - 2))
    val colors = WmTheme.colors
    LazyRow(
        Modifier.fillMaxWidth().selectableGroup(), state = state,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(CollageFrame.entries, key = { it.name }) { frame ->
            val thumbnail = remember(frame) {
                val bitmap = Bitmap.createBitmap(288, 154, Bitmap.Config.ARGB_8888)
                drawCollageFrameThumbnail(android.graphics.Canvas(bitmap), 288f, 154f, frame)
                bitmap.asImageBitmap()
            }
            val selected = frame == current
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.width(126.dp).clip(shape).background(colors.surfaceRaised)
                    .border(if (selected) 2.dp else 1.dp,
                        if (selected) colors.primary else colors.onSurfaceVariant.copy(alpha = .25f), shape)
                    .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) { onSelect(frame) }
                    .padding(7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(288f / 154f).clip(RoundedCornerShape(6.dp))) {
                    Image(thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    if (selected) Box(
                        Modifier.align(Alignment.BottomEnd).padding(3.dp).size(20.dp)
                            .background(colors.primary, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_ui_check), null, Modifier.size(15.dp), tint = colors.onPrimary)
                    }
                }
                Text(frame.label, style = WmTypography.labelMedium,
                    color = colors.onSurface, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Layout symbol remains visible when selected; a separate tick shows selection. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CollageLayoutPicker(
    current: CollageTemplate, count: Int, enabled: Boolean, onSelect: (CollageTemplate) -> Unit,
) {
    val colors = WmTheme.colors
    val shape = RoundedCornerShape(9.dp)
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        CollageTemplate.ALL.forEach { layout ->
            val icon = when (layout) {
                CollageTemplate.Grid2 -> R.drawable.ic_collage_parallel
                CollageTemplate.Grid4 -> R.drawable.ic_collage_four
                CollageTemplate.Grid9 -> R.drawable.ic_collage_nine
                CollageTemplate.VerticalLong -> R.drawable.ic_collage_stack
                CollageTemplate.Dense -> R.drawable.ic_collage_dense
            }
            val selected = layout == current
            val canSelect = enabled && layout.fitsPhotoCount(count)
            val color = if (!canSelect) colors.onSurfaceDisabled else if (selected) colors.primaryText else colors.onSurface
            Row(Modifier.heightIn(min = 48.dp).clip(shape)
                .background(if (selected) colors.surfaceVariant else colors.surfaceRaised)
                .border(if (selected) 1.dp else 0.dp, if (selected) colors.primary else colors.surfaceRaised, shape)
                .selectable(selected = selected, enabled = canSelect, role = Role.RadioButton) { onSelect(layout) }
                .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), null, Modifier.size(20.dp), tint = color)
                Text(layout.displayName, style = WmTypography.labelMedium, color = color, maxLines = 1)
                if (selected) Icon(painterResource(R.drawable.ic_ui_check), null, Modifier.size(13.dp), tint = color)
            }
        }
    }
}
