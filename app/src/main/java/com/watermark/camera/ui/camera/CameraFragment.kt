package com.watermark.camera.ui.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.watermark.camera.R
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.watermark.TemplateFormCatalog
import com.watermark.camera.databinding.FragmentCameraBinding
import com.watermark.camera.domain.model.TrustedTime
import com.watermark.camera.domain.repository.DatabaseRepository
import com.watermark.camera.domain.repository.LocationData
import com.watermark.camera.ui.common.BaseFragment
import com.watermark.camera.ui.common.Feedback
import com.watermark.camera.ui.permission.PermissionIntroState
import com.watermark.camera.ui.watermark.AllTemplatesSheet
import com.watermark.camera.ui.watermark.StatusDetailSheet
import com.watermark.camera.ui.watermark.WatermarkPanelSheet
import com.watermark.camera.util.Haptics
import com.watermark.camera.util.Motion
import com.watermark.camera.util.OrientationHelper
import com.watermark.camera.util.ShutterSound
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.util.dimenPx
import com.watermark.camera.util.formatTimeHm
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 相机页（规范 §4）：唯一常驻主页。
 *
 * 三档布局由 [CameraScaffoldLayout] 计算；本页只负责状态、手势与反馈时序。
 */
@AndroidEntryPoint
class CameraFragment : BaseFragment<FragmentCameraBinding>() {

    private val viewModel: CameraViewModel by viewModels()

    @Inject
    lateinit var databaseRepository: DatabaseRepository

    private var stripAdapter: CameraTemplateStripAdapter? = null
    private var currentZoom = 1f
    private var scaleInProgress = false
    private var lastDepth = 0
    private var saveCheckRunnable: Runnable? = null
    private var queueFullToastAt = 0L
    private var statusStripHideRunnable: Runnable? = null
    private var orientationHelper: OrientationHelper? = null
    private var scaleDetector: ScaleGestureDetector? = null

    private var zoomWedgeHost: FrameLayout? = null
    private var zoomWedge: com.watermark.camera.ui.widget.ZoomWedgeView? = null
    private var zoomBadgeHideRunnable: Runnable? = null

    private var flashLabel: TextView? = null
    private var flashLabelHideRunnable: Runnable? = null

    private var touchDown = false
    private var touchScaled = false

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            hideCameraGuide()
            startCameraPreview()
        } else {
            showPermissionGuide()
        }
    }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            val depth = viewModel.saveQueueDepth.value
            if (depth > 0) {
                showExitDialog(depth)
            } else {
                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    override fun inflateBinding(
        inflater: LayoutInflater,
        container: ViewGroup?
    ): FragmentCameraBinding = FragmentCameraBinding.inflate(inflater, container, false)

    override fun initViews() {
        applyInsets()
        setupTopBar()
        setupTemplateStrip()
        setupCaptureRow()
        setupViewfinderGestures()
        setupZoom()
        setupWatermarkOverlay()
        setupStatusStrip()
        applyPreferences()
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner, backCallback
        )
        binding.scaffoldHook()
        maybeShowDragHint()
    }

    /** 布局完成后再做的事（档位回调、提示定位）。 */
    private fun FragmentCameraBinding.scaffoldHook() {
        cameraScaffold.onScaffoldChanged = {
            updateZoomRowPosition()
            positionWatermarkHint()
        }
        cameraScaffold.doOnLayout { updateZoomRowPosition() }
    }

    override fun observeData() {
        collectStateFlow(viewModel.uiState) { renderState(it) }
        collectEventFlow(viewModel.uiEvent) { handleEvent(it) }

        collectStateFlow(viewModel.watermarkConfigDisplay) { config ->
            binding.watermarkOverlay.watermarkConfig = config
            binding.watermarkOverlay.invalidate()
            updateTemplateSelection(config.template)
            updateRequiredDots(config)
        }
        collectStateFlow(viewModel.locationDisplay) { text ->
            binding.watermarkOverlay.locationText = mapLocation(text)
        }
        collectStateFlow(viewModel.timeBadge) { badge ->
            binding.watermarkOverlay.timeBadge = badge
        }
        collectStateFlow(viewModel.trustedTime) { time ->
            time?.let {
                binding.watermarkOverlay.timeMs = it.timeMs
                updateStatusCapsule()
                updateStatusStrip()
            }
        }
        collectStateFlow(viewModel.locationState) {
            updateStatusCapsule()
            updateStatusStrip()
        }
        collectStateFlow(viewModel.saveQueueDepth) { depth ->
            updateQueueBadge(depth)
        }
        collectStateFlow(viewModel.torchOn) { on ->
            binding.btnFlash.alpha = if (on) 1f else 0.55f
        }
        collectStateFlow(viewModel.recentPhotoUri) { loadThumbnail(it) }
    }

    // region 生命周期

    override fun onResume() {
        super.onResume()
        requireView().isFocusableInTouchMode = true
        requireView().requestFocus()
        requireView().setOnKeyListener { _, keyCode, event ->
            if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) &&
                event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
            ) {
                triggerCapture()
                true
            } else {
                false
            }
        }
        applyPreferences()
        applySystemBarIcons()
        startOrientationSensor()
        if (PermissionIntroState.isDone(requireContext()) && hasCameraPermission()) {
            hideCameraGuide()
            startCameraPreview()
            viewModel.onReturnToCamera()
        } else if (!PermissionIntroState.isDone(requireContext())) {
            binding.cameraGuide.isVisible = false
        } else {
            showPermissionGuide()
        }
        loadThumbnail(viewModel.recentPhotoUri.value)
        // 重开应用时回填最近一张照片，避免缩略图显示「还没有照片」而相册里其实有照片
        viewModel.loadRecentPhoto()
    }

    override fun onPause() {
        super.onPause()
        requireView().setOnKeyListener(null)
        viewModel.stopPreview()
        stopOrientationSensor()
        viewModel.saveQueueDepth.value.let { updateQueueBadge(it) }
    }

    override fun onDestroyView() {
        // 必须先取到根 View：BaseFragment.onDestroyView() 会把 _binding 置空，
        // 之后再访问 binding 会抛 IllegalStateException（曾在离开相机页时崩溃）。
        val root = binding.root
        stopOrientationSensor()
        saveCheckRunnable?.let { root.removeCallbacks(it) }
        statusStripHideRunnable?.let { root.removeCallbacks(it) }
        flashLabelHideRunnable?.let { root.removeCallbacks(it) }
        zoomBadgeHideRunnable?.let { root.removeCallbacks(it) }
        scaleDetector = null
        stripAdapter = null
        zoomWedge = null
        zoomWedgeHost = null
        flashLabel = null
        super.onDestroyView()
    }

    // endregion

    // region 顶栏

    private fun setupTopBar() {
        binding.btnFlash.setOnClickListener {
            viewModel.cycleFlashMode()
            binding.root.post { showFlashLabel() }
        }
        binding.tvAspect.setOnClickListener { viewModel.cycleAspectRatio() }
        binding.btnSettings.setOnClickListener {
            runCatching { findNavController().navigate(R.id.action_camera_to_settings) }
        }
        binding.statusCapsule.setOnClickListener { openStatusDetail() }
    }

    private fun showFlashLabel() {
        val mode = (viewModel.uiState.value as? CameraState.Previewing)?.flashMode
            ?: com.watermark.camera.domain.repository.FlashMode.OFF
        val label = when (mode) {
            com.watermark.camera.domain.repository.FlashMode.AUTO -> getString(R.string.flash_auto)
            com.watermark.camera.domain.repository.FlashMode.ON -> getString(R.string.flash_on)
            else -> getString(R.string.flash_off)
        }
        val host = binding.overlayLayer
        val view = flashLabel ?: TextView(requireContext()).apply {
            setTextAppearance(R.style.TextAppearance_WM_Caption)
            setTextColor(ContextCompat.getColor(requireContext(), R.color.overlay_on))
            background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_overlay_capsule)
            val padH = requireContext().dimenPx(R.dimen.space_3)
            val padV = requireContext().dimenPx(R.dimen.space_1)
            setPadding(padH, padV, padH, padV)
            visibility = View.GONE
            host.addView(this, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            flashLabel = this
        }
        view.text = getString(R.string.flash_label, label)
        val flashLoc = IntArray(2).also { binding.btnFlash.getLocationInWindow(it) }
        val hostLoc = IntArray(2).also { host.getLocationInWindow(it) }
        view.x = (flashLoc[0] - hostLoc[0]).toFloat()
        view.y = (flashLoc[1] - hostLoc[1] + binding.btnFlash.height).toFloat()
        view.visibility = View.VISIBLE
        view.alpha = 0f
        val short = Motion.duration(requireContext(), R.integer.motion_short)
        val medium = Motion.duration(requireContext(), R.integer.motion_short)
        view.animate().alpha(1f).setDuration(short).start()
        flashLabelHideRunnable?.let { binding.root.removeCallbacks(it) }
        val hide = Runnable {
            view.animate().alpha(0f).setDuration(medium).withEndAction {
                view.visibility = View.GONE
            }.start()
        }
        flashLabelHideRunnable = hide
        binding.root.postDelayed(
            hide,
            Motion.length(requireContext(), R.integer.flash_label_hold)
        )
    }

    // endregion

    // region 模板条

    private fun setupTemplateStrip() {
        // 竖屏在底部、横屏在取景区正下方，都是横向芯片条。
        // LinearLayoutManager 默认是 VERTICAL，必须显式构造 HORIZONTAL，
        // 否则芯片会竖着堆叠、把 144px 高的条挤出可视区。
        val manager = LinearLayoutManager(
            requireContext(),
            LinearLayoutManager.HORIZONTAL,
            false
        )
        binding.templateStrip.layoutManager = manager
        val adapter = CameraTemplateStripAdapter(
            onEdit = { openWatermarkPanel(WatermarkPanelSheet.TAB_CONTENT) },
            onSelect = { template ->
                if (template != viewModel.watermarkConfigDisplay.value.template) {
                    viewModel.applyTemplate(template)
                    crossfadeWatermark()
                    Haptics.clockTick(binding.templateStrip)
                }
                centerTemplateChip(template)
                if (hasMissingRequired(template)) {
                    maybeShowFillHint()
                    openWatermarkPanel(WatermarkPanelSheet.TAB_CONTENT)
                }
            },
            onMore = { openAllTemplates() }
        )
        stripAdapter = adapter
        binding.templateStrip.adapter = adapter
        updateTemplateSelection(viewModel.watermarkConfigDisplay.value.template)
    }

    private fun updateTemplateSelection(template: WatermarkTemplate) {
        updateTemplateSelection(template, reveal = false)
    }

    /** reveal=true 时才把芯片滚进可视区；启动/后台刷新保持滚动位置，避免最左侧芯片被裁成半截。 */
    private fun updateTemplateSelection(template: WatermarkTemplate, reveal: Boolean) {
        stripAdapter?.setSelected(template)
        if (reveal) centerTemplateChip(template)
    }

    private fun centerTemplateChip(template: WatermarkTemplate) {
        val adapter = stripAdapter ?: return
        val position = adapter.positionOf(template)
        if (position == androidx.recyclerview.widget.RecyclerView.NO_POSITION) return
        val manager = binding.templateStrip.layoutManager as? LinearLayoutManager ?: return
        binding.templateStrip.post {
            val strip = binding.templateStrip
            val item = manager.findViewByPosition(position)
            if (item == null) {
                // 目标芯片还没布局（可能在可视区外很远）：先滚到它，再由下一次选中对齐。
                manager.scrollToPositionWithOffset(position, strip.paddingStart)
                return@post
            }
            // 只在芯片被裁切时滚最小距离，不强行居中：否则启动时会把最左侧芯片切成半截。
            // clipToPadding=false，所以内边距区域里的内容也是可见的，可视区按 0..width 算。
            val target = when {
                item.left < 0 -> item.left
                item.right > strip.width -> item.right - strip.width
                else -> 0
            }
            if (target != 0) strip.smoothScrollBy(target, 0)
        }
    }

    private fun updateRequiredDots(config: WatermarkConfig) {
        val missing = mutableSetOf<String>()
        WatermarkTemplate.menuEntries().forEach { template ->
            val emptyRequired = TemplateFormCatalog.specOf(template).editable.any { field ->
                field.required && TemplateFormCatalog.readField(config, template, field.key).isBlank()
            }
            if (emptyRequired) missing.add(template.name)
        }
        stripAdapter?.setRequiredMissing(missing)
    }

    private fun hasMissingRequired(template: WatermarkTemplate): Boolean {
        val spec = TemplateFormCatalog.specOf(template)
        val config = viewModel.watermarkConfigDisplay.value
        return spec.editable.any { field ->
            field.required && TemplateFormCatalog.readField(config, template, field.key).isBlank()
        }
    }

    private fun crossfadeWatermark() {
        val duration = Motion.duration(requireContext(), R.integer.motion_short)
        binding.watermarkOverlay.animate().cancel()
        binding.watermarkOverlay.animate().alpha(0.2f).setDuration(duration / 2).withEndAction {
            binding.watermarkOverlay.alpha = 1f
        }.start()
    }

    private fun openAllTemplates() {
        val sheet = AllTemplatesSheet.newInstance(viewModel.watermarkConfigDisplay.value.template)
        sheet.onTemplateSelected = { template ->
            viewModel.applyTemplate(template)
            crossfadeWatermark()
            updateTemplateSelection(template, reveal = true)
        }
        sheet.show(parentFragmentManager, "AllTemplates")
    }

    // endregion

    // region 拍照行

    private fun setupCaptureRow() {
        binding.btnCapture.setOnClickListener { triggerCapture() }
        binding.btnSwitchCamera.setOnClickListener {
            Haptics.clockTick(binding.btnSwitchCamera)
            val durOut = Motion.duration(requireContext(), R.integer.motion_focus_pulse)
            val durIn = Motion.duration(requireContext(), R.integer.motion_short)
            binding.previewView.animate().alpha(0f).setDuration(durOut).withEndAction {
                viewModel.switchCamera()
                binding.previewView.animate().alpha(1f).setDuration(durIn).start()
            }.start()
            binding.btnSwitchCamera.animate().rotationBy(180f)
                .setDuration(Motion.duration(requireContext(), R.integer.motion_medium)).start()
        }
        if (!requireContext().packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)) {
            binding.btnSwitchCamera.isVisible = false
        }
        binding.ivThumb.setOnClickListener { openRecentPhotos() }
        binding.ivThumb.contentDescription = getString(R.string.thumb_empty)
    }

    private fun triggerCapture() {
        if (!viewModel.requestCapture()) return
        Haptics.confirm(binding.btnCapture)
        ShutterSound.play(requireContext())
        playShutterFlash()
        val flyDelay = Motion.length(requireContext(), R.integer.motion_instant)
        binding.root.postDelayed({ playThumbnailFlyIn() }, flyDelay)
    }

    private fun playShutterFlash() {
        if (!Motion.enabled(requireContext())) {
            updateQueueBadge(lastDepth)
            return
        }
        val flash = binding.shutterFlash
        flash.visibility = View.VISIBLE
        flash.alpha = 0f
        flash.animate().cancel()
        val duration = Motion.length(requireContext(), R.integer.motion_instant)
        flash.animate().alpha(0.6f).setDuration(duration / 2).withEndAction {
            flash.animate().alpha(0f).setDuration(duration / 2).withEndAction {
                flash.visibility = View.INVISIBLE
            }.start()
        }.start()
    }

    /** 缩略图飞行：取景区中心 → 左下缩略图，220ms；落点弹跳 150ms（规范 §4.13）。 */
    private fun playThumbnailFlyIn() {
        if (!Motion.enabled(requireContext())) return
        val preview = binding.previewView
        val bitmap = runCatching { preview.bitmap }.getOrNull() ?: return
        val host = binding.overlayLayer ?: return
        val size = requireContext().dimenPx(R.dimen.thumb_size)
        val image = ImageView(requireContext()).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(size, size)
            isClickable = false
        }
        host.addView(image)
        val hostLoc = IntArray(2).also { host.getLocationInWindow(it) }
        val previewLoc = IntArray(2).also { preview.getLocationInWindow(it) }
        val thumbLoc = IntArray(2).also { binding.ivThumb.getLocationInWindow(it) }
        val startX = (previewLoc[0] - hostLoc[0] + preview.width / 2 - size / 2).toFloat()
        val startY = (previewLoc[1] - hostLoc[1] + preview.height / 2 - size / 2).toFloat()
        val endX = (thumbLoc[0] - hostLoc[0]).toFloat()
        val endY = (thumbLoc[1] - hostLoc[1]).toFloat()
        image.x = startX
        image.y = startY
        image.scaleX = 1.6f
        image.scaleY = 1.6f
        image.alpha = 0.9f
        image.animate()
            .x(endX).y(endY).scaleX(1f).scaleY(1f).alpha(0.6f)
            .setDuration(Motion.duration(requireContext(), R.integer.motion_medium))
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                image.animate().alpha(0f).setDuration(
                    Motion.duration(requireContext(), R.integer.motion_short)
                ).withEndAction { host.removeView(image) }.start()
            }
            .start()
    }

    private fun updateQueueBadge(depth: Int) {
        lastDepth = depth
        val maxQueue = viewModel.queueMax
        val warn = viewModel.queueWarnThreshold
        binding.btnCapture.queueFull = depth >= maxQueue
        if (depth <= 0) {
            binding.tvQueueBadge.isVisible = false
            binding.queueSpinner.isVisible = false
            return
        }
        binding.tvQueueBadge.isVisible = true
        binding.tvQueueBadge.text = depth.coerceAtMost(99).toString()
        binding.tvQueueBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(
                requireContext(),
                if (depth >= warn) R.color.warning else R.color.primary
            )
        )
        val showSpinner = depth > 0
        binding.queueSpinner.isVisible = showSpinner && Motion.enabled(requireContext())
    }

    private fun loadThumbnail(uri: String?) {
        val target = uri ?: run {
            binding.ivThumb.setImageResource(R.drawable.ic_ui_photo)
            binding.ivThumb.imageTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), R.color.on_surface_var)
            )
            binding.ivThumb.scaleType = ImageView.ScaleType.CENTER_INSIDE
            binding.ivThumb.setPadding(
                requireContext().dimenPx(R.dimen.space_3),
                requireContext().dimenPx(R.dimen.space_3),
                requireContext().dimenPx(R.dimen.space_3),
                requireContext().dimenPx(R.dimen.space_3)
            )
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = runCatching {
                requireContext().contentResolver.openInputStream(Uri.parse(target))?.use {
                    BitmapFactory.decodeStream(
                        it, null,
                        BitmapFactory.Options().apply { inSampleSize = THUMB_SAMPLE }
                    )
                }
            }.getOrNull()
            if (bitmap == null) return@launch
            binding.ivThumb.imageTintList = null
            binding.ivThumb.scaleType = ImageView.ScaleType.CENTER_CROP
            binding.ivThumb.setPadding(0, 0, 0, 0)
            binding.ivThumb.setImageBitmap(bitmap)
            binding.ivThumb.contentDescription = getString(R.string.thumb_content_desc)
            binding.ivThumb.clipToOutline = true
            val radius = requireContext().dimenPx(R.dimen.thumb_radius).toFloat()
            binding.ivThumb.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            binding.ivThumb.invalidateOutline()
        }
    }

    private fun openRecentPhotos() {
        viewLifecycleOwner.lifecycleScope.launch {
            val photos = runCatching { databaseRepository.getRecentPhotos(50) }.getOrDefault(emptyList())
            val uris = photos.map { it.uri }
            val start = uris.firstOrNull() ?: return@launch
            val args = Bundle().apply {
                putString(ARG_PHOTO_URI, start)
                putStringArray(ARG_ALL_URIS, uris.toTypedArray())
                putBoolean(ARG_FROM_CAMERA, true)
            }
            runCatching {
                findNavController().navigate(R.id.action_camera_to_viewer, args)
            }
        }
    }

    // endregion

    // region 取景区手势 / 对焦 / 曝光

    @SuppressLint("ClickableViewAccessibility")
    private fun setupViewfinderGestures() {
        scaleDetector = ScaleGestureDetector(requireContext(), object :
            ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                scaleInProgress = true
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                scaleInProgress = false
                hideZoomBadgeDelayed()
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val minZ = viewModel.getMinZoomRatio().coerceAtLeast(1f)
                val maxZ = min(viewModel.getMaxZoomRatio().coerceAtLeast(minZ + 0.1f), MAX_USER_ZOOM)
                currentZoom = (currentZoom * detector.scaleFactor).coerceIn(minZ, maxZ)
                viewModel.setZoomRatio(currentZoom)
                updateZoomChipStyles(currentZoom)
                showZoomBadge(currentZoom)
                return true
            }
        })

        binding.previewView.setOnTouchListener { v, event ->
            scaleDetector?.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDown = true
                    touchScaled = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> touchScaled = true
                MotionEvent.ACTION_UP -> {
                    if (touchDown && !touchScaled && !scaleInProgress) {
                        handleTapToFocus(event.x, event.y)
                    }
                    touchDown = false
                }
            }
            v.performClick()
            true
        }

        binding.exposureBar.onExposureChanged = { ev ->
            viewModel.setExposureCompensation(ev)
        }
    }

    private fun handleTapToFocus(x: Float, y: Float) {
        if (binding.cameraGuide.isVisible) return
        val nx = (x / binding.previewView.width).coerceIn(0f, 1f)
        val ny = (y / binding.previewView.height).coerceIn(0f, 1f)
        viewModel.tapToFocus(nx, ny)
        showFocusFrame(x, y)
    }

    private fun showFocusFrame(x: Float, y: Float) {
        val frame = binding.focusFrame
        val size = requireContext().dimenPx(R.dimen.focus_frame)
        frame.visibility = View.VISIBLE
        frame.animate().cancel()
        frame.x = (x - size / 2f).coerceIn(0f, max(0f, binding.previewView.width - size.toFloat()))
        frame.y = (y - size / 2f).coerceIn(0f, max(0f, binding.previewView.height - size.toFloat()))
        frame.scaleX = 1.3f
        frame.scaleY = 1.3f
        frame.alpha = 1f
        frame.animate().scaleX(1f).scaleY(1f)
            .setDuration(Motion.duration(requireContext(), R.integer.motion_short))
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                frame.animate().scaleX(0.92f).scaleY(0.92f)
                    .setDuration(Motion.duration(requireContext(), R.integer.motion_focus_pulse))
                    .withEndAction {
                        frame.animate().scaleX(1f).scaleY(1f)
                            .setDuration(Motion.duration(requireContext(), R.integer.motion_focus_pulse))
                            .start()
                    }.start()
            }.start()

        showExposureBar(x, y)
        frame.postDelayed({
            fadeOutFocusFrame()
        }, Motion.length(requireContext(), R.integer.focus_frame_hold))
    }

    private fun fadeOutFocusFrame() {
        val frame = binding.focusFrame
        frame.animate().alpha(0f)
            .setDuration(Motion.duration(requireContext(), R.integer.motion_theme_fade))
            .withEndAction { frame.visibility = View.GONE }.start()
        binding.exposureBar.animate().alpha(0f)
            .setDuration(Motion.duration(requireContext(), R.integer.motion_theme_fade))
            .withEndAction {
                binding.exposureBar.visibility = View.GONE
                binding.exposureBar.alpha = 1f
            }.start()
    }

    private fun showExposureBar(tapX: Float, tapY: Float) {
        val bar = binding.exposureBar
        val barW = requireContext().dimenPx(R.dimen.exposure_slider_width).toFloat()
        val barH = requireContext().dimenPx(R.dimen.exposure_slider_length).toFloat()
        val frameHalf = requireContext().dimenPx(R.dimen.focus_frame) / 2f
        val gap = requireContext().dimenPx(R.dimen.space_1)
        bar.visibility = View.VISIBLE
        bar.alpha = 1f
        bar.x = (tapX + frameHalf + gap).coerceIn(0f, max(0f, binding.previewView.width - barW))
        bar.y = (tapY - barH / 2f).coerceIn(0f, max(0f, binding.previewView.height - barH))
        bar.evValue = (viewModel.uiState.value as? CameraState.Previewing)?.evValue ?: 0f
    }

    // endregion

    // region 变焦

    private fun setupZoom() {
        val chips = listOf(
            binding.tvZoom05 to 0.5f,
            binding.tvZoom1x to 1f,
            binding.tvZoom2x to 2f
        )
        val minZ = viewModel.getMinZoomRatio().coerceAtLeast(0.1f)
        val maxZ = viewModel.getMaxZoomRatio().coerceAtLeast(1f)
        binding.tvZoom05.isVisible = minZ <= 0.55f
        binding.tvZoom2x.isVisible = maxZ >= 1.9f

        chips.forEach { (chip, ratio) ->
            chip.contentDescription = getString(R.string.zoom_chip_content_desc, chip.text)
            chip.setOnClickListener { applyZoomFromUi(ratio.coerceIn(minZ, maxZ)) }
            chip.setOnLongClickListener {
                showZoomWedge()
                true
            }
            // 视图一律 48dp 热区，圆点视觉由背景层内缩实现（规范 §4.3）
            val touchSize = requireContext().dimenPx(R.dimen.zoom_chip_touch)
            chip.layoutParams = chip.layoutParams.apply {
                width = touchSize
                height = touchSize
            }
            chip.setPadding(0, 0, 0, 0)
            chip.gravity = Gravity.CENTER
            chip.minWidth = touchSize
            chip.minHeight = touchSize
        }
        updateZoomChipStyles(currentZoom)
    }

    private fun applyZoomFromUi(ratio: Float) {
        val minZ = viewModel.getMinZoomRatio().coerceAtLeast(1f)
        val maxZ = min(viewModel.getMaxZoomRatio().coerceAtLeast(minZ + 0.1f), MAX_USER_ZOOM)
        currentZoom = ratio.coerceIn(minZ, maxZ)
        viewModel.setZoomRatio(currentZoom)
        updateZoomChipStyles(currentZoom)
        showZoomBadge(currentZoom)
        hideZoomBadgeDelayed()
    }

    private fun updateZoomChipStyles(zoom: Float) {
        val touchSize = requireContext().dimenPx(R.dimen.zoom_chip_touch)
        val chips = listOf(
            binding.tvZoom05 to 0.5f,
            binding.tvZoom1x to 1f,
            binding.tvZoom2x to 2f
        )
        for ((chip, ratio) in chips) {
            val selected = abs(zoom - ratio) < 0.12f
            // 视觉尺寸（32 / 40）改由背景层内缩表达，触摸区恒定 48dp
            val lp = chip.layoutParams
            if (lp.width != touchSize || lp.height != touchSize) {
                lp.width = touchSize
                lp.height = touchSize
                chip.layoutParams = lp
            }
            chip.setBackgroundResource(
                if (selected) {
                    R.drawable.bg_zoom_chip_selected_touch
                } else {
                    R.drawable.bg_zoom_chip_touch
                }
            )
            if (Motion.enabled(requireContext())) {
                chip.animate().scaleX(1f).scaleY(1f)
                    .setDuration(Motion.duration(requireContext(), R.integer.motion_short)).start()
            }
        }
    }

    private fun showZoomBadge(zoom: Float) {
        val badge = binding.tvZoomBadge
        badge.text = String.format(Locale.US, "%.1f×", zoom)
        badge.visibility = View.VISIBLE
        badge.alpha = 0f
        badge.animate().alpha(1f)
            .setDuration(Motion.duration(requireContext(), R.integer.motion_focus_pulse)).start()
    }

    private fun hideZoomBadgeDelayed() {
        zoomBadgeHideRunnable?.let { binding.root.removeCallbacks(it) }
        val hide = Runnable {
            binding.tvZoomBadge.animate().alpha(0f)
                .setDuration(Motion.duration(requireContext(), R.integer.motion_theme_fade))
                .withEndAction { binding.tvZoomBadge.visibility = View.GONE }.start()
        }
        zoomBadgeHideRunnable = hide
        binding.root.postDelayed(hide, Motion.length(requireContext(), R.integer.zoom_badge_hold))
    }

    private fun ensureZoomWedge() {
        if (zoomWedgeHost != null) return
        val host = FrameLayout(requireContext()).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
            isClickable = true
            setOnClickListener { hideZoomWedge() }
        }
        val wedge = com.watermark.camera.ui.widget.ZoomWedgeView(requireContext()).apply {
            val lp = FrameLayout.LayoutParams(
                requireContext().dimenPx(R.dimen.zoom_wedge_width),
                requireContext().dimenPx(R.dimen.zoom_wedge_height)
            )
            lp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            lp.marginEnd = requireContext().dimenPx(R.dimen.zoom_wedge_margin)
            layoutParams = lp
            isClickable = true
            onZoomChanged = { z ->
                applyZoomFromUi(z)
            }
        }
        host.addView(wedge)
        binding.overlayLayer.addView(host)
        zoomWedgeHost = host
        zoomWedge = wedge
    }

    private fun showZoomWedge() {
        ensureZoomWedge()
        val minZ = viewModel.getMinZoomRatio().coerceAtLeast(1f)
        val maxZ = min(viewModel.getMaxZoomRatio().coerceAtLeast(minZ + 0.1f), MAX_USER_ZOOM)
        zoomWedge?.minZoom = minZ
        zoomWedge?.maxZoom = maxZ
        zoomWedge?.zoomRatio = currentZoom.coerceIn(minZ, maxZ)
        zoomWedgeHost?.visibility = View.VISIBLE
    }

    private fun hideZoomWedge() {
        zoomWedgeHost?.visibility = View.GONE
    }

    private fun updateZoomRowPosition() {
        val lp = binding.zoomChipRow.layoutParams as? FrameLayout.LayoutParams ?: return
        val margin = if (binding.cameraScaffold.stripFloating) {
            requireContext().dimenPx(R.dimen.template_strip_compact) +
                requireContext().dimenPx(R.dimen.space_2)
        } else {
            requireContext().dimenPx(R.dimen.space_3)
        }
        if (lp.bottomMargin != margin) {
            lp.bottomMargin = margin
            binding.zoomChipRow.layoutParams = lp
        }
    }

    // endregion

    // region 水印

    private var lastHintX = 0
    private var lastHintY = 0

    private fun setupWatermarkOverlay() {
        binding.watermarkOverlay.timeMs = System.currentTimeMillis()
        binding.watermarkOverlay.isClickable = true
        binding.watermarkOverlay.contentDescription = getString(
            R.string.watermark_card_content_desc,
            viewModel.watermarkConfigDisplay.value.template.displayName
        )
        binding.watermarkOverlay.onCardClick = {
            openWatermarkPanel(WatermarkPanelSheet.TAB_CONTENT)
        }
        binding.watermarkOverlay.onDragPosition = { x, y, slot ->
            // 快门冻结用最新配置
            viewModel.applyLiveOverlayConfig(
                binding.watermarkOverlay.watermarkConfig
            )
        }
        binding.watermarkOverlay.onPositionChanged = { slot ->
            val config = binding.watermarkOverlay.watermarkConfig
            viewModel.updateWatermarkDrag(
                config.customX ?: 0f,
                config.customY ?: 0f,
                slot
            )
        }
        binding.watermarkOverlay.setOnLongClickListener { true }
    }

    private fun openWatermarkPanel(tab: Int) {
        val panel = WatermarkPanelSheet.newInstance(tab)
        panel.initialConfig = viewModel.watermarkConfigDisplay.value
        panel.locationText = viewModel.locationDisplay.value
        panel.timeBadge = viewModel.timeBadge.value
        panel.timeMs = viewModel.trustedTime.value?.timeMs ?: System.currentTimeMillis()
        panel.onConfigChanged = { config ->
            binding.watermarkOverlay.watermarkConfig = config
            binding.watermarkOverlay.invalidate()
            viewModel.applyConfigFromPicker(config)
            updateRequiredDots(config)
            binding.watermarkOverlay.contentDescription = getString(
                R.string.watermark_card_content_desc,
                config.template.displayName
            )
        }
        panel.onRequestAllTemplates = { openAllTemplates() }
        panel.show(parentFragmentManager, "WatermarkPanel")
    }

    private fun maybeShowDragHint() {
        val prefs = UiPrefs.get(requireContext())
        if (prefs.getBoolean(UiPrefs.HINT_DRAG_SEEN, false)) return
        binding.root.postDelayed({
            if (!isAdded) return@postDelayed
            binding.tvWatermarkHint.text = getString(R.string.hint_drag_watermark)
            binding.tvWatermarkHint.visibility = View.VISIBLE
            positionWatermarkHint()
            prefs.edit().putBoolean(UiPrefs.HINT_DRAG_SEEN, true).apply()
            binding.root.postDelayed({
                if (isAdded) binding.tvWatermarkHint.visibility = View.GONE
            }, Motion.length(requireContext(), R.integer.hint_bubble_hold))
        }, Motion.length(requireContext(), R.integer.motion_short))
        binding.tvWatermarkHint.setOnClickListener {
            binding.tvWatermarkHint.visibility = View.GONE
        }
    }

    private fun maybeShowFillHint() {
        val prefs = UiPrefs.get(requireContext())
        if (prefs.getBoolean(UiPrefs.HINT_FILL_SEEN, false)) return
        binding.tvWatermarkHint.text = getString(R.string.hint_fill_template)
        binding.tvWatermarkHint.visibility = View.VISIBLE
        positionWatermarkHint()
        prefs.edit().putBoolean(UiPrefs.HINT_FILL_SEEN, true).apply()
        binding.root.postDelayed({
            if (isAdded) binding.tvWatermarkHint.visibility = View.GONE
        }, Motion.length(requireContext(), R.integer.hint_bubble_hold))
    }

    /** 轻提示气泡贴在取景区左下，紧邻水印卡片上方。 */
    private fun positionWatermarkHint() {
        val hint = binding.tvWatermarkHint
        hint.measure(
            View.MeasureSpec.makeMeasureSpec(
                requireContext().dimenPx(R.dimen.hint_bubble_max_width), View.MeasureSpec.AT_MOST
            ),
            View.MeasureSpec.UNSPECIFIED
        )
        val margin = requireContext().dimenPx(R.dimen.space_3)
        val bottom = requireContext().dimenPx(R.dimen.watermark_bottom_margin) +
            hint.measuredHeight + requireContext().dimenPx(R.dimen.space_2)
        hint.x = margin.toFloat()
        hint.y = (binding.previewView.height - bottom).toFloat().coerceAtLeast(margin.toFloat())
    }

    private fun mapLocation(text: String): String = when {
        text.isBlank() -> getString(R.string.location_loading)
        text.contains("未授权") -> getString(R.string.location_denied)
        text.contains("失败") -> getString(R.string.location_failed)
        text.contains("定位中") || text.contains("获取中") -> getString(R.string.location_loading)
        else -> text
    }

    // endregion

    // region 状态条与状态胶囊

    private fun setupStatusStrip() {
        binding.btnStripAction.setOnClickListener {
            when (binding.btnStripAction.tag) {
                "torch" -> viewModel.setTorch(true)
                "settings" -> Feedback.openAppSettings(requireContext())
            }
            hideStatusStrip()
        }
    }

    private fun updateStatusCapsule() {
        val location = viewModel.locationState.value
        val badge = viewModel.timeBadge.value
        val lowLight = (viewModel.uiState.value as? CameraState.Previewing)?.isLowLight == true
        val address = viewModel.locationDisplay.value

        val severity = when {
            location == CameraViewModel.LocationState.DENIED -> 3
            location == CameraViewModel.LocationState.FAILED -> 3
            badge.contains(getString(R.string.time_badge_offline)) -> 2
            lowLight -> 2
            else -> 0
        }
        val text = when {
            location == CameraViewModel.LocationState.DENIED ->
                getString(R.string.status_location_denied)
            location == CameraViewModel.LocationState.FAILED ->
                getString(R.string.status_location_failed)
            badge.contains(getString(R.string.time_badge_offline)) ->
                getString(R.string.status_offline)
            location == CameraViewModel.LocationState.LOADING ->
                getString(R.string.status_getting_location)
            // 逆地理解析失败时仓库会回落到经纬度字符串；胶囊只放短状态，
            // 精确坐标在「拍摄状态」详情里看（规范：胶囊不承载长文本）
            address.isNotBlank() -> mapLocation(address).let {
                if (looksLikeCoordinates(it)) getString(R.string.status_normal) else shortAddress(it)
            }
            else -> getString(R.string.status_normal)
        }
        binding.tvStatus.text = text
        binding.vStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(
                requireContext(),
                when (severity) {
                    3 -> R.color.error
                    2 -> R.color.warning
                    else -> R.color.success
                }
            )
        )
        binding.statusCapsule.contentDescription =
            getString(R.string.status_content_desc, text)
    }

    private fun shortAddress(address: String): String {
        val cleaned = address.replace("\n", " ").trim()
        return if (cleaned.length <= 18) cleaned else cleaned.substring(0, 18) + "…"
    }

    /** 经纬度回落文本（如 “39.2373°N, 123.1507°E”）不应塞进状态胶囊。 */
    private fun looksLikeCoordinates(text: String): Boolean = text.contains('°')

    private fun updateStatusStrip() {
        val location = viewModel.locationState.value
        val badge = viewModel.timeBadge.value
        val lowLight = (viewModel.uiState.value as? CameraState.Previewing)?.isLowLight == true

        val message: String?
        val action: String?
        val tag: String?
        when {
            location == CameraViewModel.LocationState.DENIED -> {
                message = getString(R.string.permission_banner_location)
                action = getString(R.string.action_go_settings)
                tag = "settings"
            }
            location == CameraViewModel.LocationState.FAILED -> {
                message = getString(R.string.status_strip_location_failed)
                action = null
                tag = null
            }
            badge.contains(getString(R.string.time_badge_offline)) -> {
                message = getString(R.string.status_strip_offline)
                action = null
                tag = null
            }
            lowLight && viewModel.hasFlashUnit() -> {
                message = getString(R.string.status_strip_low_light)
                action = getString(R.string.low_light_turn_on)
                tag = "torch"
            }
            else -> {
                message = null
                action = null
                tag = null
            }
        }
        if (message == null) {
            hideStatusStrip()
            return
        }
        statusStripHideRunnable?.let { binding.root.removeCallbacks(it) }
        binding.tvStripMessage.text = message
        binding.btnStripAction.visibility = if (action != null) View.VISIBLE else View.GONE
        binding.btnStripAction.text = action ?: ""
        binding.btnStripAction.tag = tag
        binding.ivStripIcon.setImageResource(
            if (location == CameraViewModel.LocationState.DENIED) {
                R.drawable.ic_ui_location
            } else {
                R.drawable.ic_ui_warning
            }
        )
        val strip = binding.statusStrip
        if (strip.visibility != View.VISIBLE) {
            strip.visibility = View.VISIBLE
            strip.alpha = 0f
            strip.translationY = -strip.height.toFloat()
            strip.animate().alpha(1f).translationY(0f)
                .setDuration(Motion.duration(requireContext(), R.integer.motion_theme_fade)).start()
        }
        // 暗光提示 5s 自动收起
        if (tag == "torch") {
            val hide = Runnable { hideStatusStrip() }
            statusStripHideRunnable = hide
            binding.root.postDelayed(
                hide,
                Motion.length(requireContext(), R.integer.focus_frame_hold) +
                    Motion.length(requireContext(), R.integer.flash_label_hold) * 3
            )
        }
    }

    private fun hideStatusStrip() {
        val strip = binding.statusStrip
        if (strip.visibility != View.VISIBLE) return
        strip.animate().alpha(0f)
            .setDuration(Motion.duration(requireContext(), R.integer.motion_short))
            .withEndAction {
                strip.visibility = View.GONE
                strip.alpha = 1f
            }.start()
    }

    private fun openStatusDetail() {
        val t: TrustedTime? = viewModel.trustedTime.value
        val loc: LocationData? = viewModel.locationData.value
        val rows = mutableListOf<Pair<String, String>>()
        rows.add(getString(R.string.status_detail_address) to mapLocation(viewModel.locationDisplay.value))
        rows.add(
            getString(R.string.status_detail_lat_lng) to
                (loc?.let { String.format(Locale.US, "%.6f, %.6f", it.latitude, it.longitude) } ?: "—")
        )
        rows.add(
            getString(R.string.status_detail_accuracy) to
                (loc?.accuracy?.let { String.format(Locale.US, "%.0f m", it) } ?: "—")
        )
        rows.add(
            getString(R.string.status_detail_altitude) to
                (loc?.altitude?.let { String.format(Locale.US, "%.0f m", it) } ?: "—")
        )
        rows.add(getString(R.string.status_detail_time_source) to (t?.source?.label ?: "—"))
        rows.add(
            getString(R.string.status_detail_clock_offset) to
                (t?.let { getString(R.string.settings_seconds, (it.offsetMs / 1000).toInt()) } ?: "—")
        )
        rows.add(
            getString(R.string.status_detail_last_sync) to
                (t?.lastSyncAtMs?.takeIf { it > 0 }?.let { formatTimeHm(it) } ?: "—")
        )
        val permissionMissing = viewModel.locationState.value == CameraViewModel.LocationState.DENIED
        StatusDetailSheet.newInstance(rows, permissionMissing)
            .show(parentFragmentManager, "StatusDetail")
    }

    // endregion

    // region 相机引导

    private fun showPermissionGuide() {
        val guide = binding.cameraGuide
        guide.visibility = View.VISIBLE
        binding.ivGuideIcon.setImageResource(R.drawable.ic_ui_camera)
        binding.tvGuideTitle.text = getString(R.string.camera_permission_title)
        binding.tvGuideDesc.text = getString(R.string.camera_permission_desc)
        binding.btnGuidePrimary.text = getString(R.string.camera_permission_action)
        binding.btnGuidePrimary.setOnClickListener {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
        binding.btnGuideSecondary.visibility = View.VISIBLE
        binding.btnGuideSecondary.setOnClickListener {
            Feedback.openAppSettings(requireContext())
        }
    }

    private fun showCameraError(message: String) {
        val guide = binding.cameraGuide
        guide.visibility = View.VISIBLE
        binding.ivGuideIcon.setImageResource(R.drawable.ic_ui_warning)
        binding.tvGuideTitle.text = getString(R.string.camera_error_title)
        binding.tvGuideDesc.text = getString(R.string.camera_error_desc)
        binding.btnGuidePrimary.text = getString(R.string.action_retry)
        binding.btnGuidePrimary.setOnClickListener {
            hideCameraGuide()
            startCameraPreview()
        }
        binding.btnGuideSecondary.visibility = View.GONE
        Feedback.actionable(
            binding.root, message, R.string.action_retry
        ) { triggerCapture() }
    }

    private fun hideCameraGuide() {
        binding.cameraGuide.visibility = View.GONE
    }

    // endregion

    // region 相机启动与状态

    private fun hasCameraPermission(): Boolean = ContextCompat.checkSelfPermission(
        requireContext(), Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    private fun startCameraPreview() {
        if (!PermissionIntroState.isDone(requireContext())) return
        if (!hasCameraPermission()) {
            showPermissionGuide()
            return
        }
        binding.previewView.alpha = 0f
        viewModel.startPreview(
            lifecycleOwner = viewLifecycleOwner,
            previewSurface = binding.previewView.surfaceProvider
        )
    }

    private fun renderState(state: CameraState) {
        when (state) {
            is CameraState.Idle -> {
                binding.tvAspect.text = "4:3"
            }
            is CameraState.Previewing -> {
                hideCameraGuide()
                binding.previewView.animate().alpha(1f)
                    .setDuration(Motion.duration(requireContext(), R.integer.motion_theme_fade)).start()
                binding.tvAspect.text = state.aspectRatio
                binding.btnFlash.isVisible = viewModel.hasFlashUnit()
                updateFlashIcon(state.flashMode)
                currentZoom = state.zoomRatio.coerceAtLeast(1f)
                updateZoomChipStyles(currentZoom)
                updateStatusCapsule()
                updateStatusStrip()
            }
            is CameraState.Error -> {
                showCameraError(state.message)
            }
            else -> Unit
        }
        binding.btnCapture.isEnabled = state !is CameraState.Error
        if (state is CameraState.Error) {
            binding.btnCapture.queueFull = true
        } else {
            binding.btnCapture.queueFull = lastDepth >= viewModel.queueMax
        }
    }

    private fun updateFlashIcon(mode: com.watermark.camera.domain.repository.FlashMode) {
        binding.btnFlash.setImageResource(
            when (mode) {
                com.watermark.camera.domain.repository.FlashMode.ON -> R.drawable.ic_ui_flash_on
                com.watermark.camera.domain.repository.FlashMode.AUTO -> R.drawable.ic_ui_flash_auto
                else -> R.drawable.ic_ui_flash_off
            }
        )
        val label = when (mode) {
            com.watermark.camera.domain.repository.FlashMode.ON -> getString(R.string.flash_on)
            com.watermark.camera.domain.repository.FlashMode.AUTO -> getString(R.string.flash_auto)
            else -> getString(R.string.flash_off)
        }
        binding.btnFlash.contentDescription = getString(R.string.flash_toggle, label)
    }

    private fun handleEvent(event: CameraEvent) {
        when (event) {
            is CameraEvent.PhotoSaved -> {
                binding.vQueueFailed.visibility = View.GONE
                loadThumbnail(viewModel.recentPhotoUri.value)
                showSaveCheck()
                binding.ivThumb.animate().scaleX(1.12f).scaleY(1.12f)
                    .setDuration(Motion.duration(requireContext(), R.integer.motion_short))
                    .withEndAction {
                        binding.ivThumb.animate().scaleX(1f).scaleY(1f)
                            .setDuration(Motion.duration(requireContext(), R.integer.motion_short))
                            .start()
                    }.start()
                viewLifecycleOwner.lifecycleScope.launch {
                    val recent = runCatching { databaseRepository.getRecentPhotos(1) }
                        .getOrDefault(emptyList()).firstOrNull()?.uri
                    viewModel.setRecentPhoto(recent)
                }
            }
            is CameraEvent.SaveFailed -> {
                binding.vQueueFailed.visibility = View.VISIBLE
                Haptics.reject(binding.root)
                Feedback.actionable(binding.root, event.message, R.string.action_retry) {
                    triggerCapture()
                }
            }
            is CameraEvent.QueueFull -> {
                val now = System.currentTimeMillis()
                if (now - queueFullToastAt > Motion.length(requireContext(), R.integer.queue_full_hint_gap)) {
                    queueFullToastAt = now
                    Feedback.light(binding.root, getString(R.string.queue_full))
                }
            }
            is CameraEvent.ShutterFeedback -> Unit
            is CameraEvent.CaptureHaptic -> Haptics.confirm(binding.btnCapture)
            is CameraEvent.GalleryFlash -> showSaveCheck()
            is CameraEvent.ShowToast -> {
                if (event.isError) {
                    Feedback.actionable(binding.root, event.message)
                } else {
                    Feedback.light(binding.root, event.message)
                }
            }
            is CameraEvent.RequestCameraPermission -> {
                if (!hasCameraPermission()) showPermissionGuide()
            }
            is CameraEvent.RequestRebind -> startCameraPreview()
            else -> Unit
        }
    }

    private fun showSaveCheck() {
        saveCheckRunnable?.let { binding.root.removeCallbacks(it) }
        binding.tvQueueBadge.visibility = View.VISIBLE
        binding.tvQueueBadge.text = "✓"
        binding.tvQueueBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), R.color.success)
        )
        binding.queueSpinner.visibility = View.GONE
        val hide = Runnable {
            binding.tvQueueBadge.visibility = View.GONE
            binding.tvQueueBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), R.color.primary)
            )
        }
        saveCheckRunnable = hide
        binding.root.postDelayed(hide, Motion.length(requireContext(), R.integer.check_badge_hold))
    }

    // endregion

    // region 偏好 / 系统栏 / 方向

    private fun applyPreferences() {
        val context = requireContext()
        // 保持屏幕常亮
        if (UiPrefs.keepScreenOn(context)) {
            requireActivity().window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            requireActivity().window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        binding.gridOverlay.visibility =
            if (UiPrefs.gridLines(context)) View.VISIBLE else View.GONE
        if (!UiPrefs.haptics(context)) {
            // 触感开关只影响我们的统一入口，系统开关由 performHapticFeedback 自己处理
        }
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.cameraScaffold) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            view.requestLayout()
            insets
        }
        ViewCompat.requestApplyInsets(binding.cameraScaffold)
    }

    private fun applySystemBarIcons() {
        val window = requireActivity().window
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val light = !UiPrefs.isNight(requireContext())
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    private fun startOrientationSensor() {
        orientationHelper?.stopListening()
        orientationHelper = OrientationHelper(requireContext()).apply {
            startListening { orientation ->
                binding.watermarkOverlay.deviceOrientation = orientation
                binding.watermarkOverlay.invalidate()
                viewModel.setDeviceOrientation(orientation)
            }
        }
    }

    private fun stopOrientationSensor() {
        orientationHelper?.stopListening()
        orientationHelper = null
    }

    private fun showExitDialog(depth: Int) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.exit_saving_title)
            .setMessage(getString(R.string.exit_saving_message, depth))
            .setPositiveButton(R.string.action_continue_wait, null)
            .setNegativeButton(R.string.action_exit) { _, _ ->
                requireActivity().finish()
            }
            .show()
    }

    // endregion

    companion object {
        private const val MAX_USER_ZOOM = 10.0f
        private const val THUMB_SAMPLE = 8
        const val ARG_PHOTO_URI = "photo_uri"
        const val ARG_ALL_URIS = "all_uris"
        const val ARG_FROM_CAMERA = "from_camera"
    }
}
