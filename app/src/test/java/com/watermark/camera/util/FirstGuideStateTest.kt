package com.watermark.camera.util

import com.watermark.camera.util.FirstGuideState.Entry
import org.junit.Assert.assertEquals
import org.junit.Test

class FirstGuideStateTest {
    @Test fun freshInstallOffersGuideOnceThenDismissReturnsToCamera() {
        val install = FirstGuideState(false, false)
        assertEquals(Entry.PERMISSION_INTRO, install.entry)
        val offered = install.completePermissions(100, 100)
        assertEquals(Entry.GUIDE, offered.entry)
        assertEquals(Entry.GUIDE, FirstGuideState(offered.onboardingSeen, offered.pending).entry)
        val dismissed = offered.dismissGuide()
        assertEquals(Entry.CAMERA, dismissed.entry)
        assertEquals(Entry.CAMERA, dismissed.completePermissions(100, 100).entry)
    }

    @Test fun upgradeOrUnknownInstallDoesNotForceGuide() {
        assertEquals(Entry.CAMERA, FirstGuideState(true, false).completePermissions(100, 100).entry)
        assertEquals(Entry.CAMERA, FirstGuideState(false, false).completePermissions(100, 200).entry)
        assertEquals(Entry.CAMERA, FirstGuideState(false, false).completePermissions(0, 0).entry)
    }
}
