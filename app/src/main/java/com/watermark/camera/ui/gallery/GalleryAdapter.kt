package com.watermark.camera.ui.gallery

import android.view.LayoutInflater
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.watermark.camera.R
import com.watermark.camera.databinding.ItemGalleryHeaderBinding
import com.watermark.camera.databinding.ItemPhotoGridBinding
import com.watermark.camera.util.Motion
import com.watermark.camera.util.dimenPx
import com.watermark.camera.util.formatDateTimeCn

/**
 * 相册网格适配器（规范 §6.2 / §6.3）：
 * 日期分组头占满一行；照片正方形，8dp 圆角；多选时 0.92 缩放 + 左上角对勾。
 */
class GalleryAdapter(
    private val onPhotoClick: (String) -> Unit,
    private val onPhotoLongPress: (String) -> Unit
) : ListAdapter<GalleryItem, RecyclerView.ViewHolder>(DiffCallback()) {

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_PHOTO = 1
        private const val PAYLOAD_SELECTION = "selection"
        private const val PAYLOAD_SIZE = "size"
    }

    var cellSizePx: Int = 0
        set(value) {
            if (field == value) return
            field = value
            notifyItemRangeChanged(0, itemCount, PAYLOAD_SIZE)
        }

    private var multiSelect = false

    fun spanSizeLookup(spanCount: Int) = object : GridLayoutManager.SpanSizeLookup() {
        override fun getSpanSize(position: Int): Int =
            if (getItemViewType(position) == TYPE_HEADER) spanCount else 1
    }

    fun setMultiSelect(enabled: Boolean) {
        if (multiSelect == enabled) return
        multiSelect = enabled
        notifyItemRangeChanged(0, itemCount, PAYLOAD_SELECTION)
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is GalleryItem.Header -> TYPE_HEADER
        is GalleryItem.Photo -> TYPE_PHOTO
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(ItemGalleryHeaderBinding.inflate(inflater, parent, false))
        } else {
            PhotoHolder(ItemPhotoGridBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is GalleryItem.Header -> (holder as HeaderHolder).bind(item)
            is GalleryItem.Photo -> (holder as PhotoHolder).bind(item, multiSelect, cellSizePx)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        if (holder is PhotoHolder) {
            val item = getItem(position) as? GalleryItem.Photo ?: return
            if (payloads.contains(PAYLOAD_SIZE)) holder.applyCellSize(cellSizePx)
            if (payloads.contains(PAYLOAD_SELECTION)) holder.applySelection(item, multiSelect)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is PhotoHolder) holder.release()
        super.onViewRecycled(holder)
    }

    private class HeaderHolder(
        private val binding: ItemGalleryHeaderBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: GalleryItem.Header) {
            binding.tvDateHeader.text = item.label
        }
    }

    private inner class PhotoHolder(
        private val binding: ItemPhotoGridBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var boundUri: String? = null
        private val radius = binding.root.context.dimenPx(R.dimen.gallery_corner_radius).toFloat()

        init {
            binding.ivPhoto.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            binding.ivPhoto.clipToOutline = true
            val gap = binding.root.context.dimenPx(R.dimen.gallery_gap) / 2
            binding.root.setPadding(gap, gap, gap, gap)
        }

        fun bind(item: GalleryItem.Photo, multiSelect: Boolean, cellSize: Int) {
            val uri = item.entity.uri
            boundUri = uri
            binding.ivPhoto.setImageDrawable(null)
            applyCellSize(cellSize)
            applySelection(item, multiSelect)

            // 无障碍：网格里的每一格都必须能被读出来（规范 A-0x），
            // 否则 TalkBack 只能报“图片”，用户无法区分照片。
            binding.root.contentDescription = formatDateTimeCn(item.entity.timestamp)

            ThumbnailLoader.load(binding.root.context, uri) { bitmap ->
                if (boundUri == uri) binding.ivPhoto.setImageBitmap(bitmap)
            }

            binding.root.setOnClickListener { onPhotoClick(uri) }
            binding.root.setOnLongClickListener {
                onPhotoLongPress(uri)
                true
            }
        }

        fun applyCellSize(cellSize: Int) {
            if (cellSize <= 0) return
            val lp = binding.root.layoutParams
            if (lp.height != cellSize) {
                lp.height = cellSize
                binding.root.layoutParams = lp
            }
        }

        fun applySelection(item: GalleryItem.Photo, multiSelect: Boolean) {
            val selected = multiSelect && item.selected
            val context = binding.root.context
            val duration = Motion.duration(context, R.integer.motion_short)
            binding.root.animate().cancel()
            binding.root.animate().scaleX(if (selected) 0.92f else 1f)
                .scaleY(if (selected) 0.92f else 1f)
                .setDuration(duration)
                .start()
            binding.ivCheck.visibility = if (selected) View.VISIBLE else View.GONE
            binding.selectionScrim.visibility = if (selected) View.VISIBLE else View.GONE
        }

        fun release() {
            boundUri?.let { ThumbnailLoader.cancel(it) }
            boundUri = null
            binding.ivPhoto.setImageDrawable(null)
        }
    }

    private class DiffCallback : DiffUtil.ItemCallback<GalleryItem>() {
        override fun areItemsTheSame(oldItem: GalleryItem, newItem: GalleryItem): Boolean = when {
            oldItem is GalleryItem.Header && newItem is GalleryItem.Header ->
                oldItem.key == newItem.key
            oldItem is GalleryItem.Photo && newItem is GalleryItem.Photo ->
                oldItem.entity.uri == newItem.entity.uri
            else -> false
        }

        override fun areContentsTheSame(oldItem: GalleryItem, newItem: GalleryItem): Boolean =
            oldItem == newItem
    }
}
