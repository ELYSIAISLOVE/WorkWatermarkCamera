package com.watermark.camera.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WatermarkConfigTest {

    @Test
    fun selectedMenuKeepsArtboardOrder() {
        assertEquals(
            listOf(
                WatermarkTemplate.A2_GRADIENT,
                WatermarkTemplate.A3_PAPER,
                WatermarkTemplate.A4_DOCUMENT,
            ),
            WatermarkTemplate.menuEntries().take(3),
        )
        assertEquals(listOf("蓝绿渐变", "纸质工单", "蓝边标签"), WatermarkTemplate.menuEntries().take(3).map { it.displayName })
    }

    @Test
    fun proposalLabelsRoundTripToTemplates() {
        assertSame(WatermarkTemplate.PROPERTY_INSPECTION, WatermarkTemplate.fromDisplayName("日常"))
        assertSame(WatermarkTemplate.DUTY, WatermarkTemplate.fromDisplayName("现场"))
        assertSame(WatermarkTemplate.ENGINEERING, WatermarkTemplate.fromDisplayName("轻量"))
    }
}
