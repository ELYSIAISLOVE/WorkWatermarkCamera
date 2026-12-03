package com.watermark.camera.ui.collage

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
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
import com.google.android.material.slider.Slider
import com.watermark.camera.R
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.databinding.FragmentCollageBinding
import com.watermark.camera.ui.common.BaseFragment
import com.watermark.camera.ui.common.Feedback
import com.watermark.camera.util.Haptics
import com.watermark.camera.util.Motion
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.util.dimenPx
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 拼图（规范 §8）：预览、模板、间距/圆角、撤销重做、保存与分享。
 */
@AndroidEntryPoint
class CollageFragment : BaseFragment<FragmentCollageBinding>() {

    private val viewModel: CollageViewModel by viewModels()
    private var importedArguments = false
    private var templateChips = mutableListOf<TextView>()
    private var bitmapCache = mutableMapOf<String, Bitmap?>()

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (viewModel.isDirty.value) {
                confirmDiscard()
            } else {
                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    override fun inflateBinding(
        inflater: LayoutInflater,
        container: ViewGroup?
    ): FragmentCollageBinding = FragmentCollageBinding.inflate(inflater, container, false)

    override fun initViews() {
        applyInsets()
        applySystemBarIcons()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)
        buildTemplateChips()
        setupSliders()
        setupActions()
        importArgumentsOnce()
    }

    override fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.selectedPhotos.collect { photos ->
                        binding.tvCollageEmpty.isVisible = photos.isEmpty()
                        binding.btnCollageSave.isEnabled = photos.isNotEmpty()
                        renderPreview(photos, viewModel.selectedTemplate.value, viewModel.style.value)
                    }
                }
                launch {
                    viewModel.selectedTemplate.collect { template ->
                        updateTemplateSelection(template)
                        renderPreview(viewModel.selectedPhotos.value, template, viewModel.style.value)
                    }
                }
                launch {
                    viewModel.style.collect { style ->
                        binding.sliderCollageSpacing.value = style.spacingPx.toFloat()
                        binding.sliderCollageRadius.value = style.cornerRadiusPx
                        binding.tvCollageSpacing.text =
                            getString(R.string.collage_value_spacing, style.spacingPx)
                        binding.tvCollageRadius.text =
                            getString(R.string.collage_value_radius, style.cornerRadiusPx.toInt())
                        renderPreview(viewModel.selectedPhotos.value, viewModel.selectedTemplate.value, style)
                    }
                }
                launch {
                    viewModel.isGenerating.collect { generating ->
                        binding.collageProgress.isVisible = generating
                        binding.btnCollageSave.isEnabled = !generating &&
                            viewModel.selectedPhotos.value.isNotEmpty()
                    }
                }
                launch {
                    viewModel.canUndo.collect { binding.btnCollageUndo.isEnabled = it }
                }
                launch {
                    viewModel.canRedo.collect { binding.btnCollageRedo.isVisible = it }
                }
                launch {
                    viewModel.savedUri.collect { uri ->
                        if (uri != null) {
                            Feedback.light(binding.root, getString(R.string.collage_saved))
                            viewModel.clearResult()
                        }
                    }
                }
                launch {
                    viewModel.errorMessage.collect { message ->
                        message?.let {
                            Feedback.actionable(binding.root, it)
                            viewModel.clearError()
                        }
                    }
                }
            }
        }
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.collageRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.collageTopBar.updatePadding(top = bars.top, left = bars.left, right = bars.right)
            insets
        }
        ViewCompat.requestApplyInsets(binding.collageRoot)
    }

    private fun applySystemBarIcons() {
        val window = requireActivity().window
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val light = !UiPrefs.isNight(requireContext())
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    private fun importArgumentsOnce() {
        if (importedArguments) return
        val uris = arguments?.getStringArray(ARG_URIS)?.toList()
            ?: arguments?.getStringArrayList(ARG_URIS) ?: return
        if (uris.isEmpty()) return
        importedArguments = true
        viewModel.importFromPicker(requireContext(), uris.map { Uri.parse(it) })
    }

    // region 模板与滑杆

    private fun buildTemplateChips() {
        val row = binding.collageTemplateRow
        row.removeAllViews()
        templateChips.clear()
        val names = mapOf(
            CollageTemplate.VerticalLong to R.string.collage_template_long,
            CollageTemplate.Grid2 to R.string.collage_template_2,
            CollageTemplate.Grid4 to R.string.collage_template_4,
            CollageTemplate.Grid9 to R.string.collage_template_9
        )
        val context = requireContext()
        CollageTemplate.ALL.forEach { template ->
            val chip = TextView(context).apply {
                text = getString(names[template] ?: R.string.collage_title)
                setTextAppearance(R.style.TextAppearance_WM_Secondary)
                setTextColor(ContextCompat.getColorStateList(context, R.color.color_capsule_text))
                background = ContextCompat.getDrawable(context, R.drawable.bg_capsule_selector_touch)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                val h = context.dimenPx(R.dimen.touch_target)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, h
                ).apply { marginEnd = context.dimenPx(R.dimen.space_2) }
                val padH = context.dimenPx(R.dimen.template_chip_pad_h)
                setPadding(padH, 0, padH, 0)
                setOnClickListener {
                    viewModel.selectTemplate(template)
                    Haptics.clockTick(this)
                }
            }
            chip.isSelected = template == viewModel.selectedTemplate.value
            templateChips.add(chip)
            row.addView(chip)
        }
    }

    private fun updateTemplateSelection(template: CollageTemplate) {
        CollageTemplate.ALL.forEachIndexed { index, item ->
            templateChips.getOrNull(index)?.isSelected = item == template
        }
    }

    private fun setupSliders() {
        binding.sliderCollageSpacing.addOnChangeListener { _, value, fromUser ->
            if (fromUser) viewModel.setSpacingPx(value.toInt())
        }
        binding.sliderCollageSpacing.addOnSliderTouchListener(
            object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) {}
                override fun onStopTrackingTouch(slider: Slider) {
                    Haptics.clockTick(binding.root)
                }
            }
        )
        binding.sliderCollageRadius.addOnChangeListener { _, value, fromUser ->
            if (fromUser) viewModel.setCornerRadiusPx(value)
        }
        binding.sliderCollageRadius.addOnSliderTouchListener(
            object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) {}
                override fun onStopTrackingTouch(slider: Slider) {
                    Haptics.clockTick(binding.root)
                }
            }
        )
    }

    private fun renderPreview(
        photos: List<String>,
        template: CollageTemplate,
        style: com.watermark.camera.data.collage.CollageEngine.CollageStyle
    ) {
        binding.ivCollagePreview.setStyle(template, style.spacingPx, style.cornerRadiusPx)
        val cached = photos.map { bitmapCache[it] }
        if (cached.all { it != null } && cached.size == photos.size) {
            binding.ivCollagePreview.setBitmaps(cached)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmaps = withContext(Dispatchers.IO) {
                photos.map { path ->
                    bitmapCache[path] ?: decodeThumb(path)?.also { bitmapCache[path] = it }
                }
            }
            binding.ivCollagePreview.setBitmaps(bitmaps)
        }
    }

    private fun decodeThumb(path: String): Bitmap? = runCatching {
        val uri = Uri.parse(path)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        requireContext().contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 720) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        requireContext().contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }.getOrNull()

    // endregion

    // region 操作

    private fun setupActions() {
        binding.btnCollageBack.setOnClickListener {
            if (viewModel.isDirty.value) confirmDiscard() else findNavController().popBackStack()
        }
        binding.btnCollageUndo.setOnClickListener { viewModel.undo() }
        binding.btnCollageRedo.setOnClickListener { viewModel.redo() }
        binding.btnCollageSave.setOnClickListener {
            viewModel.generateCollage()
        }
        binding.btnCollageShareOutlined.setOnClickListener { shareResult() }
    }

    private fun confirmDiscard() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.collage_discard_title)
            .setMessage(R.string.collage_discard_message)
            .setPositiveButton(R.string.collage_discard_confirm) { _, _ ->
                backCallback.isEnabled = false
                findNavController().popBackStack()
            }
            .setNegativeButton(R.string.collage_discard_keep, null)
            .show()
    }

    private fun shareResult() {
        val uri = viewModel.savedUri.value
        if (uri == null) {
            Feedback.light(binding.root, getString(R.string.collage_save))
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.viewer_share_title)))
    }

    // endregion

    companion object {
        const val ARG_URIS = "collage_uris"
    }
}
