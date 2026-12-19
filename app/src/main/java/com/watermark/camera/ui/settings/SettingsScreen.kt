package com.watermark.camera.ui.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmCard
import com.watermark.camera.ui.design.components.WmDivider
import com.watermark.camera.ui.design.components.WmSectionHeader
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.tokens.WmPalette
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.util.UiPrefs

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    SettingsContent(
        state, onBack, viewModel::setThemeMode, viewModel::setGridLines,
        viewModel::setKeepScreenOn, viewModel::setHaptics, viewModel::setShutterSound,
    )
}

@Composable
internal fun SettingsContent(
    state: SettingsUiState,
    onBack: () -> Unit,
    onTheme: (String) -> Unit,
    onGridLines: (Boolean) -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onShutterSound: (Boolean) -> Unit,
) {
    val palette = WmTheme.colors
    val motion = WmTheme.motion.medium
    val systemDark = isSystemInDarkTheme()
    val config = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val reveal = remember(scope) { SettingsThemeReveal(scope) }
    var rootOrigin by remember { mutableStateOf<Offset?>(null) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    DisposableEffect(config.screenWidthDp, config.screenHeightDp, motion) {
        onDispose { reveal.cancel() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { reveal.cancel() }

    Box(Modifier.fillMaxSize()
        .onGloballyPositioned {
            rootOrigin = it.positionInRoot()
            rootSize = it.size
        }
        .then(reveal.modifier(palette.bg))) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            WmTopBar(title = "设置", onBack = onBack)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.widthIn(max = 600.dp).fillMaxWidth()
                        .padding(horizontal = WmSpace.x4, vertical = WmSpace.x3),
                    verticalArrangement = Arrangement.spacedBy(WmSpace.x4),
                ) {
                    SettingsGroup("主题") {
                        Column(Modifier.selectableGroup()) {
                            ThemeOption("跟随系统", state.themeMode == UiPrefs.THEME_SYSTEM) { center ->
                                val next = if (systemDark) WmPalette.Dark else WmPalette.Light
                                if (palette != next) reveal.start(palette, next, center, rootOrigin, rootSize, motion)
                                onTheme(UiPrefs.THEME_SYSTEM)
                            }
                            WmDivider()
                            ThemeOption("浅色", state.themeMode == UiPrefs.THEME_LIGHT) { center ->
                                if (palette != WmPalette.Light) reveal.start(palette, WmPalette.Light, center, rootOrigin, rootSize, motion)
                                onTheme(UiPrefs.THEME_LIGHT)
                            }
                            WmDivider()
                            ThemeOption("深色", state.themeMode == UiPrefs.THEME_DARK) { center ->
                                if (palette != WmPalette.Dark) reveal.start(palette, WmPalette.Dark, center, rootOrigin, rootSize, motion)
                                onTheme(UiPrefs.THEME_DARK)
                            }
                        }
                    }
                    SettingsGroup("拍摄") {
                        SwitchRow("九宫格辅助线", state.gridLines, onGridLines)
                        WmDivider()
                        SwitchRow("保持屏幕常亮", state.keepScreenOn, onKeepScreenOn)
                        WmDivider()
                        SwitchRow("触感反馈", state.haptics, onHaptics)
                        WmDivider()
                        SwitchRow("快门声音", state.shutterSound, onShutterSound)
                    }
                }
            }
        }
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
private fun ThemeOption(title: String, checked: Boolean, onClick: (Offset?) -> Unit) {
    var center by remember { mutableStateOf<Offset?>(null) }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = WmSize.touchTarget)
            .onGloballyPositioned { center = it.boundsInRoot().center }
            .selectable(selected = checked, role = Role.RadioButton, onClick = { if (!checked) onClick(center) })
            .padding(horizontal = WmSpace.x4, vertical = WmSpace.x2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
    ) {
        RadioButton(selected = checked, onClick = null)
        Text(title, style = MaterialTheme.typography.bodyLarge, color = WmTheme.colors.onSurface)
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = WmSize.rowMin)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = WmSpace.x4, vertical = WmSpace.x3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = WmTheme.colors.onSurface)
        Switch(checked = checked, onCheckedChange = null)
    }
}
