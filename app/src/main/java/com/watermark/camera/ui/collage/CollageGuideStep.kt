package com.watermark.camera.ui.collage

import com.watermark.camera.ui.guide.Coachmark

internal const val COLLAGE_GUIDE_SEEN = "collage_guide_seen_v1"

internal enum class CollageGuideStep(
    override val target: String,
    override val title: String,
    override val tip: String,
) : Coachmark {
    ADD("添加", "添加照片", "从相册选至少两张照片。以后点「添加」还可以补图。引导中点亮框只会进入下一步。"),
    EDIT("编辑提示", "选中与排序", "长按一张照片再松手，顶部会出现替换、旋转和移除。长按后直接拖动可以换顺序。"),
    STYLE("样式", "换版式与表头", "选好照片后点「样式」，可换照片排法、表头和外框。有表头的样式还能填标题和备注。"),
    SAVE("保存拼图", "保存与继续", "点「保存拼图」才会生成成片。没做完就返回，下次打开可继续草稿。");

    override val progressLabel: String get() = "拼图上手 · ${ordinal + 1}/${entries.size}"
    override val isLast: Boolean get() = ordinal == entries.lastIndex
}
