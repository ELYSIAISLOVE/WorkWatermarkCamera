package com.watermark.camera.ui.watermark

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.watermark.camera.R
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkFont
import com.watermark.camera.data.model.WatermarkPosition
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.model.TimeStyle
import com.watermark.camera.data.watermark.TemplateFormCatalog
import com.watermark.camera.databinding.SheetWatermarkPanelBinding
import com.watermark.camera.util.Haptics
import com.watermark.camera.util.Motion
import com.watermark.camera.util.UiPrefs
import com.watermark.camera.util.dimenPx
import com.watermark.camera.util.formatTimeHm

/**
 * 水印面板（规范 §5）：内容 / 样式 / 位置三个 Tab。
 *
 * - 顶部实时预览卡由 WatermarkRenderer 直接绘制；
 * - 修改任何项立即回调并自动保存（没有「保存」按钮）；
 * - 关闭方式：下滑、点遮罩、关闭按钮、系统返回四种等价。
 */
class WatermarkPanelSheet : BottomSheetDialogFragment() {

    companion object {
        private const val ARG_TAB = "tab"
        const val TAB_CONTENT = 0
        const val TAB_STYLE = 1
        const val TAB_POSITION = 2

        fun newInstance(tab: Int = TAB_CONTENT): WatermarkPanelSheet =
            WatermarkPanelSheet().apply {
                arguments = Bundle().apply { putInt(ARG_TAB, tab) }
            }
    }

    /** 打开时的水印配置。 */
    var initialConfig: WatermarkConfig = WatermarkConfig()

    /** 当前地点文本（与相机页一致）。 */
    var locationText: String = ""

    /** 时间来源徽标。 */
    var timeBadge: String = ""

    var timeMs: Long = System.currentTimeMillis()

    /** 配置变化回调（相机页据此刷新实时水印并持久化）。 */
    var onConfigChanged: ((WatermarkConfig) -> Unit)? = null

    /** 请求打开「全部模板」网格。 */
    var onRequestAllTemplates: (() -> Unit)? = null

    private var _binding: SheetWatermarkPanelBinding? = null
    private val binding get() = _binding!!

    private var config: WatermarkConfig = WatermarkConfig()
    private var currentTab = TAB_CONTENT
    private val fieldRows = mutableListOf<FieldRow>()
    private var lastPreviewAt = 0L

    private data class FieldRow(
        val field: TemplateFormCatalog.EditableField,
        val layout: TextInputLayout,
        val edit: TextInputEditText
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.Theme_WM_BottomSheetDialog)
        currentTab = arguments?.getInt(ARG_TAB, TAB_CONTENT) ?: TAB_CONTENT
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetWatermarkPanelBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val behavior = dialog.behavior
            behavior.isHideable = true
            behavior.skipCollapsed = false
        }
        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        config = initialConfig
        applyInsets()
        setupTabs()
        setupPreview()
        buildContentTab()
        setupStyleTab()
        buildPositionTab()
        selectTab(currentTab, animate = false)
    }

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog ?: return
        val window: Window = dialog.window ?: return
        // ADJUST_RESIZE 已废弃，改用 ADJUST_NOTHING 之外的现代组合：
        // 面板打开时不该弹键盘（用户是来看预览的），需要输入时点输入框自然会弹出。
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        )
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val maxWidth = dimen(R.dimen.sheet_max_width)
        val width = minOf(screenW, maxWidth)
        val maxPercent = resources.getInteger(R.integer.sheet_max_percent)
        val height = (screenH * maxPercent / 100f).toInt()
        window.setLayout(width, height)
        window.setGravity(Gravity.BOTTOM)

        val behavior = dialog.behavior
        val initialPercent = resources.getInteger(R.integer.sheet_initial_percent)
        val percentPeek = (screenH * initialPercent / 100f).toInt()
        // 折叠态必须给 Tab 内容留出最小高度：横屏时屏幕只有 1080px 高，
        // 50% 折叠高度扣掉把手+预览卡+Tab 行后只剩几十像素，输入框被压成 0 高、
        // 用户完全看不到内容 Tab 的表单（实测 2340x1080 下 tabContainer 高度为 0）。
        // 注意：此处不能用 child.measuredHeight——onStart 时子视图尚未完成测量，全是 0。
        // 固定区高度按 dimens 直接算：把手区 + 预览卡 + Tab 行 + 分割线。
        val contentMin = dimen(R.dimen.sheet_collapsed_content_min)
        val dividerH = (resources.displayMetrics.density + 0.5f).toInt()
        val fixed = dimen(R.dimen.sheet_handle_height) + dimen(R.dimen.space_2) * 3 +
            dimen(R.dimen.sheet_preview_height) + dimen(R.dimen.tab_height) + dividerH
        behavior.peekHeight = minOf(height, maxOf(percentPeek, fixed + contentMin))
        behavior.state = BottomSheetBehavior.STATE_COLLAPSED
    }

    private fun dimen(id: Int): Int = requireContext().dimenPx(id)

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.sheetRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.sheetRoot.updatePadding(
                left = bars.left,
                right = bars.right,
                bottom = bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.sheetRoot)
    }

    // region 顶部预览

    private fun setupPreview() {
        binding.previewView.config = config
        binding.previewView.locationText = resolvedLocation()
        binding.previewView.timeBadge = timeBadge
        binding.previewView.timeMs = timeMs
        binding.previewCard.clipToOutline = true
        binding.previewCard.outlineProvider = roundRectOutline()
    }

    private fun roundRectOutline(): android.view.ViewOutlineProvider =
        object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(
                    0, 0, view.width, view.height,
                    view.context.dimenPx(R.dimen.radius_medium).toFloat()
                )
            }
        }

    private fun schedulePreviewUpdate() {
        val now = System.currentTimeMillis()
        val interval = resources.getInteger(R.integer.preview_throttle).toLong()
        if (now - lastPreviewAt < interval) return
        lastPreviewAt = now
        binding.previewView.config = config
        binding.previewView.invalidate()
    }

    // endregion

    // region Tab

    private fun setupTabs() {
        binding.tabContentLabel.setOnClickListener { selectTab(TAB_CONTENT) }
        binding.tabStyleLabel.setOnClickListener { selectTab(TAB_STYLE) }
        binding.tabPositionLabel.setOnClickListener { selectTab(TAB_POSITION) }
        binding.tabBar.doOnLayout {
            val tabWidth = binding.tabBar.width / 3
            binding.tabIndicator.layoutParams = binding.tabIndicator.layoutParams.apply {
                width = tabWidth
            }
            binding.tabIndicator.requestLayout()
            binding.tabIndicator.translationX = tabWidth * currentTab.toFloat()
        }
    }

    private fun selectTab(tab: Int, animate: Boolean = true) {
        currentTab = tab
        val views = listOf(binding.tabContent, binding.tabStyle, binding.tabPosition)
        views.forEachIndexed { index, v ->
            val active = index == tab
            if (active) {
                v.visibility = View.VISIBLE
                v.alpha = 0f
                v.animate()
                    .alpha(1f)
                    .setDuration(if (animate) Motion.duration(requireContext(), R.integer.motion_short) else 0L)
                    .start()
            } else {
                v.visibility = View.GONE
            }
        }
        val labels = listOf(binding.tabContentLabel, binding.tabStyleLabel, binding.tabPositionLabel)
        labels.forEachIndexed { index, label ->
            label.isSelected = index == tab
            label.setTextColor(
                ContextCompat.getColor(
                    requireContext(),
                    if (index == tab) R.color.primary_text else R.color.on_surface_var
                )
            )
        }
        val tabWidth = binding.tabBar.width / 3
        val target = tabWidth * tab.toFloat()
        if (animate && Motion.enabled(requireContext())) {
            binding.tabIndicator.animate()
                .translationX(target)
                .setDuration(Motion.duration(requireContext(), R.integer.motion_theme_fade))
                .start()
        } else {
            binding.tabIndicator.translationX = target
        }
    }

    // endregion

    // region 内容 Tab

    private fun buildContentTab() {
        val form = binding.contentForm
        form.removeAllViews()

        // 时间与地点：自动采集，只读（规范 §5.3）
        form.addView(readOnlyRow(
            label = getString(R.string.picker_time_row),
            value = formatNow(),
            badge = timeBadge,
            explain = getString(R.string.watermark_time_why)
        ))
        form.addView(readOnlyRow(
            label = getString(R.string.picker_location_row),
            value = resolvedLocation(),
            badge = "",
            explain = getString(R.string.watermark_location_why)
        ))

        val spec = TemplateFormCatalog.specOf(config.template)
        fieldRows.clear()
        spec.editable.forEachIndexed { index, field ->
            val row = createFieldRow(field, isLast = index == spec.editable.lastIndex)
            form.addView(row.layout)
            fieldRows.add(row)
        }

        // 焦点落在第一个空的必填项
        val firstEmpty = fieldRows.firstOrNull {
            it.field.required && it.edit.text.isNullOrBlank()
        }
        firstEmpty?.let { firstEmpty.edit.requestFocus() }
    }

    private fun formatNow(): String = formatTimeHm(timeMs)

    private fun resolvedLocation(): String = when {
        locationText.isBlank() -> getString(R.string.location_loading)
        locationText.contains("未授权") -> getString(R.string.location_denied)
        locationText.contains("失败") -> getString(R.string.location_failed)
        locationText.contains("定位中") || locationText.contains("获取中") ->
            getString(R.string.location_loading)
        else -> locationText
    }

    private fun readOnlyRow(label: String, value: String, badge: String, explain: String): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dimen(R.dimen.field_row_height)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        column.addView(TextView(ctx).apply {
            text = label
            setTextAppearance(R.style.TextAppearance_WM_Caption)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_var))
        })
        column.addView(TextView(ctx).apply {
            text = if (badge.isBlank()) value else "$value · $badge"
            setTextAppearance(R.style.TextAppearance_WM_Body)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
        })
        row.addView(column)

        val info = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_ui_info)
            imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(ctx, R.color.on_surface_var)
            )
            contentDescription = getString(R.string.action_learn_more)
            val size = dimen(R.dimen.touch_target)
            layoutParams = LinearLayout.LayoutParams(size, size)
            setPadding(size / 4, size / 4, size / 4, size / 4)
            setOnClickListener {
                MaterialAlertDialogBuilder(ctx)
                    .setMessage(explain)
                    .setPositiveButton(R.string.action_learn_more, null)
                    .show()
            }
        }
        row.addView(info)
        val divider = View(ctx).apply {
            setBackgroundColor(ContextCompat.getColor(ctx, R.color.outline))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dimen(R.dimen.divider)
            )
        }
        val wrapper = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(row)
            addView(divider)
        }
        return wrapper
    }

    private fun createFieldRow(
        field: TemplateFormCatalog.EditableField,
        isLast: Boolean
    ): FieldRow {
        val ctx = requireContext()
        // 该字段是否被用户碰过；没碰过就不显示「请填写」，避免打开即报错
        var touched = false
        val til = TextInputLayout(ctx).apply {
            hint = field.label
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            isCounterEnabled = true
            counterMaxLength = 40
            endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
            // 触控热区 ≥48dp（规范）：默认高度只有 47.3dp，差一点
            minimumHeight = dimen(R.dimen.touch_target)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dimen(R.dimen.space_3) }
        }
        val edit = TextInputEditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            // 可点节点是输入框本体，它比外框矮（描边标签压掉约 0.7dp）：本体也要 ≥48dp
            minimumHeight = dimen(R.dimen.touch_target)
            imeOptions = if (isLast) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
            maxLines = 3
            filters = arrayOf(InputFilter.LengthFilter(40))
            setText(TemplateFormCatalog.readField(config, config.template, field.key))
            setHint(field.hint)
        }
        til.addView(edit)

        edit.doAfterTextChanged { text ->
            val value = text?.toString().orEmpty()
            config = TemplateFormCatalog.writeFields(
                config, config.template, mapOf(field.key to value)
            )
            // 只有用户真的动过这一项才报错：刚打开面板就满屏红字，会让人以为自己已经做错了
            // （规范 R-10 易用优先，也符合 Material 的错误展示时机）。
            val requiredMissing = field.required && value.isBlank()
            til.error = if (requiredMissing && touched) {
                getString(R.string.picker_required_hint)
            } else {
                null
            }
            emitChange()
        }
        // 失焦时把「未填写」暴露出来，避免用户填完别处才发现漏了必填项
        edit.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                touched = true
                if (field.required && edit.text.isNullOrBlank()) {
                    til.error = getString(R.string.picker_required_hint)
                }
            }
        }
        return FieldRow(field, til, edit)
    }

    private fun emitChange() {
        schedulePreviewUpdate()
        onConfigChanged?.invoke(config)
    }

    // endregion

    // region 样式 Tab

    private fun setupStyleTab() {
        buildStyleCards()
        buildFontChips()

        binding.sliderTransparency.value = (config.transparency * 100f)
            .coerceIn(30f, 100f)
        binding.tvTransparencyValue.text =
            getString(R.string.percent_format, binding.sliderTransparency.value.toInt())
        binding.sliderTransparency.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            config = config.copy(transparency = (value / 100f).coerceIn(0.3f, 1f))
            binding.tvTransparencyValue.text =
                getString(R.string.percent_format, value.toInt())
            emitChange()
        }
        binding.sliderTransparency.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                Haptics.clockTick(binding.root)
            }
        })

        binding.sliderFontScale.value = config.clampedFontScale()
            .coerceIn(0.5f, 3f)
        binding.tvFontScaleValue.text =
            getString(R.string.scale_format, binding.sliderFontScale.value)
        binding.sliderFontScale.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            config = config.copy(fontScale = value)
            binding.tvFontScaleValue.text = getString(R.string.scale_format, value)
            emitChange()
        }

        binding.swShowDate.isChecked = config.showDate
        binding.swShowDate.setOnCheckedChangeListener { view, checked ->
            config = config.copy(showDate = checked)
            Haptics.toggle(view, checked)
            emitChange()
        }
        binding.swGyroscope.isChecked = config.useGyroscope
        binding.swGyroscope.setOnCheckedChangeListener { view, checked ->
            config = config.copy(useGyroscope = checked)
            Haptics.toggle(view, checked)
            emitChange()
        }
    }

    private fun buildStyleCards() {
        val row = binding.styleRow
        row.removeAllViews()
        val styles = TimeStyle.entries
        styles.forEach { style ->
            val item = layoutInflater.inflate(R.layout.item_style_card, row, false)
            val preview = item.findViewById<TextView>(R.id.stylePreview)
            val check = item.findViewById<ImageView>(R.id.styleCheck)
            preview.text = styleLabel(style)
            item.isSelected = style == config.timeStyle
            check.visibility = if (style == config.timeStyle) View.VISIBLE else View.GONE
            item.contentDescription = getString(R.string.style_card_content_desc, preview.text)
            item.setOnClickListener {
                config = config.copy(timeStyle = style)
                rebuildStyleSelection()
                Haptics.clockTick(binding.root)
                emitChange()
            }
            row.addView(item)
        }
    }

    private fun rebuildStyleSelection() {
        val row = binding.styleRow
        for (i in 0 until row.childCount) {
            val item = row.getChildAt(i)
            val style = TimeStyle.entries.getOrNull(i) ?: continue
            val selected = style == config.timeStyle
            item.isSelected = selected
            item.findViewById<ImageView>(R.id.styleCheck).visibility =
                if (selected) View.VISIBLE else View.GONE
        }
    }

    private fun styleLabel(style: TimeStyle): String = when (style) {
        TimeStyle.DEFAULT -> getString(R.string.style_default)
        TimeStyle.DIGITAL_TUBE -> getString(R.string.style_digital_tube)
        TimeStyle.FLIP_CALENDAR -> getString(R.string.style_flip_calendar)
        TimeStyle.RETRO_SLASH -> getString(R.string.style_retro_slash)
    }

    private fun buildFontChips() {
        val ctx = requireContext()
        val row = binding.fontChips
        row.removeAllViews()
        WatermarkFont.entries.forEach { font ->
            val chip = TextView(ctx).apply {
                text = when (font) {
                    WatermarkFont.SYSTEM -> getString(R.string.font_system)
                    WatermarkFont.MONO -> getString(R.string.font_mono)
                    WatermarkFont.SERIF -> getString(R.string.font_serif)
                }
                setTextAppearance(R.style.TextAppearance_WM_Secondary)
                setTextColor(ContextCompat.getColorStateList(ctx, R.color.color_capsule_text))
                background = ContextCompat.getDrawable(ctx, R.drawable.bg_capsule_selector_touch)
                gravity = Gravity.CENTER
                minWidth = dimen(R.dimen.touch_target)
                val h = dimen(R.dimen.touch_target)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, h
                ).apply { marginEnd = dimen(R.dimen.space_2) }
                setPadding(
                    dimen(R.dimen.space_3), 0, dimen(R.dimen.space_3), 0
                )
                isSelected = config.resolvedFontFamily() == font
                setOnClickListener {
                    config = config.copy(fontFamily = font.name)
                    for (i in 0 until row.childCount) {
                        row.getChildAt(i).isSelected = row.getChildAt(i) === this
                    }
                    Haptics.clockTick(binding.root)
                    emitChange()
                }
            }
            if (font == WatermarkFont.MONO) {
                chip.typeface = Typeface.MONOSPACE
            } else if (font == WatermarkFont.SERIF) {
                chip.typeface = Typeface.SERIF
            }
            row.addView(chip)
        }
    }

    // endregion

    // region 位置 Tab

    private fun buildPositionTab() {
        val ctx = requireContext()
        val grid = binding.positionGrid
        grid.removeAllViews()
        val selectedX = config.customX
        val selectedY = config.customY
        for (rowIndex in 0..2) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            for (colIndex in 0..2) {
                val cell = FrameLayout(ctx).apply {
                    background = ContextCompat.getDrawable(ctx, R.drawable.bg_position_cell)
                    isClickable = true
                    isFocusable = true
                    contentDescription = positionDescription(rowIndex, colIndex)
                    layoutParams = LinearLayout.LayoutParams(
                        0, dimen(R.dimen.position_cell), 1f
                    ).apply { setMargins(dimen(R.dimen.space_1), dimen(R.dimen.space_1), dimen(R.dimen.space_1), dimen(R.dimen.space_1)) }
                }
                val dot = View(ctx).apply {
                    background = ContextCompat.getDrawable(ctx, R.drawable.bg_dot)
                    backgroundTintList = ColorStateList.valueOf(
                        ContextCompat.getColor(ctx, R.color.on_primary)
                    )
                    layoutParams = FrameLayout.LayoutParams(
                        dimen(R.dimen.space_2), dimen(R.dimen.space_2)
                    ).apply { gravity = Gravity.CENTER }
                }
                cell.addView(dot)
                dot.visibility = View.INVISIBLE
                val nx = colIndex / 2f
                val ny = rowIndex / 2f
                val isSelected = if (selectedX != null && selectedY != null) {
                    kotlin.math.abs(selectedX - nx) < 0.01f &&
                        kotlin.math.abs(selectedY - ny) < 0.01f
                } else {
                    false
                }
                cell.isSelected = isSelected
                dot.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE
                cell.setOnClickListener {
                    config = config.copy(
                        customX = nx,
                        customY = ny,
                        position = slotOf(rowIndex, colIndex)
                    )
                    updatePositionSelection()
                    Haptics.clockTick(binding.root)
                    emitChange()
                }
                row.addView(cell)
            }
            grid.addView(row)
        }
    }

    private fun updatePositionSelection() {
        val grid = binding.positionGrid
        for (rowIndex in 0 until grid.childCount) {
            val row = grid.getChildAt(rowIndex) as LinearLayout
            for (colIndex in 0 until row.childCount) {
                val cell = row.getChildAt(colIndex) as FrameLayout
                val nx = colIndex / 2f
                val ny = rowIndex / 2f
                val selected = config.customX?.let {
                    kotlin.math.abs(it - nx) < 0.01f && kotlin.math.abs((config.customY ?: -1f) - ny) < 0.01f
                } ?: false
                cell.isSelected = selected
                cell.getChildAt(0).visibility = if (selected) View.VISIBLE else View.INVISIBLE
            }
        }
    }

    private fun positionDescription(row: Int, col: Int): String {
        val vertical = when (row) {
            0 -> "上"
            2 -> "下"
            else -> "中"
        }
        val horizontal = when (col) {
            0 -> "左"
            2 -> "右"
            else -> "中"
        }
        return "水印位置：$vertical$horizontal"
    }

    private fun slotOf(row: Int, col: Int): WatermarkPosition = when {
        row == 0 && col == 0 -> WatermarkPosition.TOP_LEFT
        row == 0 && col == 2 -> WatermarkPosition.TOP_RIGHT
        row == 2 && col == 0 -> WatermarkPosition.BOTTOM_LEFT
        row == 2 && col == 2 -> WatermarkPosition.BOTTOM_RIGHT
        else -> WatermarkPosition.CENTER
    }

    // endregion

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
