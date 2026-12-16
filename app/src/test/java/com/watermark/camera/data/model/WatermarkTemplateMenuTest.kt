package com.watermark.camera.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class WatermarkTemplateMenuTest {
    @Test
    fun newTemplatesAppendToExistingMenu() {
        assertEquals(
            listOf("日常", "现场", "轻量", "信息条", "工单标签"),
            WatermarkTemplate.menuEntries().map { it.displayName },
        )
        assertEquals(WatermarkTemplate.INFO_STRIP, WatermarkTemplate.fromDisplayName("信息条"))
        assertEquals(WatermarkTemplate.WORK_ORDER, WatermarkTemplate.fromDisplayName("工单标签"))
        assertEquals(WatermarkTemplate.WORK_REPORT, WatermarkTemplate.valueOf("WORK_REPORT"))
    }
}
