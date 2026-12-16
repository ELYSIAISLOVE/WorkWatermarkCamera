package com.watermark.camera.ui.camera

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.watermark.camera.data.model.TimeStyle
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.ui.design.components.WmBottomSheet
import com.watermark.camera.ui.design.components.WmChip
import com.watermark.camera.ui.design.components.WmDivider
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.components.WmSectionHeader
import com.watermark.camera.ui.design.components.WmSegmented
import com.watermark.camera.ui.design.components.WmSliderRow
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import kotlin.math.roundToInt

/**
 * 水印编辑面板（docs/16 §4 P-01 水印面板）。
 *
 * 一次性只开一个面板；字段只覆盖 D5 允许的时间/地点/自定义三项，
 * 不做多套项目配置（D8）。透明度与字号改动即时回写取景器预览。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatermarkPanel(
    config: WatermarkConfig,
    onDismiss: () -> Unit,
    onTemplate: (WatermarkTemplate) -> Unit,
    onTimeStyle: (TimeStyle) -> Unit,
    onToggleField: (String, Boolean) -> Unit,
    onTextFields: (String?, String?, String?) -> Unit,
    onTransparency: (Float) -> Unit,
    onFontScale: (Float) -> Unit,
    onPosition: (WatermarkPosition) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * True when the sheet was opened by tapping the watermark itself.  The
     * camera page uses this to distinguish the content-edit entry point from
     * the template/style entry point; keeping the distinction here also means
     * both entry points share one sheet instance and one source of truth.
     */
    editContent: Boolean = false,
) {
    WmBottomSheet(
        onDismiss = onDismiss,
        modifier = modifier,
        title = if (editContent) "编辑内容" else "选择水印",
        subtitle = if (editContent) {
            "时间、地点和自定义文字改动即时生效"
        } else {
            "选择日常、现场或轻量样式，改动即时生效"
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WmSpace.pageMargin),
        ) {
            WmSectionHeader(title = "模板")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
            ) {
                WatermarkTemplate.menuEntries().forEach { template ->
                    WmChip(
                        text = template.displayName,
                        selected = template == config.template,
                        onClick = { onTemplate(template) },
                    )
                }
            }

            WmSectionHeader(title = "时间样式")
            WmSegmented(
                options = TimeStyle.entries.map { it.displayName },
                selectedIndex = TimeStyle.entries.indexOf(config.timeStyle).coerceAtLeast(0),
                onSelect = { index -> TimeStyle.entries.getOrNull(index)?.let(onTimeStyle) },
            )

            WmSectionHeader(title = "显示内容")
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

            WmSectionHeader(title = "自定义文字")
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

            WmSectionHeader(title = "外观")
            WmSliderRow(
                title = "不透明度",
                valueText = "${(config.clampedTransparency() * 100).roundToInt()}%",
                value = config.clampedTransparency(),
                onValueChange = onTransparency,
                fineStep = 0.01f,
                valueRange = WatermarkConfig.MIN_TRANSPARENCY..WatermarkConfig.MAX_TRANSPARENCY,
            )
            WmSliderRow(
                title = "字号",
                valueText = String.format("%.1fx", config.clampedFontScale()),
                value = config.clampedFontScale(),
                onValueChange = onFontScale,
                fineStep = 0.1f,
                valueRange = WatermarkConfig.MIN_FONT_SCALE..WatermarkConfig.MAX_FONT_SCALE,
            )

            WmSectionHeader(title = "位置")
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(WmSpace.x2),
                verticalArrangement = Arrangement.spacedBy(WmSpace.x2),
            ) {
                WatermarkPosition.entries.forEach { position ->
                    WmChip(
                        text = positionLabel(position),
                        selected = config.position == position,
                        onClick = { onPosition(position) },
                        minHeight = WmSize.templateChip,
                    )
                }
            }

            Spacer(Modifier.height(WmSpace.x4))
            WmDivider()
            Spacer(Modifier.height(WmSpace.x3))
            WmPrimaryButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(WmSpace.x6))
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
    WmChip(
        text = label,
        selected = visible,
        onClick = { onToggleField(key, !visible) },
        contentDescription = "${label}：${if (visible) "已显示" else "已隐藏"}",
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WmTextField(
    value: String,
    label: String,
    onChange: (String) -> Unit,
    lastField: Boolean = false,
) {
    val requester = remember { BringIntoViewRequester() }
    val focusManager = LocalFocusManager.current
    var hasFocus by remember { mutableStateOf(false) }
    val keyboardBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(hasFocus, keyboardBottom) {
        if (hasFocus) {
            // 滚动容器先按当前键盘高度重新布局，再将输入框移入可见区域。
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(text = label, style = WmTypography.labelMedium) },
        singleLine = true,
        textStyle = WmTypography.bodyMedium,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (lastField) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier
            .bringIntoViewRequester(requester)
            .onFocusChanged { hasFocus = it.isFocused }
            .fillMaxWidth()
            .heightIn(min = WmSize.fieldMin),
    )
}

private const val FIELD_TIME = "time"
private const val FIELD_LOCATION = "location"

internal fun positionLabel(position: WatermarkPosition): String = when (position) {
    WatermarkPosition.TOP_LEFT -> "左上"
    WatermarkPosition.TOP_RIGHT -> "右上"
    WatermarkPosition.BOTTOM_LEFT -> "左下"
    WatermarkPosition.BOTTOM_RIGHT -> "右下"
    WatermarkPosition.CENTER -> "居中"
}
