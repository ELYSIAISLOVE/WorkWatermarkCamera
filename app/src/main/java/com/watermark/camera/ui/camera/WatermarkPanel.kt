package com.watermark.camera.ui.camera

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.watermark.camera.ui.design.WmTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.watermark.WatermarkRenderer
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 水印编辑面板（docs/16 §4 P-01 水印面板）。
 *
 * 一次性只开一个面板；字段只覆盖 D5 允许的时间/地点/自定义三项，
 * 不做多套项目配置（D8）。透明度与字号改动即时回写取景器预览。
 */
@Composable
fun WatermarkPanel(
    config: WatermarkConfig,
    onDismiss: () -> Unit,
    onTemplate: (WatermarkTemplate) -> Unit,
    onToggleField: (String, Boolean) -> Unit,
    onTextFields: (String?, String?, String?) -> Unit,
    onTransparency: (Float) -> Unit,
    onFontScale: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * True when the sheet was opened by tapping the watermark itself.  The
     * camera page uses this to distinguish the content-edit entry point from
     * the template/style entry point; keeping the distinction here also means
     * both entry points share one sheet instance and one source of truth.
     */
    editContent: Boolean = false,
) {
    var activeTab by rememberSaveable(editContent) { mutableStateOf(if (editContent) 1 else 0) }
    val colors = watermarkSheetPalette()
    WatermarkSheet(
        onDismiss = onDismiss,
        modifier = modifier,
        title = "水印",
        subtitle = "修改会即时显示在取景框中",
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            WatermarkTabs(
                options = listOf("样式", "内容"),
                selectedIndex = activeTab,
                onSelect = { activeTab = it },
            )

            if (activeTab == 0) {
                WatermarkSection(title = "模板")
                WatermarkTemplatePicker(
                    current = config.template,
                    onSelect = onTemplate,
                )

                WatermarkSection(title = "外观")
                WatermarkSlider(
                    title = "不透明度",
                    valueText = "${(config.clampedTransparency() * 100).roundToInt()}%",
                    value = config.clampedTransparency(),
                    onValueChange = onTransparency,
                    valueRange = WatermarkConfig.MIN_TRANSPARENCY..WatermarkConfig.MAX_TRANSPARENCY,
                )
                val sizeRange = WatermarkRenderer.MIN_RENDER_SCALE..WatermarkRenderer.MAX_RENDER_SCALE
                val sizeScale = config.clampedFontScale().coerceIn(sizeRange)
                WatermarkSlider(
                    title = "水印大小",
                    valueText = String.format(Locale.ROOT, "%.2f×", sizeScale),
                    value = sizeScale,
                    onValueChange = onFontScale,
                    valueRange = sizeRange,
                )
            } else {
                WatermarkSection(title = "显示内容")
                Column(verticalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                        FieldToggle(
                            label = "时间",
                            key = FIELD_TIME,
                            config = config,
                            onToggleField = onToggleField,
                        )
                        FieldToggle(
                            label = "地点",
                            key = FIELD_LOCATION,
                            config = config,
                            onToggleField = onToggleField,
                        )
                    }
                }

                WatermarkSection(title = "自定义文字")
                Column(verticalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                    WmTextField(
                        value = config.name,
                        label = "姓名 / 单位",
                        onChange = { onTextFields(it, null, null) },
                    )
                    WmTextField(
                        value = config.projectName,
                        label = "项目名称",
                        onChange = { onTextFields(null, it, null) },
                    )
                    WmTextField(
                        value = config.remark,
                        label = "备注",
                        lastField = true,
                        onChange = { onTextFields(null, null, it) },
                    )
                }

                Spacer(Modifier.height(WmSpace.x3))
                Text(
                    text = "更换模板不会清空这里填写的文字",
                    style = WmTypography.labelMedium,
                    color = colors.muted,
                )
            }

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) { Text("完成", style = WmTypography.labelMedium) }
        }
    }
}

@Composable
private fun FieldToggle(
    label: String,
    key: String,
    config: WatermarkConfig,
    onToggleField: (String, Boolean) -> Unit,
) {
    val visible = !config.isFieldHidden(key)
    val palette = watermarkSheetPalette()
    Box(
        Modifier
            .background(if (visible) palette.selected else palette.surface, RoundedCornerShape(10.dp))
            .selectable(selected = visible, role = Role.Checkbox, onClick = { onToggleField(key, !visible) })
            .semantics { contentDescription = "${label}：${if (visible) "已显示" else "已隐藏"}" }
            .heightIn(min = 48.dp).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (visible) palette.accentText else palette.muted, style = WmTypography.labelMedium) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WmTextField(
    value: String,
    label: String,
    onChange: (String) -> Unit,
    lastField: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    val p = watermarkSheetPalette()
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = p.text,
            unfocusedTextColor = p.text,
            cursorColor = p.accentText,
            focusedBorderColor = p.accentText,
            unfocusedBorderColor = p.outline,
            focusedLabelColor = p.accentText,
            unfocusedLabelColor = p.muted,
        ),
        label = { Text(text = label, style = WmTypography.labelMedium) },
        singleLine = true,
        textStyle = WmTypography.bodyMedium,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (lastField) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier
            .cameraImeVisibleField()
            .fillMaxWidth()
            .heightIn(min = WmSize.fieldMin),
    )
}

/** Let a focused field stay visible while modal constraints change with the keyboard. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.cameraImeVisibleField(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    val keyboardBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(hasFocus, keyboardBottom) {
        if (hasFocus) {
            // 滚动容器先按当前键盘高度重新布局，再将输入框移入可见区域。
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    return bringIntoViewRequester(requester).onFocusChanged { hasFocus = it.isFocused }
}

internal data class WatermarkSheetPalette(
    val panel: Color,
    val surface: Color,
    val selected: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentControl: Color,
    val accentText: Color,
    val onAccent: Color,
    val outline: Color,
)

/** UI-only colors, never used to render watermarks into photos. */
@Composable
internal fun watermarkSheetPalette(): WatermarkSheetPalette {
    val theme = WmTheme.colors
    val light = theme.surface.luminance() > .5f
    val sky = Color(0xFF79CAFF)
    return WatermarkSheetPalette(
        panel = theme.surface,
        surface = theme.surfaceVariant,
        selected = sky.copy(alpha = if (light) .26f else .22f).compositeOver(theme.surface),
        text = theme.onSurface,
        muted = theme.onSurfaceVariant,
        accent = sky,
        accentControl = if (light) Color(0xFF3689C2) else sky,
        accentText = if (light) Color(0xFF11547F) else Color(0xFFA6DFFF),
        onAccent = Color(0xFF122D41),
        outline = theme.outline,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatermarkSheet(
    onDismiss: () -> Unit,
    modifier: Modifier,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = watermarkSheetPalette()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = p.panel,
        contentColor = p.text,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(Modifier.padding(vertical = 10.dp).width(32.dp).height(4.dp)
                .background(p.muted.copy(alpha = .6f), RoundedCornerShape(4.dp)))
        },
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = WmSize.sheetMaxWidth).fillMaxWidth().imePadding()
                    .navigationBarsPadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = WmSpace.x4, vertical = WmSpace.x3),
            ) {
                Text(title, style = WmTypography.titleLarge, modifier = Modifier.semantics { heading() })
                Text(subtitle, style = WmTypography.bodySmall, color = p.muted)
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

@Composable
private fun WatermarkTabs(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val p = watermarkSheetPalette()
    Row(
        Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(12.dp))
            .padding(3.dp).selectableGroup(),
    ) {
        options.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp)
                    .background(if (selected) p.selected else Color.Transparent, RoundedCornerShape(9.dp))
                    .selectable(selected, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(title, color = if (selected) p.accentText else p.muted, style = WmTypography.labelMedium)
            }
        }
    }
}

@Composable
private fun WatermarkSection(title: String) {
    val p = watermarkSheetPalette()
    Text(title, style = WmTypography.titleMedium, color = p.text,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp).semantics { heading() })
}

@Composable
private fun WatermarkSlider(
    title: String, valueText: String, value: Float,
    onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>,
) {
    val p = watermarkSheetPalette()
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = WmTypography.bodyMedium, color = p.text)
            Text(valueText, style = WmTypography.labelMedium, color = p.accentText)
        }
        Slider(
            value = value, onValueChange = onValueChange, valueRange = valueRange,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$title $valueText" },
            colors = SliderDefaults.colors(thumbColor = p.accentControl, activeTrackColor = p.accentControl,
                inactiveTrackColor = p.outline),
        )
    }
}

private const val FIELD_TIME = "time"
private const val FIELD_LOCATION = "location"
