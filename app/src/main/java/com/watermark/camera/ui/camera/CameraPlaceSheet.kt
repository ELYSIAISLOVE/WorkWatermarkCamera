package com.watermark.camera.ui.camera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmBottomSheet
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.components.WmSectionHeader
import com.watermark.camera.ui.design.tokens.WmTypography

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CameraPlaceSheet(
    systemLocation: String,
    autoPlace: String?,
    autoPlaceEnabled: Boolean,
    onAutoPlaceEnabled: (Boolean) -> Unit,
    manualPlace: String?,
    recentPlaces: List<String>,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onUseSystem: () -> Unit,
    onDismiss: () -> Unit,
) {
    val uri = LocalUriHandler.current
    var label by rememberSaveable { mutableStateOf(manualPlace.orEmpty()) }
    WmBottomSheet(onDismiss = onDismiss, title = "水印地点", subtitle = "可以离线填写店名；只改水印文字，不改实测坐标。") {
        WmSectionHeader(title = "系统定位")
        Text(systemLocation, style = WmTypography.bodyMedium, color = WmTheme.colors.onSurfaceVariant)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onRefresh) { Text("刷新或授权") }
            if (manualPlace != null) {
                TextButton(onClick = onUseSystem) { Text("恢复自动地点") }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("自动使用离线店名", style = WmTypography.bodyMedium)
            Switch(checked = autoPlaceEnabled, onCheckedChange = onAutoPlaceEnabled)
        }
        if (autoPlaceEnabled) Text(
            autoPlace?.let { "当前匹配：$it" } ?: "没有明确匹配时用系统地址。已配置片区源时，仅在非计费网络下载。",
            style = WmTypography.bodyMedium, color = WmTheme.colors.onSurfaceVariant,
        )
        TextButton(onClick = { uri.openUri("https://www.openstreetmap.org/copyright") }) {
            Text("店铺数据 © OpenStreetMap 贡献者")
        }
        WmSectionHeader(title = "店铺或项目")
        OutlinedTextField(
            value = label,
            onValueChange = { label = it.take(48) },
            modifier = Modifier.fillMaxWidth().cameraImeVisibleField(),
            label = { Text("手动填写") },
            singleLine = true,
        )
        WmPrimaryButton(
            text = "使用并记为常用地点",
            onClick = { onSelect(label) },
            enabled = label.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (recentPlaces.isNotEmpty()) {
            WmSectionHeader(title = "本机常用地点")
            recentPlaces.forEach { place ->
                TextButton(onClick = { onSelect(place) }) { Text(place) }
            }
        }
    }
}
