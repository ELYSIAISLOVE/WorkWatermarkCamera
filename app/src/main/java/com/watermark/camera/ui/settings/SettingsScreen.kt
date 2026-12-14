package com.watermark.camera.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.R
import com.watermark.camera.ui.common.FeedbackHost
import com.watermark.camera.ui.common.rememberFeedbackState
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmDivider
import com.watermark.camera.ui.design.components.WmListRow
import com.watermark.camera.ui.design.components.WmSecondaryButton
import com.watermark.camera.ui.design.components.WmSectionHeader
import com.watermark.camera.ui.design.components.WmSegmented
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import com.watermark.camera.util.UiPrefs

/**
 * P-06 设置页（docs/16 §4）。
 *
 * 分组列表 + 开关；清空照片用就地二次确认，不弹对话框（HIG 少用弹窗）。
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()
    val scroll = rememberScrollState()

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsUiEvent.ClearedAll -> feedback.show("已清空全部照片")
                is SettingsUiEvent.Message ->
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
            WmTopBar(title = "设置", onBack = onBack)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scroll)
                    .padding(bottom = WmSpace.x8),
            ) {
                WmSectionHeader(title = "外观")
                WmSegmented(
                    options = listOf("跟随系统", "浅色", "深色"),
                    selectedIndex = when (state.themeMode) {
                        UiPrefs.THEME_LIGHT -> 1
                        UiPrefs.THEME_DARK -> 2
                        else -> 0
                    },
                    onSelect = { index ->
                        viewModel.setThemeMode(
                            when (index) {
                                1 -> UiPrefs.THEME_LIGHT
                                2 -> UiPrefs.THEME_DARK
                                else -> UiPrefs.THEME_SYSTEM
                            }
                        )
                    },
                    modifier = Modifier.padding(horizontal = WmSpace.x4),
                )
                Spacer(Modifier.height(WmSpace.x2))
                Text(
                    text = "切换主题会重建界面，拍摄页取景区始终保持深色。",
                    style = WmTypography.bodySmall,
                    color = WmTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = WmSpace.x4),
                )

                WmSectionHeader(title = "拍摄")
                SwitchRow(
                    title = "九宫格辅助线",
                    subtitle = "取景区叠加三分构图参考线",
                    checked = state.gridLines,
                    onCheckedChange = viewModel::setGridLines,
                )
                WmDivider()
                SwitchRow(
                    title = "保持屏幕常亮",
                    subtitle = "拍摄页不自动息屏",
                    checked = state.keepScreenOn,
                    onCheckedChange = viewModel::setKeepScreenOn,
                )
                WmDivider()
                SwitchRow(
                    title = "触感反馈",
                    subtitle = "快门、保存等关键操作轻振",
                    checked = state.haptics,
                    onCheckedChange = viewModel::setHaptics,
                )
                WmDivider()
                SwitchRow(
                    title = "快门声音",
                    subtitle = "受系统静音设置影响",
                    checked = state.shutterSound,
                    onCheckedChange = viewModel::setShutterSound,
                )

                WmSectionHeader(title = "时间与定位")
                WmListRow(
                    title = "可信时间",
                    subtitle = "拍摄时间以锚定时钟写入照片",
                    value = state.timeBadge.ifEmpty { "—" },
                    leading = painterResource(R.drawable.ic_ui_verify),
                )
                WmDivider()
                WmListRow(
                    title = "时间来源",
                    value = state.timeSourceLabel.ifEmpty { "设备时钟" },
                )
                WmDivider()
                WmListRow(
                    title = "立即校时",
                    subtitle = if (state.isSyncingTime) "正在同步…" else "联网后校准设备时钟偏差",
                    leading = painterResource(R.drawable.ic_ui_redo),
                    onClick = if (state.isSyncingTime) null else viewModel::syncTime,
                    enabled = !state.isSyncingTime,
                )
                WmDivider()
                WmListRow(
                    title = "定位权限",
                    subtitle = "水印地点与照片坐标需要定位权限",
                    value = if (state.locationReady) "已授权" else "未授权",
                    leading = painterResource(R.drawable.ic_ui_location),
                )

                WmSectionHeader(title = "存储")
                WmListRow(
                    title = "已保存照片",
                    value = "${state.photoCount} 张",
                    leading = painterResource(R.drawable.ic_ui_photo),
                )
                WmDivider()
                if (state.confirmClearAll) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = WmSpace.x4, vertical = WmSpace.x3),
                        verticalArrangement = Arrangement.spacedBy(WmSpace.x2),
                    ) {
                        Text(
                            text = "确认清空全部 ${state.photoCount} 张照片？此操作不可撤销。",
                            style = WmTypography.bodyMedium,
                            color = WmTheme.colors.onSurface,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                            WmSecondaryButton(
                                text = "确认清空",
                                onClick = viewModel::clearAllPhotos,
                                modifier = Modifier.weight(1f),
                            )
                            WmSecondaryButton(
                                text = "取消",
                                onClick = viewModel::cancelClearAll,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    WmListRow(
                        title = "清空全部照片",
                        subtitle = "只删除应用内的照片记录与文件",
                        leading = painterResource(R.drawable.ic_ui_delete),
                        onClick = viewModel::requestClearAll,
                        enabled = state.photoCount > 0,
                    )
                }

                WmSectionHeader(title = "关于")
                WmListRow(
                    title = "关于水印相机",
                    subtitle = "版本与许可信息",
                    leading = painterResource(R.drawable.ic_ui_info),
                    trailing = {
                        androidx.compose.material3.Icon(
                            painter = painterResource(R.drawable.ic_ui_chevron_right),
                            contentDescription = null,
                            tint = WmTheme.colors.onSurfaceVariant,
                        )
                    },
                    onClick = onOpenAbout,
                )
                WmDivider()
                WmListRow(
                    title = "版本",
                    value = state.appVersion.ifEmpty { "—" },
                )
            }
        }

        FeedbackHost(
            state = feedback,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(bottom = WmSpace.x4),
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    // 开关语义必须挂在最外层节点上，才能把「标题 + 副标题 + 开/关」合并成一个可切换节点
    // （B-16）。复用 WmListRow 会多套一层内部 semantics 节点，合并失效、读屏只剩空标签，
    // 因此这里直接手写行布局。
    val colors = WmTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = WmSize.rowMin)
            // 语义必须落在同一个节点上：Compose 会把每个 semantics/clickable 修饰符拆成
            // 独立语义节点，只有最外层带 mergeDescendants 的那个才会把标签与可切换状态
            // 合并成读屏能念的一个节点（否则只剩「开关，已关闭」）。
            // Compose 官方开关行写法：toggleable 让整行成为一个 focusable 的可切换节点，
            // 内部 Text 由 mergeDescendants 合并朗读；Switch 自身不再接收点击，
            // 避免出现第二个无标签的 checkable 节点。
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = WmSpace.x4, vertical = WmSpace.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(WmSpace.x2))
        Switch(checked = checked, onCheckedChange = null)
    }
}
