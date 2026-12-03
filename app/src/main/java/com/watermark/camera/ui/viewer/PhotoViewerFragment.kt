package com.watermark.camera.ui.viewer

import android.content.Intent
import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.watermark.camera.R
import com.watermark.camera.databinding.FragmentPhotoViewerBinding
import com.watermark.camera.domain.model.TimeSource
import com.watermark.camera.domain.repository.PhotoMetadata
import com.watermark.camera.domain.repository.VerificationResult
import com.watermark.camera.ui.camera.CameraFragment
import com.watermark.camera.ui.common.BaseFragment
import com.watermark.camera.ui.common.Feedback
import com.watermark.camera.ui.watermark.PhotoInfoSheet
import com.watermark.camera.util.Motion
import com.watermark.camera.util.applyBottomInset
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.util.dimenPx
import com.watermark.camera.util.formatDateTimeCn
import com.watermark.camera.util.formatTimeHm
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * 照片查看（规范 §7）：最近拍摄模式与普通模式共用。
 *
 * 左右滑动切换、双击 2.5×、双指缩放、放大后平移、下拉退出、单击切换顶底栏。
 */
@AndroidEntryPoint
class PhotoViewerFragment : BaseFragment<FragmentPhotoViewerBinding>() {

    private val viewModel: PhotoViewerViewModel by viewModels()

    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var barsVisible = true

    private var downY = 0f
    private var pulling = false
    private var activePointerId = -1

    private lateinit var gestureDetector: GestureDetector
    private lateinit var scaleDetector: android.view.ScaleGestureDetector

    private val pullThreshold by lazy { requireContext().dimenPx(R.dimen.pull_dismiss_threshold) }

    override fun inflateBinding(
        inflater: LayoutInflater,
        container: ViewGroup?
    ): FragmentPhotoViewerBinding = FragmentPhotoViewerBinding.inflate(inflater, container, false)

    override fun initViews() {
        applyInsets()
        applySystemBarIcons()
        val start = arguments?.getString(CameraFragment.ARG_PHOTO_URI)
        if (start.isNullOrBlank()) {
            findNavController().popBackStack()
            return
        }
        val all = readUriList(arguments, CameraFragment.ARG_ALL_URIS)
        val fromCamera = arguments?.getBoolean(CameraFragment.ARG_FROM_CAMERA, false) ?: false
        viewModel.setPhotoList(start, all, fromCamera)
        binding.btnAllAlbums.isVisible = fromCamera
        setupGestures()
        setupButtons()
    }

    override fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.photoUri.collect { uri ->
                        uri?.let { loadPhoto(it) }
                    }
                }
                launch {
                    viewModel.metadata.collect { meta ->
                        binding.tvViewerTitle.text = meta?.timestamp?.let { formatDateTimeCn(it) }
                            ?: getString(R.string.viewer_info_title)
                    }
                }
                launch {
                    viewModel.isVerifying.collect { verifying ->
                        binding.verifySpinner.isVisible = verifying
                        binding.btnViewerVerify.alpha = if (verifying) 0.38f else 1f
                    }
                }
                launch {
                    viewModel.verification.collect { result -> renderVerification(result) }
                }
                launch {
                    viewModel.error.collect { message ->
                        message?.let {
                            Feedback.actionable(binding.root, it)
                            viewModel.clearError()
                        }
                    }
                }
                launch {
                    viewModel.shareUri.collect { uri ->
                        uri?.let {
                            showShareOptions(it)
                            viewModel.consumeShare()
                        }
                    }
                }
                launch {
                    viewModel.deleted.collect { deleted ->
                        if (deleted) {
                            val target = if (viewModel.fromCamera.value) {
                                R.id.cameraFragment
                            } else {
                                R.id.galleryFragment
                            }
                            runCatching { findNavController().popBackStack(target, false) }
                        }
                    }
                }
            }
        }
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.viewerRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
        binding.viewerTopBar.updatePadding(top = bars.top, left = bars.left, right = bars.right)
        binding.viewerBottomBar.applyBottomInset(
            requireContext().dimenPx(R.dimen.viewer_bar_height),
            bars.bottom
        )
            insets
        }
        ViewCompat.requestApplyInsets(binding.viewerRoot)
    }

    private fun applySystemBarIcons() {
        val window = requireActivity().window
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val light = !UiPrefs.isNight(requireContext())
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    // region 图片与手势

    private fun loadPhoto(uri: Uri) {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        applyTransform()
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    requireContext().contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    var sample = 1
                    val target = resources.displayMetrics.widthPixels
                    while (bounds.outWidth / (sample * 2) >= target) sample *= 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    requireContext().contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, options)
                    }
                }.getOrNull()
            }
            if (bitmap != null) {
                binding.ivViewerPhoto.setImageBitmap(bitmap)
            } else {
                Feedback.light(binding.root, getString(R.string.feedback_invalid_photo))
            }
        }
    }

    // ivViewerPhoto 是系统 ImageView，无法 override performClick；
    // 触摸处理里已在 ACTION_UP 主动补发 performClick()，故这里只做说明性抑制（规范 A-07）。
    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        gestureDetector = GestureDetector(requireContext(), object :
            GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                toggleBars()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                scale = if (scale > 1.05f) 1f else 2.5f
                offsetX = 0f
                offsetY = 0f
                animateTransform()
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null || scale > 1.05f) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (abs(dx) > abs(dy) && abs(dx) > SWIPE_MIN_DISTANCE_PX && abs(velocityX) > SWIPE_MIN_VELOCITY) {
                    if (dx < 0) viewModel.next() else viewModel.prev()
                    return true
                }
                return false
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (scale <= 1.05f || e1 == null) return false
                offsetX -= distanceX
                offsetY -= distanceY
                clampOffsets()
                applyTransform()
                return true
            }
        })

        scaleDetector = android.view.ScaleGestureDetector(requireContext(), object :
            android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                scale = (scale * detector.scaleFactor).coerceIn(1f, MAX_SCALE)
                if (scale <= 1.01f) {
                    offsetX = 0f
                    offsetY = 0f
                }
                clampOffsets()
                applyTransform()
                return true
            }
        })

        binding.ivViewerPhoto.setOnTouchListener { v, event ->
            scaleDetector.onTouchEvent(event)
            gestureDetector.onTouchEvent(event)
            handlePull(event)
            // 无障碍：整块图片消费了触摸，抬手时补发标准点击（规范 A-07）
            if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
            true
        }
    }

    /** 下拉退出：图片随手指缩小，背景逐渐透明；超过 120dp 或速度足够则退出。 */
    private fun handlePull(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.y
                pulling = scale <= 1.05f
                activePointerId = event.getPointerId(0)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!pulling || event.pointerCount > 1) {
                    pulling = false
                    return
                }
                val dy = (event.y - downY).coerceAtLeast(0f)
                if (dy <= 0f) return
                val progress = (dy / (height * 2f)).coerceIn(0f, 0.35f)
                binding.ivViewerPhoto.translationY = dy * 0.5f
                binding.ivViewerPhoto.scaleX = 1f - progress
                binding.ivViewerPhoto.scaleY = 1f - progress
                binding.viewerRoot.alpha = 1f - progress
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!pulling) return
                pulling = false
                val dy = (event.y - downY).coerceAtLeast(0f)
                if (dy > pullThreshold) {
                    pop()
                } else {
                    binding.ivViewerPhoto.animate().translationY(0f).scaleX(1f).scaleY(1f)
                        .setDuration(Motion.duration(requireContext(), R.integer.motion_short)).start()
                    binding.viewerRoot.animate().alpha(1f)
                        .setDuration(Motion.duration(requireContext(), R.integer.motion_short)).start()
                }
            }
        }
    }

    private fun pop() {
        val target = if (viewModel.fromCamera.value) R.id.cameraFragment else R.id.galleryFragment
        runCatching { findNavController().popBackStack(target, false) }
    }

    private fun toggleBars() {
        barsVisible = !barsVisible
        val alpha = if (barsVisible) 1f else 0f
        val duration = Motion.duration(requireContext(), R.integer.motion_theme_fade)
        binding.viewerTopBar.animate().alpha(alpha).setDuration(duration).withEndAction {
            binding.viewerTopBar.isVisible = barsVisible
        }.start()
        binding.viewerBottomBar.animate().alpha(alpha).setDuration(duration).withEndAction {
            binding.viewerBottomBar.isVisible = barsVisible
        }.start()
    }

    private fun applyTransform() {
        binding.ivViewerPhoto.scaleX = scale
        binding.ivViewerPhoto.scaleY = scale
        binding.ivViewerPhoto.translationX = offsetX
        binding.ivViewerPhoto.translationY = offsetY
    }

    private fun animateTransform() {
        val duration = Motion.duration(requireContext(), R.integer.motion_long)
        binding.ivViewerPhoto.animate().scaleX(scale).scaleY(scale)
            .translationX(offsetX).translationY(offsetY)
            .setDuration(duration).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun clampOffsets() {
        if (scale <= 1.05f) {
            offsetX = 0f
            offsetY = 0f
            return
        }
        val maxX = width * (scale - 1f) / 2f
        val maxY = height * (scale - 1f) / 2f
        offsetX = offsetX.coerceIn(-maxX, maxX)
        offsetY = offsetY.coerceIn(-maxY, maxY)
    }

    // endregion

    // region 顶栏 / 底栏

    private fun setupButtons() {
        binding.btnViewerBack.setOnClickListener { pop() }
        binding.btnAllAlbums.setOnClickListener {
            runCatching { findNavController().navigate(R.id.action_viewer_to_gallery) }
        }
        binding.btnViewerMore.setOnClickListener { showShareOptions(viewModel.photoUri.value) }
        binding.lockedChip.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.viewer_locked_explain)
                .setPositiveButton(R.string.action_learn_more, null)
                .show()
        }
        binding.btnViewerShare.setOnClickListener { showShareOptions(viewModel.photoUri.value) }
        binding.btnViewerVerify.setOnClickListener {
            Haptics()
            viewModel.verifyPhoto()
        }
        binding.btnViewerInfo.setOnClickListener { showInfoSheet() }
        binding.btnViewerDelete.setOnClickListener { confirmDelete() }
        binding.verifyResultCard.setOnClickListener {
            binding.verifyResultCard.isVisible = false
            viewModel.clearVerification()
        }
    }

    private fun Haptics() = com.watermark.camera.util.Haptics.clockTick(binding.root)

    private fun confirmDelete() {
        val seconds = resources.getInteger(R.integer.delete_undo_seconds)
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(getString(R.string.viewer_delete_message, seconds))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                viewModel.deleteCurrent()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showInfoSheet() {
        val meta = viewModel.metadata.value
        val rows = mutableListOf<Pair<String, String>>()
        rows.add(
            getString(R.string.viewer_info_time) to
                (meta?.timestamp?.let { formatDateTimeCn(it) } ?: "—")
        )
        rows.add(
            getString(R.string.viewer_info_lat_lng) to
                (if (meta?.latitude != null && meta.longitude != null) {
                    String.format(Locale.US, "%.6f, %.6f", meta.latitude, meta.longitude)
                } else "—")
        )
        rows.add(
            getString(R.string.viewer_info_altitude) to
                (meta?.altitude?.let { String.format(Locale.US, "%.0f m", it) } ?: "—")
        )
        rows.add(
            getString(R.string.viewer_info_custom) to
                (meta?.imageDescription?.lineSequence()?.drop(1)?.joinToString(" / ") ?: "—")
        )
        rows.add(
            getString(R.string.viewer_info_template) to
                (meta?.watermarkConfigJson?.let { parseTemplateName(it) } ?: "—")
        )
        rows.add(
            getString(R.string.viewer_info_resolution) to
                (meta?.let { "${it.width}×${it.height} · ${fileSizeLabel()}" } ?: "—")
        )
        val evidence = mutableListOf<Pair<String, String>>()
        evidence.add(
            getString(R.string.viewer_evidence_time_source) to
                (sourceLabel(meta) ?: "—")
        )
        evidence.add(
            getString(R.string.viewer_evidence_offset) to
                (meta?.let { getString(R.string.settings_seconds, (it.clockOffsetMs / 1000).toInt()) } ?: "—")
        )
        evidence.add(
            getString(R.string.viewer_evidence_digest) to (meta?.verificationHash ?: "—")
        )
        PhotoInfoSheet.newInstance(rows, evidence)
            .show(parentFragmentManager, "PhotoInfo")
    }

    private fun fileSizeLabel(): String {
        val uri = viewModel.photoUri.value ?: return "—"
        val bytes = viewModel.fileSize(uri)
        if (bytes <= 0) return "—"
        return if (bytes >= 1024 * 1024) {
            String.format(Locale.US, "%.1f MB", bytes / 1024f / 1024f)
        } else {
            String.format(Locale.US, "%d KB", max(1L, bytes / 1024))
        }
    }

    private fun parseTemplateName(json: String): String = runCatching {
        val obj = org.json.JSONObject(json)
        val name = obj.optString("template")
        com.watermark.camera.data.model.WatermarkTemplate.entries
            .firstOrNull { it.name == name }?.displayName
    }.getOrNull() ?: "—"

    private fun sourceLabel(meta: PhotoMetadata?): String? = when (meta?.timeSource) {
        TimeSource.NETWORK.name -> getString(R.string.time_badge_trusted) + "（联网授时）"
        TimeSource.OFFLINE_ANCHORED.name -> getString(R.string.time_badge_offline) + "（按上次校准推进）"
        TimeSource.DEVICE.name -> getString(R.string.time_badge_device) + "（未联网校准）"
        else -> null
    }

    // endregion

    // region 验真与分享

    private fun renderVerification(result: VerificationResult?) {
        if (result == null) {
            binding.verifyResultCard.isVisible = false
            return
        }
        val (icon, tint, title, desc) = when (result) {
            is VerificationResult.Authentic -> listOf(
                R.drawable.ic_ui_check_circle, R.color.success,
                R.string.viewer_verify_authentic, R.string.viewer_verify_authentic_desc
            )
            is VerificationResult.Tampered -> listOf(
                R.drawable.ic_ui_warning, R.color.error,
                R.string.viewer_verify_tampered, R.string.viewer_verify_tampered_desc
            )
            is VerificationResult.Failed -> listOf(
                R.drawable.ic_ui_warning, R.color.warning,
                R.string.viewer_verify_unknown, R.string.viewer_verify_unknown_desc
            )
        }
        binding.ivVerifyIcon.setImageResource(icon as Int)
        binding.ivVerifyIcon.imageTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), tint as Int)
        )
        binding.tvVerifyTitle.setText(title as Int)
        binding.tvVerifyDesc.setText(desc as Int)
        val card = binding.verifyResultCard
        card.isVisible = true
        card.alpha = 0f
        card.translationY = requireContext().dimenPx(R.dimen.space_6).toFloat()
        card.animate().alpha(1f).translationY(0f)
            .setDuration(Motion.duration(requireContext(), R.integer.motion_medium)).start()
    }

    private fun showShareOptions(uri: Uri?) {
        if (uri == null) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.viewer_share_title)
            .setItems(
                arrayOf(
                    getString(R.string.viewer_share_original),
                    getString(R.string.viewer_share_with_report)
                )
            ) { _, which ->
                if (which == 0) shareImage(uri, null) else shareImage(uri, buildReport())
            }
            .show()
    }

    private fun buildReport(): String {
        val meta = viewModel.metadata.value
        val sb = StringBuilder()
        sb.appendLine("工作留证说明")
        meta?.timestamp?.let { sb.appendLine("时间：${formatDateTimeCn(it)}") }
        sourceLabel(meta)?.let { sb.appendLine("时间来源：$it") }
        if (meta?.latitude != null && meta.longitude != null) {
            sb.appendLine(String.format(Locale.US, "地点：%.6f, %.6f", meta.latitude, meta.longitude))
        }
        sb.appendLine("（由水印相机生成，照片本身未做任何修改）")
        return sb.toString()
    }

    private fun shareImage(uri: Uri, extraText: String?) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            extraText?.let { putExtra(Intent.EXTRA_TEXT, it) }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.viewer_share_title)))
    }

    // endregion

    private val width: Int get() = binding.ivViewerPhoto.width
    private val height: Int get() = binding.ivViewerPhoto.height

    companion object {
        private const val MAX_SCALE = 5f
        private const val SWIPE_MIN_DISTANCE_PX = 80f
        private const val SWIPE_MIN_VELOCITY = 200f

        fun readUriList(bundle: Bundle?, key: String): List<String> {
            bundle?.getStringArray(key)?.let { return it.toList() }
            bundle?.getStringArrayList(key)?.let { return it }
            return emptyList()
        }
    }
}
