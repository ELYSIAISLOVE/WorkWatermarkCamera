package com.watermark.camera.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WatermarkConfigTest {

    @Test
    fun proposalMenuKeepsAllThreeStylesInDesignOrder() {
        assertEquals(
            listOf(
                WatermarkTemplate.PROPERTY_INSPECTION,
                WatermarkTemplate.DUTY,
                WatermarkTemplate.ENGINEERING,
            ),
            WatermarkTemplate.menuEntries().take(3),
        )
        assertEquals(listOf("日常", "现场", "轻量"), WatermarkTemplate.menuEntries().take(3).map { it.displayName })
    }

    @Test
    fun proposalLabelsRoundTripToTemplates() {
        assertSame(WatermarkTemplate.PROPERTY_INSPECTION, WatermarkTemplate.fromDisplayName("日常"))
        assertSame(WatermarkTemplate.DUTY, WatermarkTemplate.fromDisplayName("现场"))
        assertSame(WatermarkTemplate.ENGINEERING, WatermarkTemplate.fromDisplayName("轻量"))
    }
}
