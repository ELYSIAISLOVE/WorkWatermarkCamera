package com.watermark.camera.ui.camera

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.watermark.camera.R
import com.watermark.camera.data.model.WatermarkTemplate

/**
 * 模板条（规范 §4.10）：
 * 最左编辑图标 → 7 个模板芯片 → 最右「更多」。
 * 选中主色填充 + 白字；未选中次级表面 + 主文字；必填项为空时右上角红点。
 * 横屏同样使用横向芯片条（摆在取景区正下方），不再切换为竖向窄列：
 * 竖向列在 56dp 宽的栏里会把芯片文字压成 16dp 宽、并把其余芯片挤出可视区。
 */
class CameraTemplateStripAdapter(
    private val onEdit: () -> Unit,
    private val onSelect: (WatermarkTemplate) -> Unit,
    private val onMore: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_EDIT = 0
        private const val TYPE_TEMPLATE = 1
        private const val TYPE_MORE = 2
    }

    private val templates: List<WatermarkTemplate> = WatermarkTemplate.menuEntries()
    private var selected: WatermarkTemplate = WatermarkTemplate.default()
    private var requiredMissing: Set<String> = emptySet()

    fun setSelected(template: WatermarkTemplate) {
        val oldIndex = templates.indexOf(selected)
        val newIndex = templates.indexOf(template)
        selected = template
        if (oldIndex >= 0) notifyItemChanged(oldIndex + 1)
        if (newIndex >= 0) notifyItemChanged(newIndex + 1)
    }

    fun setRequiredMissing(set: Set<String>) {
        requiredMissing = set
        notifyItemRangeChanged(1, templates.size)
    }

    fun positionOf(template: WatermarkTemplate): Int =
        templates.indexOf(template).let { if (it >= 0) it + 1 else RecyclerView.NO_POSITION }

    override fun getItemViewType(position: Int): Int = when (position) {
        0 -> TYPE_EDIT
        itemCount - 1 -> TYPE_MORE
        else -> TYPE_TEMPLATE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_EDIT -> EditHolder(inflater.inflate(R.layout.item_template_edit, parent, false))
            TYPE_MORE -> MoreHolder(inflater.inflate(R.layout.item_template_more, parent, false))
            else -> TemplateHolder(inflater.inflate(R.layout.item_camera_template, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is EditHolder -> holder.bind(onEdit)
            is MoreHolder -> holder.bind(onMore)
            is TemplateHolder -> {
                val template = templates[position - 1]
                holder.bind(
                    template = template,
                    isSelected = template == selected,
                    missing = requiredMissing.contains(template.name),
                    onSelect = onSelect
                )
            }
        }
    }

    override fun getItemCount(): Int = templates.size + 2

    private class EditHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val button: ImageButton = view.findViewById(R.id.btnEditWatermark)
        fun bind(onEdit: () -> Unit) {
            button.setOnClickListener { onEdit() }
        }
    }

    private class MoreHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val chip: TextView = view.findViewById(R.id.templateMore)
        fun bind(onMore: () -> Unit) {
            chip.setOnClickListener { onMore() }
        }
    }

    private class TemplateHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val chip: TextView = view.findViewById(R.id.templateChip)
        private val dot: View = view.findViewById(R.id.templateRequiredDot)

        fun bind(
            template: WatermarkTemplate,
            isSelected: Boolean,
            missing: Boolean,
            onSelect: (WatermarkTemplate) -> Unit
        ) {
            val ctx = itemView.context
            chip.text = template.displayName
            chip.isSelected = isSelected
            chip.contentDescription = template.displayName +
                if (missing) "，" + ctx.getString(R.string.template_required_dot) else ""
            dot.visibility = if (missing) View.VISIBLE else View.GONE
            chip.setOnClickListener { onSelect(template) }
        }
    }
}
