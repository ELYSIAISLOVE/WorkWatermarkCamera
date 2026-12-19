package com.watermark.camera.ui.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.provider.Settings
import android.util.Rational
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ViewPort
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp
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
import com.watermark.camera.util.UiPrefs

/**
 * P-01 相机页（docs/16 §4）。
 *
 * 取景区与两条控制栏分开；横屏始终左边工具、右边快门。
 */
@Composable
fun CameraScreen(
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecent: (String) -> Unit,
    viewModel: CameraViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val chromePalette = WmTheme.colors
    val chromeColor = chromePalette.surface
    val configuration = LocalConfiguration.current
    val rotation = rememberDisplayRotation()
    CameraWindowBars(
        lightNavigation = chromeColor.luminance() > .5f &&
            configuration.screenWidthDp <= configuration.screenHeightDp,
        displayRotation = rotation,
    )
    val state by viewModel.uiState.collectAsState()
    val projects by viewModel.workProjects.collectAsState()
    val activeProject by viewModel.activeProject.collectAsState()
    var projectSheet by rememberSaveable { mutableStateOf(false) }
    val feedback = rememberFeedbackState()
    var savedReceipt by remember { mutableStateOf<String?>(null) }
    var albumPhoto by remember { mutableStateOf<Pair<String, ImageBitmap?>?>(null) }
    var savedPreviewBounds by remember { mutableStateOf<Rect?>(null) }
    var savedAlbumBounds by remember { mutableStateOf<Rect?>(null) }
    var gridLines by remember(context) { mutableStateOf(UiPrefs.gridLines(context)) }
    DisposableEffect(context) {
        val prefs = UiPrefs.get(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            gridLines = UiPrefs.gridLines(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var editContent by rememberSaveable { mutableStateOf(false) }
    var placePanelOpen by rememberSaveable { mutableStateOf(false) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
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

    // CameraX handles the actual display orientation for preview and saves upright JPEGs.
    // A display event updates the existing Preview instead of restarting the camera.
    LaunchedEffect(rotation, previewView) {
        if (previewView != null) viewModel.updatePreviewRotation(rotation)
    }

    androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        viewModel.loadRecentPhoto()
    }

    // 预览：拿到 PreviewView 且已授权后启动；离开页面立刻释放，避免占用摄像头。
    LaunchedEffect(previewView, cameraGranted) {
        val view = previewView
        if (view != null && cameraGranted) {
            val displayRotation = view.display?.rotation ?: rotation
            viewModel.updatePreviewRotation(displayRotation)
            viewModel.startPreview(lifecycleOwner, view.surfaceProvider, view.cameraViewport(displayRotation))
        }
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.stopPreview() }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is CameraUiEvent.Saved -> {
                    val warning = event.warning
                    if (warning != null) feedback.show(warning)
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) savedReceipt = event.uri
                }
                is CameraUiEvent.Message ->
                    if (event.isError) feedback.error(event.text) else feedback.show(event.text)
            }
        }
    }

    CameraLabelTurn(rotation) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(chromeColor)
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val landscape = maxWidth > maxHeight
                // The preview is measured against the whole window. Inset interactive elements,
                // not the image: the transparent gesture indicator may overlay the picture.
                val safeControls = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                val density = LocalDensity.current
                val toolSafe = with(density) {
                    (if (landscape) safeControls.getLeft(density, LayoutDirection.Ltr)
                    else safeControls.getTop(density)).toDp()
                }
                val shutterSafe = with(density) {
                    (if (landscape) safeControls.getRight(density, LayoutDirection.Ltr)
                    else safeControls.getBottom(density)).toDp()
                }
                val chrome = cameraChromeBounds(
                    maxWidth.value, maxHeight.value, landscape,
                    toolsMin = 72f + toolSafe.value,
                    shutterMin = WmSize.controlRow.value + shutterSafe.value,
                )
                val toolBar = chrome.toolStrip.dp
                val shutterBar = chrome.shutterStrip.dp
                val inset = ((minOf(maxWidth, maxHeight) - 208.dp) / 2).coerceIn(0.dp, 24.dp)
                val tools = if (landscape) {
                    Modifier.align(AbsoluteAlignment.CenterLeft)
                        .fillMaxHeight().width(toolBar)
                        .windowInsetsPadding(safeControls.only(WindowInsetsSides.Left + WindowInsetsSides.Vertical))
                        .padding(vertical = inset)
                } else {
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(toolBar)
                        .windowInsetsPadding(safeControls.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(horizontal = inset)
                }
                val actions = if (landscape) {
                    Modifier.align(AbsoluteAlignment.CenterRight)
                        .fillMaxHeight().width(shutterBar)
                        .windowInsetsPadding(safeControls.only(WindowInsetsSides.Right + WindowInsetsSides.Vertical))
                        .padding(vertical = inset)
                } else {
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(shutterBar)
                        .windowInsetsPadding(safeControls.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(horizontal = inset)
                }
                val viewfinderContent: @Composable () -> Unit = {
                    Box(Modifier.fillMaxSize()) {
                        CameraViewFinder(
                            state = state,
                            gridLines = gridLines,
                            deviceOrientation = OrientationHelper.DeviceOrientation.PORTRAIT,
                            onPreviewAttached = { previewView = it },
                            onTapFocus = viewModel::tapToFocus,
                            onDragPosition = { nx, ny, slot -> viewModel.applyLiveOverlayConfig(nx, ny, slot) },
                            onCardClick = { editContent = true; panelOpen = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                        CameraStatusCapsule(
                            locationText = state.watermarkLocationText,
                            timeBadge = state.timeBadge,
                            onLocationClick = { placePanelOpen = true },
                            modifier = Modifier.align(Alignment.TopCenter)
                                .then(if (landscape) Modifier.windowInsetsPadding(safeControls.only(WindowInsetsSides.Top)) else Modifier)
                                .padding(WmSpace.x2),
                        )
                        DragHintBubble(
                            visible = state.dragHintVisible,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
                // Rotate the control strips without assigning any extra width to zoom.
                // Pin the preview to the shutter strip so its dial touches the themed edge.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    BoxWithConstraints(
                        if (landscape) Modifier.fillMaxSize().padding(start = toolBar, end = shutterBar)
                        else Modifier.fillMaxSize().padding(top = toolBar, bottom = shutterBar),
                        contentAlignment = if (landscape) AbsoluteAlignment.CenterRight else Alignment.BottomCenter,
                    ) {
                        val frame = cameraFrameBounds(maxWidth.value, maxHeight.value, landscape)
                        if (frame.width > 0f && frame.height > 0f) {
                            Box(Modifier.size(frame.width.dp, frame.height.dp)
                                .onGloballyPositioned { savedPreviewBounds = it.boundsInRoot() }) {
                                viewfinderContent()
                                CameraZoomDial(
                                    ratio = state.zoomRatio,
                                    min = state.minZoom,
                                    max = state.maxZoom,
                                    onSelect = viewModel::setZoomRatio,
                                    modifier = Modifier.align(
                                        if (landscape) AbsoluteAlignment.CenterRight else Alignment.BottomCenter
                                    ),
                                    vertical = landscape,
                                )
                            }
                        }
                    }
                }
                CameraTopControls(
                    vertical = landscape,
                    hasFlash = state.hasFlash,
                    flashMode = state.flashMode,
                    onToggleFlash = viewModel::toggleFlash,
                    onOpenSettings = onOpenSettings,
                    modifier = tools,
                    projectName = activeProject?.name,
                    onOpenProjects = { projectSheet = true },
                )
                CaptureRow(
                    vertical = landscape,
                    recentUri = state.recentPhotoUri,
                    canCapture = state.canCapture,
                    onOpenGallery = {
                        if (lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED) onOpenGallery()
                    },
                    onOpenRecent = { uri ->
                        if (lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED) onOpenRecent(uri)
                    },
                    onCapture = { viewModel.capture(previewView?.display?.rotation ?: rotation) },
                    onWatermark = { editContent = false; panelOpen = true },
                    modifier = actions,
                    onGalleryBounds = { savedAlbumBounds = it },
                    onGalleryImage = { uri, image -> albumPhoto = uri to image },
                )
            }

            CaptureSavedMotion(
                savedReceipt,
                albumPhoto?.takeIf { it.first == savedReceipt }?.second,
                savedPreviewBounds,
                savedAlbumBounds,
                Modifier.matchParentSize(),
            )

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
                    onRetry = {
                        previewView?.let { view ->
                            val displayRotation = view.display?.rotation ?: rotation
                            viewModel.updatePreviewRotation(displayRotation)
                            viewModel.startPreview(lifecycleOwner, view.surfaceProvider,
                                view.cameraViewport(displayRotation), retry = true)
                        }
                    },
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
    }

    if (projectSheet) {
        WorkProjectSheet(
            projects = projects,
            active = activeProject,
            currentTemplate = state.config.template.activeDesign().displayName,
            onSelect = { viewModel.switchWorkProject(it); projectSheet = false },
            onCreate = { name, place -> viewModel.saveWorkProject(name, place); projectSheet = false },
            onEdit = viewModel::editWorkProject,
            onRemove = viewModel::removeWorkProject,
            onDismiss = { projectSheet = false },
        )
    }

    if (placePanelOpen) {
        CameraPlaceSheet(
            systemLocation = state.locationText,
            autoPlace = state.autoPlace,
            autoPlaceEnabled = state.autoPlaceEnabled,
            onAutoPlaceEnabled = viewModel::setOfflineAutoPlace,
            manualPlace = state.manualPlace,
            recentPlaces = state.recentPlaces,
            onRefresh = updateLocation,
            onSelect = { viewModel.useManualPlace(it); placePanelOpen = false },
            onUseSystem = { viewModel.clearManualPlace(); placePanelOpen = false },
            onDismiss = { placePanelOpen = false },
        )
    }

    if (panelOpen) {
        WatermarkPanel(
            editContent = editContent,
            config = state.config,
            onDismiss = { panelOpen = false },
            onTemplate = viewModel::applyTemplate,
            onToggleField = viewModel::toggleField,
            onTextFields = { name, project, remark ->
                viewModel.setTextFields(name, project, remark)
            },
            onTransparency = viewModel::setTransparency,
            onFontScale = viewModel::setFontScale,
        )
    }
}

/** Both use cases get the same 4:3 sensor crop, expressed in the current display frame. */
private fun PreviewView.cameraViewport(rotation: Int): ViewPort? {
    if (width <= 0 || height <= 0) return null
    val ratio = if (width > height) Rational(4, 3) else Rational(3, 4)
    return ViewPort.Builder(ratio, rotation).setScaleType(ViewPort.FILL_CENTER).build()
}

/** 左右横屏直接翻转时 Configuration.orientation 不变，仍需单独监听显示方向。 */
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


/** Keep this camera immersive without hiding the navigation gesture or affecting other pages. */
@Composable
private fun CameraWindowBars(lightNavigation: Boolean, displayRotation: Int) {
    val view = LocalView.current
    val owner = LocalLifecycleOwner.current
    val activity = remember(view) { view.context.findCameraActivity() }
    val themedNavigation by rememberUpdatedState(lightNavigation)
    DisposableEffect(activity, view, owner) {
        val window = activity?.window ?: return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        val status = WindowInsetsCompat.Type.statusBars()
        var priorBehavior: Int? = null
        var priorLightNav = false
        var priorRotationAnimation: Int? = null
        fun hide() {
            if (priorBehavior != null) return
            priorBehavior = controller.systemBarsBehavior
            priorLightNav = controller.isAppearanceLightNavigationBars
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.isAppearanceLightNavigationBars = themedNavigation
            val attrs = window.attributes
            priorRotationAnimation = attrs.rotationAnimation
            attrs.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT
            window.attributes = attrs
            controller.hide(status)
        }
        fun restore() {
            val behavior = priorBehavior ?: return
            priorBehavior = null
            controller.show(status)
            controller.systemBarsBehavior = behavior
            controller.isAppearanceLightNavigationBars = priorLightNav
            priorRotationAnimation?.let { animation ->
                val attrs = window.attributes
                attrs.rotationAnimation = animation
                window.attributes = attrs
            }
            priorRotationAnimation = null
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> hide()
                Lifecycle.Event.ON_PAUSE -> restore()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            restore()
        }
    }
    LaunchedEffect(activity, view, owner, lightNavigation, displayRotation) {
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = lightNavigation
            }
        }
    }
}

private tailrec fun Context.findCameraActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.findCameraActivity()
    else -> null
}
