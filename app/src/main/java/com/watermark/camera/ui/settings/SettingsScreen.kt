package com.watermark.camera.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.watermark.camera.R
import com.watermark.camera.ui.common.FeedbackHost
import com.watermark.camera.ui.common.rememberFeedbackState
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmDivider
import com.watermark.camera.ui.design.components.WmCard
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
    onOpenGuide: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()
    val scroll = rememberScrollState()

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsUiEvent.ClearedAll -> feedback.show("已清除应用内相册记录，照片文件未删除")
                is SettingsUiEvent.Message ->
                    if (event.isError) feedback.error(event.text) else feedback.show(event.text)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(WmTheme.colors.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            WmTopBar(title = "设置", onBack = onBack)

            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.widthIn(max = 600.dp).fillMaxWidth()
                        .padding(start = WmSpace.x4, end = WmSpace.x4, top = WmSpace.x3, bottom = WmSpace.x8),
                    verticalArrangement = Arrangement.spacedBy(WmSpace.x4),
                ) {
                    WmCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
                        WmListRow(
                            title = "快速上手",
                            subtitle = "跟着界面走 4 步：拍摄、水印、相册和拼图",
                            leading = painterResource(R.drawable.ic_ui_info),
                            leadingTint = WmTheme.colors.primaryText,
                            trailing = {
                                androidx.compose.material3.Icon(painterResource(R.drawable.ic_ui_chevron_right),
                                    contentDescription = null, tint = WmTheme.colors.onSurfaceVariant)
                            },
                            onClick = onOpenGuide,
                        )
                    }
                    SettingsGroup("拍摄") {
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
                    }
                    SettingsGroup("外观") {
                        SettingsThemeChoice(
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
                        )
                        Spacer(Modifier.height(WmSpace.x2))
                        Text(
                            text = "可跟随手机主题，也可单独选浅色或深色。",
                            style = WmTypography.bodySmall,
                            color = WmTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = WmSpace.x4, end = WmSpace.x4, bottom = WmSpace.x3),
                        )
                    }
                    SettingsGroup("时间与定位") {
                        WmListRow(
                            title = "可信时间",
                            subtitle = state.timeBadge.takeIf(String::isNotBlank)
                                ?.let { "拍摄时记录时间来源 · $it" }
                                ?: "拍摄时自动记录当前时间来源",
                            leading = painterResource(R.drawable.ic_ui_verify),
                        )
                        WmDivider()
                        WmListRow(
                            title = "时间来源",
                            subtitle = state.timeSourceLabel.ifEmpty { "设备时间（未校准）" },
                        )
                        WmDivider()
                        WmListRow(
                            title = "自动校时",
                            subtitle = if (state.isSyncingTime) "正在自动校时…" else "使用时联网自动校准，不修改手机系统时间",
                            leading = painterResource(R.drawable.ic_ui_redo),
                        )
                        WmDivider()
                        WmListRow(
                            title = "定位权限",
                            subtitle = if (state.locationReady) {
                                "已授权，可为水印和照片记录位置"
                            } else {
                                "未授权，仍可拍照"
                            },
                            leading = painterResource(R.drawable.ic_ui_location),
                        )
                    }
                    SettingsGroup("照片与隐私") {
                        WmListRow(
                            title = "拼图预览清晰度",
                            subtitle = "按屏幕和可用内存自动调整，不改变保存的清晰度",
                            leading = painterResource(R.drawable.ic_ui_collage),
                        )
                        WmDivider()
                        WmListRow(
                            title = "相册照片记录",
                            subtitle = "${state.photoCount} 张",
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
                                    text = "清除应用内的 ${state.photoCount} 张照片记录？手机里的照片文件不会删除，记录无法撤回。",
                                    style = WmTypography.bodyMedium,
                                    color = WmTheme.colors.onSurface,
                                )
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    val confirm = viewModel::clearAllPhotos
                                    val cancel = viewModel::cancelClearAll
                                    if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) {
                                        Column(verticalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                                            WmSecondaryButton("取消", cancel, Modifier.fillMaxWidth())
                                            WmSecondaryButton("确认清除", confirm, Modifier.fillMaxWidth())
                                        }
                                    } else {
                                        Row(horizontalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                                            WmSecondaryButton("取消", cancel, Modifier.weight(1f))
                                            WmSecondaryButton("确认清除", confirm, Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else {
                            WmListRow(
                                title = "清除相册记录",
                                subtitle = "只清除本应用的相册记录，不删除照片文件",
                                leading = painterResource(R.drawable.ic_ui_delete),
                                onClick = viewModel::requestClearAll,
                                enabled = state.photoCount > 0,
                            )
                        }
                    }
                    SettingsGroup("关于") {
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
                            subtitle = state.appVersion.ifEmpty { "—" },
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
                .padding(bottom = WmSpace.x4),
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        WmSectionHeader(title = title)
        WmCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp), content = content)
    }
}

@Composable
private fun SettingsThemeChoice(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = WmSpace.x4)) {
        if (maxWidth < 260.dp || LocalDensity.current.fontScale > 1.30f) {
            Column(Modifier.selectableGroup()) {
                options.forEachIndexed { index, label ->
                    Row(Modifier.fillMaxWidth().heightIn(min = WmSize.touchTarget)
                        .selectable(selected = index == selectedIndex, role = Role.RadioButton, onClick = { onSelect(index) }),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = index == selectedIndex, onClick = null, modifier = Modifier.padding(end = 8.dp))
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = WmTheme.colors.onSurface)
                    }
                }
            }
        } else {
            WmSegmented(options = options, selectedIndex = selectedIndex, onSelect = onSelect)
        }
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
