package com.watermark.camera.ui.onboarding

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.watermark.camera.R
import com.watermark.camera.ui.design.WmScreenPadding
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmCard
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.components.WmTextButton
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography

/**
 * 首启授权说明（B-19 / P-07 前置）。
 *
 * 只解释用途，不预先索权：点「继续」后才串行请求相机 → 定位（间隔 300ms），
 * 「稍后」直接进入相机页，相机页会在需要时再次按需请求。
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val colors = WmTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val gapMs = remember {
        context.resources.getInteger(R.integer.permission_request_gap).toLong()
    }
    var requesting by remember { mutableStateOf(false) }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onDone() }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // 串行请求，避免两个系统弹窗叠加。
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            runCatching { locationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
                .onFailure { onDone() }
        }, gapMs)
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(WmTheme.colors.bg).safeDrawingPadding()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()
                .padding(horizontal = WmScreenPadding, vertical = WmSpace.x6),
            verticalArrangement = Arrangement.spacedBy(WmSpace.x4),
        ) {
            Text(
                text = "开始前，先了解两件事",
                style = WmTypography.headlineSmall,
                color = colors.onSurface,
            )
            Text(
                text = "水印相机只在你允许后使用这两项能力，随时可在系统设置里收回。",
                style = WmTypography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(WmSpace.x2))

            IntroRow(
                iconRes = R.drawable.ic_ui_camera,
                title = "相机",
                body = "拍摄现场照片，水印在保存时直接烧录进图片，不依赖云端。",
            )
            IntroRow(
                iconRes = R.drawable.ic_ui_location,
                title = "定位",
                body = "把拍摄地点写进水印与照片原始信息；没有信号时仍可拍摄，仅标注时间来源。",
            )

            Spacer(Modifier.height(WmSpace.x4))
            Text(
                text = "照片默认保存在本机相册的 WatermarkCamera 目录。",
                style = WmTypography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )

            WmPrimaryButton(
                text = if (requesting) "正在请求…" else "继续",
                onClick = {
                    requesting = true
                    cameraLauncher.launch(Manifest.permission.CAMERA)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !requesting,
                busy = requesting,
            )
            WmTextButton(
                text = "稍后再说",
                enabled = !requesting,
                onClick = onDone,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun IntroRow(iconRes: Int, title: String, body: String) {
    val colors = WmTheme.colors
    WmCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = colors.primaryText,
                modifier = Modifier.size(WmSize.icon),
            )
            Spacer(Modifier.width(WmSpace.x3))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = WmTypography.titleMedium, color = colors.onSurface)
                Spacer(Modifier.height(WmSpace.x1))
                Text(text = body, style = WmTypography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}
