package com.watermark.camera.ui.watermark

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.watermark.camera.R
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.databinding.ItemTemplateCardBinding
import com.watermark.camera.databinding.SheetAllTemplatesBinding
import com.watermark.camera.util.dimenPx

/**
 * 全部模板（规范 §5.6）：
 * 网格展示真实渲染的缩略图；手机 2 列，平板 3–4 列；点选后关闭并把模板条滚动到该模板。
 */
class AllTemplatesSheet : BottomSheetDialogFragment() {

    companion object {
        fun newInstance(selected: WatermarkTemplate): AllTemplatesSheet =
            AllTemplatesSheet().apply {
                arguments = Bundle().apply { putString(ARG_SELECTED, selected.name) }
            }

        private const val ARG_SELECTED = "selected_template"
    }

    var onTemplateSelected: ((WatermarkTemplate) -> Unit)? = null

    private var _binding: SheetAllTemplatesBinding? = null
    private val binding get() = _binding!!

    private var selected: WatermarkTemplate = WatermarkTemplate.GENERAL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.Theme_WM_BottomSheetDialog)
        val name = arguments?.getString(ARG_SELECTED) ?: WatermarkTemplate.GENERAL.name
        selected = WatermarkTemplate.entries.firstOrNull { it.name == name }
            ?: WatermarkTemplate.GENERAL
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetAllTemplatesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnCloseTemplates.setOnClickListener { dismiss() }
        val columns = computeColumns()
        binding.templateGrid.layoutManager = GridLayoutManager(requireContext(), columns)
        binding.templateGrid.adapter = TemplateAdapter(WatermarkTemplate.menuEntries(), selected) { template ->
            onTemplateSelected?.invoke(template)
            dismiss()
        }
    }

    private fun computeColumns(): Int {
        val widthDp = resources.configuration.screenWidthDp
        val target = 180
        return (widthDp / target).coerceIn(2, 4)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class TemplateAdapter(
        private val templates: List<WatermarkTemplate>,
        private val selected: WatermarkTemplate,
        private val onClick: (WatermarkTemplate) -> Unit
    ) : RecyclerView.Adapter<TemplateAdapter.Holder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val binding = ItemTemplateCardBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return Holder(binding)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(templates[position], templates[position] == selected, onClick)
        }

        override fun getItemCount(): Int = templates.size

        class Holder(private val binding: ItemTemplateCardBinding) :
            RecyclerView.ViewHolder(binding.root) {

            fun bind(template: WatermarkTemplate, isSelected: Boolean, onClick: (WatermarkTemplate) -> Unit) {
                val context = binding.root.context
                binding.templateCardName.text = template.displayName
                binding.templateCardPreview.previewPlaceholders = true
                binding.templateCardPreview.config = WatermarkConfig(template = template)
                binding.templateCardPreview.locationText =
                    context.getString(R.string.watermark_preview_location)
                binding.templateCardPreview.timeBadge = context.getString(R.string.time_badge_trusted)
                binding.templateCardPreview.contentDescription =
                    context.getString(R.string.watermark_preview_desc) + " " + template.displayName
                binding.templateCardCheck.visibility = if (isSelected) View.VISIBLE else View.GONE
                binding.templateCardRoot.isSelected = isSelected
                binding.root.setOnClickListener { onClick(template) }
            }
        }
    }
}