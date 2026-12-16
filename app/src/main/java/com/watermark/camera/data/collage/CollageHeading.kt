package com.watermark.camera.data.collage

enum class CollageFrame(val label: String) {
    PLAIN("纯拼图"),
    DAILY("简洁日报"),
    FORMAL("正式汇报"),
    PAPER_CHECKLIST("纸质巡检表"),
    BLUE_DOCUMENT("蓝头文件"),
    SPIRAL_NOTEBOOK("上翻弹簧记事本");

    internal val isPaperStyle: Boolean get() = when (this) {
        PAPER_CHECKLIST, BLUE_DOCUMENT, SPIRAL_NOTEBOOK -> true
        else -> false
    }
}
data class CollageHeading(val title: String = "", val project: String = "", val note: String = "", val date: String = "")
