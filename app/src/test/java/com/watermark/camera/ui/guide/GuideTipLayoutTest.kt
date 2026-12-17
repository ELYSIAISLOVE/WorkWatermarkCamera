package com.watermark.camera.ui.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideTipLayoutTest {
    @Test fun portraitUsesSpaceOppositeHighlight() {
        assertEquals(GuideTipSide.Above, guideTipLayout(328f, 720f, GuideArea(118f, 620f, 200f, 704f)).side)
        assertEquals(GuideTipSide.Below, guideTipLayout(328f, 720f, GuideArea(118f, 3f, 200f, 87f)).side)
    }

    @Test fun landscapeFavorsClearSideAndRespectsInsets() {
        val left = guideTipLayout(740f, 300f, GuideArea(638f, 100f, 702f, 164f))
        val right = guideTipLayout(740f, 300f, GuideArea(25f, 100f, 89f, 164f))
        assertEquals(GuideTipSide.Left, left.side)
        assertEquals(GuideTipSide.Right, right.side)
        assertTrue(left.width <= 628f && right.width <= 641f)
        assertEquals(300f, left.height, 0f)
    }

    @Test fun tinySplitScreenRemainsBoundedEvenIfTargetHasNoClearLane() {
        val tip = guideTipLayout(150f, 118f, GuideArea(30f, 37f, 100f, 85f))
        assertTrue(tip.width in 0f..150f)
        assertTrue(tip.height in 64f..118f)
        assertEquals(80f, guideTipLayout(175f, 80f, null).height, 0f)
    }
}
