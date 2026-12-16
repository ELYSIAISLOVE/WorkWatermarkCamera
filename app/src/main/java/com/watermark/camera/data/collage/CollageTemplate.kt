package com.watermark.camera.data.collage

import androidx.annotation.IntRange

/**
 * Collage layout templates supported by the engine.
 *
 * Templates:
 * - [GRID_2]: 2 photos, horizontal split (1x2)
 * - [GRID_4]: 4 photos, 2x2 grid
 * - [GRID_9]: 9 photos, 3x3 grid
 * - [VERTICAL_LONG]: Vertical scroll strip (2-10 photos), bottom report bar
 *
 * @property maxPhotos Maximum number of photos this template supports.
 * @property displayName Human-readable name for UI.
 */
sealed class CollageTemplate(
    @IntRange(from = 2, to = 27) val maxPhotos: Int,
    val displayName: String
) {

    /**
     * 2-photo horizontal layout.
     * ┌─────┬─────┐
     * │  1  │  2  │
     * └─────┴─────┘
     */
    data object Grid2 : CollageTemplate(2, "双图并排")

    /**
     * 4-photo 2x2 grid layout.
     * ┌─────┬─────┐
     * │  1  │  2  │
     * ├─────┼─────┤
     * │  3  │  4  │
     * └─────┴─────┘
     */
    data object Grid4 : CollageTemplate(4, "四宫格")

    /**
     * Three fixed columns, continuing to nine rows when needed.
     * ┌─────┬─────┬─────┐
     * │  1  │  2  │  3  │
     * ├─────┼─────┼─────┤
     * │  4  │  5  │  6  │
     * ├─────┼─────┼─────┤
     * │  7  │  8  │  9  │
     * └─────┴─────┴─────┘
     */
    data object Grid9 : CollageTemplate(27, "九宫格")

    /**
     * Vertical long strip layout.
     * Photos are stacked vertically with a report bar at the bottom.
     * Supports 2-10 photos.
     * ┌─────┐
     * │  1  │
     * ├─────┤
     * │  2  │
     * ├─────┤
     * │ ... │
     * ├─────┤
     * │报告栏│
     * └─────┘
     */
    data object VerticalLong : CollageTemplate(10, "竖向长图")

    data object Dense : CollageTemplate(10, "智能密排")

    companion object {
        const val MAX_PHOTOS = 27
        /**
         * All available templates for UI display.
         *
         * 注意：必须经 [TemplateRegistry] 间接取值，不能在本类 `<clinit>` 里直接
         * `listOf(Grid2, Grid4, …)`。若运行时最先被触碰的是某个子类（拼图页默认模板即
         * [Grid4]），该子类的初始化会先触发本类 `<clinit>`；此时同线程读取该子类
         * `INSTANCE` 仍是 null，列表里就会混进 null，后续点击该模板即闪退。
         */
        val ALL: List<CollageTemplate> get() = TemplateRegistry.ALL

        /**
         * Get template by ordinal index.
         */
        fun fromIndex(index: Int): CollageTemplate = ALL.getOrElse(index) { Grid2 }
    }
}

/**
 * Holds the template list outside [CollageTemplate]'s own static initializer so that
 * class-initialization order cannot corrupt it (see [CollageTemplate.ALL]).
 */
private object TemplateRegistry {
    val ALL: List<CollageTemplate> = listOf(
        CollageTemplate.Grid2,
        CollageTemplate.Grid4,
        CollageTemplate.Grid9,
        CollageTemplate.VerticalLong,
        CollageTemplate.Dense,
    )
}
