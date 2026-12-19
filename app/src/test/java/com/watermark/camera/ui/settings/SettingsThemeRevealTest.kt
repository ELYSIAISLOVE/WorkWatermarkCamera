package com.watermark.camera.ui.settings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.watermark.camera.util.UiPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SettingsThemeRevealTest {
    @Test fun furthest_corner_defines_radius_in_wide_and_tall_windows() {
        assertEquals(500f, themeCoverRadius(400f, 300f, Offset.Zero), .001f)
        assertEquals(hypot(450f, 160f), themeCoverRadius(520f, 220f, Offset(70f, 60f)), .001f)
        assertEquals(hypot(280f, 720f), themeCoverRadius(330f, 760f, Offset(280f, 720f)), .001f)
    }

    @Test fun origin_is_the_measured_button_center_not_window_center() {
        assertEquals(Offset(60f, 80f), revealLocalAnchor(Offset(70f, 90f), Offset(10f, 10f), IntSize(330, 760)))
        assertEquals(Offset(330f, 0f), revealLocalAnchor(Offset(356f, 0f), Offset(10f, 10f), IntSize(330, 760)))
        assertNull(revealLocalAnchor(Offset.Zero, null, IntSize(330, 760)))
        assertNull(revealLocalAnchor(Offset.Zero, Offset.Zero, IntSize(0, 760)))
    }

    @Test fun explicit_theme_wins_over_rotation_config_night_flips() {
        for (reportedNight in listOf(false, true, false)) {
            assertTrue(UiPrefs.resolveDark(UiPrefs.THEME_DARK, reportedNight))
            assertFalse(UiPrefs.resolveDark(UiPrefs.THEME_LIGHT, reportedNight))
            assertEquals(reportedNight, UiPrefs.resolveDark(UiPrefs.THEME_SYSTEM, reportedNight))
        }
    }
}
