package com.watermark.camera.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.ui.common.FeedbackHost
import com.watermark.camera.ui.common.rememberFeedbackState
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmCard
import com.watermark.camera.ui.design.components.WmOverlayProgress
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.components.WmSecondaryButton
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import com.watermark.camera.util.OrientationHelper

/**
 * P-01 相机页（docs/16 §4）。
 *
 * 取景区恒深色；控件一律浮在画面上，底部只保留「模板条 + 快门行」两组，
 * 其余编辑动作收进单一水印面板（一次只开一个面板）。
 */
@Composable
fun CameraScreen(
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: CameraViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsState()
    val feedback = rememberFeedbackState()

    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var panelOpen by remember { mutableStateOf(false) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var orientation by remember { mutableStateOf(OrientationHelper.DeviceOrientation.PORTRAIT) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        cameraGranted = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (!cameraGranted) {
            feedback.error("未获得相机权限，无法预览画面")
        } else {
            viewModel.refreshLocation()
        }
    }

    // 方向：单一 OrientationHelper，同时喂预览水印与成片参数，不做旋转角换算。
    DisposableEffect(Unit) {
        val helper = OrientationHelper(context)
        helper.startListening { updated ->
            orientation = updated
            viewModel.setDeviceOrientation(updated)
        }
        orientation = helper.getCurrentOrientation()
        viewModel.setDeviceOrientation(orientation)
        onDispose { helper.stopListening() }
    }

    // 预览：拿到 PreviewView 且已授权后启动；离开页面立刻释放，避免占用摄像头。
    LaunchedEffect(previewView, cameraGranted) {
        val view = previewView
        if (view != null && cameraGranted) {
            viewModel.startPreview(lifecycleOwner, view.surfaceProvider)
        }
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.stopPreview() }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is CameraUiEvent.Saved -> feedback.show("照片已保存")
                is CameraUiEvent.Message ->
                    if (event.isError) feedback.error(event.text) else feedback.show(event.text)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        CameraViewFinder(
            state = state,
            gridLines = false,
            deviceOrientation = orientation,
            onPreviewAttached = { previewView = it },
            onTapFocus = viewModel::tapToFocus,
            onDragPosition = { nx, ny, slot -> viewModel.applyLiveOverlayConfig(nx, ny, slot) },
            onCardClick = { panelOpen = true },
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            CameraTopControls(
                hasFlash = state.hasFlash,
                flashMode = state.flashMode,
                onToggleFlash = viewModel::toggleFlash,
                onOpenGallery = onOpenGallery,
                onOpenSettings = onOpenSettings,
            )

            CameraStatusCapsule(
                locationText = state.locationText,
                timeBadge = state.timeBadge,
                modifier = Modifier.padding(horizontal = WmSpace.x3, vertical = WmSpace.x1),
            )

            Spacer(Modifier.weight(1f))

            DragHintBubble(
                visible = state.dragHintVisible,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = WmSpace.x2),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WmSpace.x3)
            ) {
                ZoomChips(
                    ratio = state.zoomRatio,
                    min = state.minZoom,
                    max = state.maxZoom,
                    onSelect = viewModel::setZoomRatio,
                    modifier = Modifier.padding(bottom = WmSpace.x2),
                )
                TemplateStrip(
                    current = state.config.template,
                    onSelect = viewModel::applyTemplate,
                    onEdit = { panelOpen = true },
                    modifier = Modifier.padding(bottom = WmSpace.x2),
                )
                CaptureRow(
                    recentPath = state.recentPhotoUri,
                    canCapture = state.canCapture,
                    onOpenGallery = onOpenGallery,
                    onCapture = viewModel::capture,
                    modifier = Modifier.height(WmSize.controlRow),
                )
                Spacer(Modifier.height(WmSpace.x2))
            }
        }

        if (state.progressVisible) {
            WmOverlayProgress(
                progress = state.progress,
                label = state.progressLabel.ifEmpty { "正在保存" },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (!cameraGranted) {
            PermissionCard(
                onRequest = {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.CAMERA,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        )
                    )
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (state.phase == CameraPhase.ERROR) {
            ErrorCard(
                message = state.errorMessage ?: "相机启动失败",
                onRetry = viewModel::recoverFromError,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        FeedbackHost(
            state = feedback,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(bottom = WmSize.controlRow),
        )
    }

    if (panelOpen) {
        WatermarkPanel(
            config = state.config,
            onDismiss = { panelOpen = false },
            onTemplate = viewModel::applyTemplate,
            onTimeStyle = viewModel::applyTimeStyle,
            onToggleField = viewModel::toggleField,
            onTextFields = { name, project, remark ->
                viewModel.setTextFields(name, project, remark)
            },
            onTransparency = viewModel::setTransparency,
            onFontScale = viewModel::setFontScale,
            onPosition = { position: WatermarkPosition -> viewModel.setPosition(position) },
        )
    }
}

@Composable
private fun PermissionCard(onRequest: () -> Unit, modifier: Modifier = Modifier) {
    val colors = WmTheme.colors
    WmCard(modifier = modifier.padding(WmSpace.x6)) {
        Column(
            modifier = Modifier.padding(WmSpace.x5),
            verticalArrangement = Arrangement.spacedBy(WmSpace.x3),
        ) {
            Text(
                text = "需要相机权限",
                style = WmTypography.headlineSmall,
                color = colors.primaryText,
            )
            Text(
                text = "用于取景与拍摄。地点权限只在水印写入坐标时使用，可稍后开启。",
                style = WmTypography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            WmPrimaryButton(
                text = "允许使用相机",
                onClick = onRequest,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = WmTheme.colors
    WmCard(modifier = modifier.padding(WmSpace.x6)) {
        Column(
            modifier = Modifier.padding(WmSpace.x5),
            verticalArrangement = Arrangement.spacedBy(WmSpace.x3),
        ) {
            Text(
                text = "相机不可用",
                style = WmTypography.headlineSmall,
                color = colors.primaryText,
            )
            Text(
                text = message,
                style = WmTypography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            WmSecondaryButton(
                text = "重试",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
