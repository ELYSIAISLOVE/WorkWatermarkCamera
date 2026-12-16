package com.watermark.camera.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatermarkTemplateMenuTest {
    @Test fun onlyTheTenApprovedDesignsAreSelectable() {
        val menu = WatermarkTemplate.menuEntries()
        assertEquals(listOf("A2", "A3", "A4", "A5", "A6", "B1", "B2", "B3", "B4", "B5"), menu.map { it.designAsset })
        menu.forEach { assertEquals(it, WatermarkTemplate.fromDisplayName(it.displayName)) }
        assertEquals(WatermarkTemplate.A2_GRADIENT, WatermarkTemplate.default())
    }

    @Test fun oldSettingsResolveToNewDesignsWithoutDroppingTheirTemplateIds() {
        val menu = WatermarkTemplate.menuEntries()
        WatermarkTemplate.entries.forEach { assertTrue(it.activeDesign() in menu) }
        assertEquals(WatermarkTemplate.B1_DATE_TAB, WatermarkTemplate.valueOf("DUTY").activeDesign())
        assertEquals(WatermarkTemplate.A3_PAPER, WatermarkTemplate.valueOf("WORK_ORDER").activeDesign())
    }
}
