package com.watermark.camera.ui.gallery

import com.watermark.camera.data.collage.CollageTemplate

internal sealed interface GalleryCollageSelection {
    data class Ready(val uris: List<String>) : GalleryCollageSelection
    data class Blocked(val message: String) : GalleryCollageSelection
}

internal fun galleryCollageSelection(
    selectedUris: Set<String>,
    visibleUris: Set<String>,
): GalleryCollageSelection {
    // Keep selection order and refuse the whole handoff instead of silently dropping originals.
    val ordered = selectedUris.filter { it in visibleUris }
    return when {
        ordered.size != selectedUris.size ->
            GalleryCollageSelection.Blocked("有选中的照片无法读取，请重新选择")
        ordered.size > CollageTemplate.MAX_PHOTOS ->
            GalleryCollageSelection.Blocked("最多支持 ${CollageTemplate.MAX_PHOTOS} 张，请减少选图数量")
        ordered.size < 2 ->
            GalleryCollageSelection.Blocked("请至少选择 2 张照片")
        else -> GalleryCollageSelection.Ready(ordered)
    }
}
