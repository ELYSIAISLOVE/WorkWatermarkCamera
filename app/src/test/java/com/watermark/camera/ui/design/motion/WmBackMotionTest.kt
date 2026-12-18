package com.watermark.camera.ui.design.motion

import org.junit.Assert.assertEquals
import org.junit.Test

class WmBackMotionTest {
    @Test fun bothSwipeEdgesTrackTheSamePhysicalProgressWithOppositeSigns() {
        assertEquals(.35f, signedBackProgress(.35f, false), .0001f)
        assertEquals(-.35f, signedBackProgress(.35f, true), .0001f)
        assertEquals(1f, signedBackProgress(1.6f, false), .0001f)
        assertEquals(0f, signedBackProgress(Float.NaN, true), .0001f)
        assertEquals(0f, signedBackProgress(-.1f, false), .0001f)
    }
}
