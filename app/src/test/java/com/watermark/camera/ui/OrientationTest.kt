package com.watermark.camera.ui

import android.content.pm.ActivityInfo
import com.watermark.camera.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Test

class OrientationTest {
    @Test
    fun galleryViewerAndCollageStayPortrait() {
        for (route in listOf(Routes.GALLERY, Routes.VIEWER, Routes.COLLAGE)) {
            assertEquals(route, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientationForRoute(route))
        }
    }

    @Test
    fun returningToCameraRestoresFullSensorRotation() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientationForRoute(Routes.GALLERY))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, orientationForRoute(Routes.CAMERA))
    }

    @Test
    fun otherRoutesKeepTheManifestDefault() {
        for (route in listOf(Routes.ONBOARDING, Routes.SETTINGS, "unknown-route", null)) {
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, orientationForRoute(route))
        }
    }
}
