package com.watermark.camera.data.collage

import com.watermark.camera.data.material.ScenarioStock

enum class CollageFrame(val label: String) {
    PLAIN("纯拼图"),
    DAILY("简洁日报"),
    FORMAL("正式汇报"),
    PAPER_CHECKLIST("纸质巡检表"),
    BLUE_DOCUMENT("蓝头文件"),
    SPIRAL_NOTEBOOK("上翻弹簧记事本"),
    SCENE_PROPERTY(ScenarioStock.PROPERTY.label),
    SCENE_INSPECTION(ScenarioStock.INSPECTION.label),
    SCENE_ENGINEERING(ScenarioStock.ENGINEERING.label),
    SCENE_CHECK_IN(ScenarioStock.CHECK_IN.label),
    SCENE_EVIDENCE(ScenarioStock.EVIDENCE.label);

    internal val scenarioStock: ScenarioStock? get() = when (this) {
        SCENE_PROPERTY -> ScenarioStock.PROPERTY
        SCENE_INSPECTION -> ScenarioStock.INSPECTION
        SCENE_ENGINEERING -> ScenarioStock.ENGINEERING
        SCENE_CHECK_IN -> ScenarioStock.CHECK_IN
        SCENE_EVIDENCE -> ScenarioStock.EVIDENCE
        else -> null
    }

    internal val isPaperStyle: Boolean get() = when (this) {
        PAPER_CHECKLIST, BLUE_DOCUMENT, SPIRAL_NOTEBOOK,
        SCENE_PROPERTY, SCENE_INSPECTION, SCENE_ENGINEERING, SCENE_CHECK_IN, SCENE_EVIDENCE -> true
        else -> false
    }
}
data class CollageHeading(val title: String = "", val project: String = "", val note: String = "", val date: String = "")
