package com.watermark.camera.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.watermark.camera.BuildConfig
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmCard
import com.watermark.camera.ui.design.components.WmSectionHeader
import com.watermark.camera.ui.design.components.WmTopBar
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * P-07 关于页（docs/16 §4）。
 *
 * 只陈述实现事实：可信时间锚定、坐标写入 EXIF、卡面自验码。
 * 不出现「司法认可 / 不可篡改 / 区块链存证 / 法律效力」等表述。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    viewModel: AboutViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val version = viewModel.versionName.ifEmpty {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WmTheme.colors.bg)
            .systemBarsPadding()
    ) {
        WmTopBar(title = "关于", onBack = onBack)

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()
                    .padding(horizontal = WmSpace.x4, vertical = WmSpace.x3),
                verticalArrangement = Arrangement.spacedBy(WmSpace.x3),
            ) {
                Text(
                    text = "水印相机",
                    style = WmTypography.headlineMedium,
                    color = WmTheme.colors.onSurface,
                )
                Text(
                    text = "版本 $version · 构建 ${BuildConfig.VERSION_CODE}",
                    style = WmTypography.bodySmall,
                    color = WmTheme.colors.onSurfaceVariant,
                )

                WmSectionHeader(title = "这个应用做什么")
                WmCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "拍摄时把时间、地点与自定义文字一次烧录进照片像素，" +
                            "同时把同一份信息写入 EXIF。照片保存后，卡面内容无法在应用内修改。",
                        style = WmTypography.bodyMedium,
                        color = WmTheme.colors.onSurface,
                    )
                }

                WmSectionHeader(title = "证据相关的实现")
                WmCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                        BulletLine("可信时间锚定：联网校时后按锚定时钟记录拍摄时间，无网时退回设备时钟并标注来源。")
                        BulletLine("原始坐标写入 EXIF：定位授权后写入经纬度与高程，不做二次加工。")
                        BulletLine("卡面自验码：照片内嵌一段自验码，可在查看页校验卡面与记录是否一致。")
                        BulletLine("一次烧录：水印随像素固化，应用内不再提供修改入口。")
                    }
                }

                WmSectionHeader(title = "许可与版权")
                WmCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(WmSpace.x2)) {
                        Text(
                            text = "MIT License",
                            style = WmTypography.bodyMedium,
                            color = WmTheme.colors.onSurface,
                        )
                        Text(
                            text = "Copyright (c) 2026 ELYSIAISLOVE",
                            style = WmTypography.bodySmall,
                            color = WmTheme.colors.onSurfaceVariant,
                        )
                        Text(
                            text = "本应用按 MIT 许可分发，按现状提供，不附带任何明示或默示担保。",
                            style = WmTypography.bodySmall,
                            color = WmTheme.colors.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(WmSpace.x8))
            }
        }
    }
}

@Composable
private fun BulletLine(text: String) {
    Text(
        text = "· $text",
        style = WmTypography.bodySmall,
        color = WmTheme.colors.onSurfaceVariant,
    )
}

@HiltViewModel
class AboutViewModel @Inject constructor() : ViewModel() {
    val versionName: String = ""
}
