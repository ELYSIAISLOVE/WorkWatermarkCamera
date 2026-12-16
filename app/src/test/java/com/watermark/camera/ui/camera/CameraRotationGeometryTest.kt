package com.watermark.camera.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraRotationGeometryTest {
    @Test fun unchangedOrientationKeepsLabelsUpright() {
        for (i in 0..3) assertEquals(0f, cameraLabelStartAngle(i, i))
    }

    @Test fun usesShortestSignedTurnIncludingAcrossDisplayWrap() {
        for (i in 0..3) {
            assertEquals(-90f, cameraLabelStartAngle(i, (i + 1) % 4))
            assertEquals(90f, cameraLabelStartAngle(i, (i + 3) % 4))
            assertEquals(-180f, cameraLabelStartAngle(i, (i + 2) % 4))
        }
    }

    @Test fun labelTurnsConvergeInAtMostHalfRevolution() {
        for (from in 0..3) for (to in 0..3) {
            val angle = cameraLabelStartAngle(from, to)
            assertTrue(angle in -180f..180f)
            assertEquals(0, ((angle.toInt() + 90 * (to - from)) % 360))
        }
    }
}
