package com.watermark.camera.ui.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.provider.Settings
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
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
import com.watermark.camera.ui.design.tokens.WmSize
import com.watermark.camera.ui.design.tokens.WmSpace
import com.watermark.camera.ui.design.tokens.WmTypography
import com.watermark.camera.util.OrientationHelper

/**
 * P-01 相机页（docs/16 §4）。
 *
 * 取景区与两条控制栏分开；横屏始终左边工具、右边快门。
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
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var editContent by rememberSaveable { mutableStateOf(false) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    val rotation = rememberDisplayRotation()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        if (!granted) feedback.error("未获得相机权限，无法预览画面")
    }
    val locationPermissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
    )
    var locationDenied by rememberSaveable { mutableStateOf(false) }
    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        locationDenied = result.values.none { it }
        if (locationDenied) feedback.show("未授权定位，再点地点可到设置中开启")
        viewModel.refreshLocation()
    }
    val updateLocation: () -> Unit = {
        val granted = locationPermissions.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        val settings = when {
            !granted && locationDenied -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"),
            )
            granted && !viewModel.isLocationEnabled() -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            else -> null
        }
        when {
            settings != null -> runCatching { context.startActivity(settings) }
                .onFailure { feedback.error("请在系统设置中开启定位和地点权限") }
            !granted -> locationLauncher.launch(locationPermissions)
            else -> {
                locationDenied = false
                viewModel.refreshLocation()
            }
        }
    }

    // CameraX 在绑定时以显示方向为目标，解码已应用 imageInfo.rotationDegrees。
    // 同一取景窗口直接翻转 180° 时 Activity 不重建，只补偿这个差值。
    val targetRotation = remember(previewView, cameraGranted) { rotation }
    LaunchedEffect(rotation, targetRotation) {
        viewModel.setDeviceOrientation(
            if (kotlin.math.abs(rotation - targetRotation) == 2) OrientationHelper.DeviceOrientation.UPSIDE_DOWN
            else OrientationHelper.DeviceOrientation.PORTRAIT
        )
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
            .background(Color(0xFF101315))
            .systemBarsPadding()
            .displayCutoutPadding()
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val landscape = maxWidth > maxHeight
            val inset = ((minOf(maxWidth, maxHeight) - 208.dp) / 2).coerceIn(0.dp, 24.dp)
            val tools = if (landscape) {
                Modifier.align(AbsoluteAlignment.CenterLeft)
                    .fillMaxHeight().width(88.dp).padding(vertical = inset)
            } else {
                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(72.dp).padding(horizontal = inset)
            }
            val actions = if (landscape) {
                Modifier.align(AbsoluteAlignment.CenterRight)
                    .fillMaxHeight().width(WmSize.controlRow).padding(vertical = inset)
            } else {
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(WmSize.controlRow)
                    .padding(horizontal = inset)
            }
            val viewfinderContent: @Composable () -> Unit = {
                Box(Modifier.fillMaxSize()) {
                    CameraViewFinder(
                        state = state,
                        gridLines = false,
                        deviceOrientation = OrientationHelper.DeviceOrientation.PORTRAIT,
                        onPreviewAttached = { previewView = it },
                        onTapFocus = viewModel::tapToFocus,
                        onDragPosition = { nx, ny, slot -> viewModel.applyLiveOverlayConfig(nx, ny, slot) },
                        onCardClick = { editContent = true; panelOpen = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                    CameraStatusCapsule(
                        locationText = state.locationText,
                        timeBadge = state.timeBadge,
                        onLocationClick = updateLocation,
                        modifier = Modifier.align(Alignment.TopCenter).padding(WmSpace.x2),
                    )
                    DragHintBubble(
                        visible = state.dragHintVisible,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            BoxWithConstraints(
                if (landscape) Modifier.fillMaxSize().padding(horizontal = WmSize.controlRow)
                else Modifier.fillMaxSize().padding(top = 72.dp, bottom = WmSize.controlRow),
                contentAlignment = Alignment.Center,
            ) {
                if (landscape) {
                    // 给纵排变焦键留单独一列，避免遮住取景画面和水印拖动区域。
                    val zoomWidth = if (zoomOptions(state.minZoom, state.maxZoom).size > 1) 72.dp else 0.dp
                    val previewHeight = minOf(maxHeight, (maxWidth - zoomWidth).coerceAtLeast(0.dp) * 0.75f)
                    if (previewHeight > 0.dp) {
                        Row(Modifier.height(previewHeight)) {
                            Box(Modifier.fillMaxHeight().width(previewHeight * (4f / 3f))) {
                                viewfinderContent()
                            }
                            if (zoomWidth > 0.dp) {
                                ZoomChips(
                                    ratio = state.zoomRatio,
                                    min = state.minZoom,
                                    max = state.maxZoom,
                                    onSelect = viewModel::setZoomRatio,
                                    vertical = true,
                                    modifier = Modifier.fillMaxHeight().width(zoomWidth),
                                )
                            }
                        }
                    }
                } else {
                    Box(Modifier.aspectRatio(3f / 4f)) { viewfinderContent() }
                }
            }
            CameraTopControls(
                vertical = landscape,
                hasFlash = state.hasFlash,
                flashMode = state.flashMode,
                onToggleFlash = viewModel::toggleFlash,
                onOpenSettings = onOpenSettings,
                modifier = tools,
            ) {
                if (!landscape) {
                    ZoomChips(
                        ratio = state.zoomRatio,
                        min = state.minZoom,
                        max = state.maxZoom,
                        onSelect = viewModel::setZoomRatio,
                        modifier = Modifier.padding(horizontal = 64.dp),
                    )
                }
            }
            CaptureRow(
                vertical = landscape,
                recentUri = state.recentPhotoUri,
                canCapture = state.canCapture,
                onOpenGallery = {
                    if (lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED) onOpenGallery()
                },
                onCapture = viewModel::capture,
                onWatermark = { editContent = false; panelOpen = true },
                modifier = actions,
            )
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
                onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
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
                .padding(bottom = WmSize.controlRow),
        )
    }

    if (panelOpen) {
        WatermarkPanel(
            editContent = editContent,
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

/** 左右横屏直接翻转时 Configuration.orientation 不变，仍需交换物理两侧。 */
@Composable
private fun rememberDisplayRotation(): Int {
    val view = LocalView.current
    var rotation by remember(view) { mutableStateOf(view.display?.rotation ?: Surface.ROTATION_0) }
    DisposableEffect(view) {
        val manager = view.context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayChanged(displayId: Int) {
                val display = view.display ?: return
                if (display.displayId == displayId) rotation = display.rotation
            }
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
        }
        manager?.registerDisplayListener(listener, null)
        // 180° 翻转时显示回调可能早于窗口更新，在布局完成后重新读取方向。
        val layoutListener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            rotation = view.display?.rotation ?: rotation
        }
        view.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
        rotation = view.display?.rotation ?: rotation
        onDispose {
            manager?.unregisterDisplayListener(listener)
            view.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layoutListener)
        }
    }
    return rotation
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
                text = "用于取景与拍摄。需要地点水印时，轻点取景区上方的地点即可授权。",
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
