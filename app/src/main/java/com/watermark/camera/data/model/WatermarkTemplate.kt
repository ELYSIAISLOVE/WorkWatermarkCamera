package com.watermark.camera.data.model

import androidx.annotation.ColorInt
import com.watermark.camera.data.material.ScenarioStock

/**
 * 水印模板 —— 对齐设计稿表单卡片样式。
 * GENERAL = 通用/自定义场景。
 */
enum class WatermarkTemplate(
    val displayName: String,
    @ColorInt val backgroundColor: Int,
    @ColorInt val textColor: Int,
    val description: String,
    val designAsset: String = "",
    /** 页脚标语 */
    val footerSlogan: String = "",
    /** 表头主色（含页脚） */
    @ColorInt val headerColor: Int = 0
) {
    PROPERTY_INSPECTION(
        "日常", 0xFF2A6B4F.toInt(), 0xFFFFFFFF.toInt(),
        "大时间 · 清晰记录",
        footerSlogan = "规范巡检 · 保障安全",
        headerColor = 0xFF2A6B4F.toInt()
    ),
    DUTY(
        "现场", 0xFF1B5EA8.toInt(), 0xFFFFFFFF.toInt(),
        "深色卡片 · 现场记录",
        footerSlogan = "忠于职守 · 保障安全",
        headerColor = 0xFF1B5EA8.toInt()
    ),
    ENGINEERING(
        "轻量", 0xFFD97A2B.toInt(), 0xFFFFFFFF.toInt(),
        "大日期 · 轻量留白",
        footerSlogan = "精益求精 · 匠心工程",
        headerColor = 0xFFD97A2B.toInt()
    ),
    ATTENDANCE(
        "考勤水印", 0xFF1A8A9A.toInt(), 0xFFFFFFFF.toInt(),
        "准时考勤 · 诚信自律",
        footerSlogan = "准时考勤 · 诚信自律",
        headerColor = 0xFF1A8A9A.toInt()
    ),
    EVIDENCE(
        "取证水印", 0xFF5C3D9A.toInt(), 0xFFFFFFFF.toInt(),
        "真实取证 · 有据可查",
        footerSlogan = "真实取证 · 有据可查",
        headerColor = 0xFF5C3D9A.toInt()
    ),
    GENERAL(
        "通用水印", 0xFF4A5568.toInt(), 0xFFFFFFFF.toInt(),
        "真实记录 · 规范留存",
        footerSlogan = "真实记录 · 规范留存",
        headerColor = 0xFF4A5568.toInt()
    ),
    /** 兼容旧配置，菜单不再展示 */
    WORK_REPORT(
        "工作汇报", 0xFF7A4B2C.toInt(), 0xFFFFFFFF.toInt(),
        "工作汇报记录",
        footerSlogan = "真实记录 · 规范留存",
        headerColor = 0xFF7A4B2C.toInt()
    ),
    INFO_STRIP("信息条", 0xFF13211F.toInt(), 0xFFFFFFFF.toInt(), "时间与地点并排"),
    WORK_ORDER("工单标签", 0xFF152A32.toInt(), 0xFFFFFFFF.toInt(), "项目标题优先"),
    A2_GRADIENT("蓝绿渐变", 0xFF243F89.toInt(), -1, "时间和地点", "A2"),
    A3_PAPER("纸质工单", 0xFFF1E8D6.toInt(), 0xFF242322.toInt(), "米色票据", "A3"),
    A4_DOCUMENT("蓝边标签", 0xFFF5F7FB.toInt(), 0xFF142544.toInt(), "蓝色文件签", "A4"),
    A5_MINIMAL("极简落款", 0xFF18242B.toInt(), -1, "白字和细线", "A5"),
    A6_LOCATION("绿色定位", 0xFF204D3D.toInt(), -1, "地点优先", "A6"),
    B1_DATE_TAB("橙色日期签", 0xFF142237.toInt(), -1, "日期在卡片上方", "B1"),
    B2_INDUSTRIAL("黄黑工业", 0xFF263238.toInt(), -1, "醒目时间块", "B2"),
    B3_FADE("紫红渐隐", 0xFFA32B61.toInt(), -1, "尾部渐隐", "B3"),
    B4_WHITE_PIN("白底定位", 0xFFF4F7FC.toInt(), 0xFF142642.toInt(), "亮底深字", "B4"),
    B5_DIGITAL("复古数字钟", 0xFF362415.toInt(), 0xFFFFDA99.toInt(), "琥珀色七段钟", "B5"),
    SCENE_PROPERTY(ScenarioStock.PROPERTY),
    SCENE_INSPECTION(ScenarioStock.INSPECTION),
    SCENE_ENGINEERING(ScenarioStock.ENGINEERING),
    SCENE_CHECK_IN(ScenarioStock.CHECK_IN),
    SCENE_EVIDENCE(ScenarioStock.EVIDENCE);

    private constructor(stock: ScenarioStock) : this(
        stock.label, stock.paper, stock.ink, stock.description, "SC_${stock.name}",
        headerColor = stock.accent,
    )

    internal val scenarioStock: ScenarioStock? get() = when (this) {
        SCENE_PROPERTY -> ScenarioStock.PROPERTY
        SCENE_INSPECTION -> ScenarioStock.INSPECTION
        SCENE_ENGINEERING -> ScenarioStock.ENGINEERING
        SCENE_CHECK_IN -> ScenarioStock.CHECK_IN
        SCENE_EVIDENCE -> ScenarioStock.EVIDENCE
        else -> null
    }

    /**
     * 选单 / 预览 / 成片统一标题。
     * 通用模板优先用户 customTitle，否则「通用水印」。
     */
    fun cardTitle(customTitle: String = ""): String = when (this) {
        GENERAL -> customTitle.trim().ifEmpty { "通用水印" }
        PROPERTY_INSPECTION -> "日常"
        DUTY -> "现场"
        ENGINEERING -> "轻量"
        ATTENDANCE -> "考勤水印"
        EVIDENCE -> "取证水印"
        WORK_REPORT -> "工作汇报"
        else -> displayName
    }

    /** Retain old storage identifiers but never offer or render the old designs. */
    fun activeDesign(): WatermarkTemplate = when (this) {
        ENGINEERING -> A5_MINIMAL
        DUTY, EVIDENCE -> B1_DATE_TAB
        ATTENDANCE -> A6_LOCATION
        WORK_ORDER, WORK_REPORT -> A3_PAPER
        GENERAL, PROPERTY_INSPECTION, INFO_STRIP -> A2_GRADIENT
        else -> this
    }

    fun resolvedHeaderColor(): Int = if (headerColor != 0) headerColor else backgroundColor

    companion object {
        fun fromDisplayName(name: String): WatermarkTemplate =
            entries.find { it.displayName == name || it.cardTitle() == name } ?: GENERAL

        fun default(): WatermarkTemplate = A2_GRADIENT

        fun menuEntries(): List<WatermarkTemplate> = listOf(
            A2_GRADIENT, A3_PAPER, A4_DOCUMENT, A5_MINIMAL, A6_LOCATION,
            B1_DATE_TAB, B2_INDUSTRIAL, B3_FADE, B4_WHITE_PIN, B5_DIGITAL,
            SCENE_PROPERTY, SCENE_INSPECTION, SCENE_ENGINEERING, SCENE_CHECK_IN, SCENE_EVIDENCE
        )
    }
}

enum class WatermarkTheme(
    val displayName: String,
    @ColorInt val backgroundColor: Int,
    @ColorInt val textColor: Int
) {
    DEEP_BLUE_GLASS("深蓝毛玻璃", 0xFF2B6AFF.toInt(), 0xFFFFFFFF.toInt()),
    DEEP_GRAY_GLASS("深灰毛玻璃", 0xFF595959.toInt(), 0xFFFFFFFF.toInt()),
    WHITE_GLASS("纯白毛玻璃", 0xFFFFFFFF.toInt(), 0xFF000000.toInt()),
    TRANSPARENT_BLACK("透明黑", 0x00000000, 0xFFFFFFFF.toInt())
}

/**
 * Time digit styles — design assets reserved for future graphic rendering.
 */
enum class TimeStyle(
    val displayName: String,
    val designAsset: String
) {
    DEFAULT("默认", "design/time_styles/time_default.svg"),
    DIGITAL_TUBE("七段数码管", "design/time_styles/time_digital_tube.svg"),
    FLIP_CALENDAR("翻页日历", "design/time_styles/time_flip_calendar.svg"),
    RETRO_SLASH("汉字样式", "design/time_styles/time_retro_slash.svg");

    companion object {
        fun default(): TimeStyle = DEFAULT
        fun fromName(name: String): TimeStyle =
            entries.find { it.name == name || it.displayName == name } ?: DEFAULT
    }
}
