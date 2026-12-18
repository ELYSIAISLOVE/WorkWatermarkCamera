package com.watermark.camera.ui.design.motion

import androidx.activity.BackEventCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WmBackMotionTest {
    @Test fun oldAndroidOrDisabledAnimationsUseNormalBack() {
        assertFalse(supportsWmBackProgress(33, 150))
        assertFalse(supportsWmBackProgress(34, 0))
        assertTrue(supportsWmBackProgress(34, 150))
        assertTrue(supportsWmBackProgress(35, 150))
    }

    @Test fun bothSwipeEdgesTrackTheSamePhysicalProgressWithOppositeSigns() {
        assertEquals(.35f, signedBackProgress(.35f, false), .0001f)
        assertEquals(-.35f, signedBackProgress(.35f, true), .0001f)
        assertEquals(1f, signedBackProgress(1.6f, false), .0001f)
        assertEquals(0f, signedBackProgress(Float.NaN, true), .0001f)
        assertEquals(0f, signedBackProgress(-.1f, false), .0001f)
    }
    @Test fun cancelReturnsFromTheLatestFrameAndNeverCommits() = runBlocking {
        var value = 0f
        var cancelled = false
        var committed = false
        dispatchWmBackProgress(
            flow { emit(back(.6f, true)); throw CancellationException("gesture cancelled") },
            { true }, { value = it }, { cancelled = true }, { committed = true },
        )
        assertEquals(-.6f, value, .0001f)
        assertTrue(cancelled)
        assertFalse(committed)
    }

    @Test fun commitRunsOnceAndDoesNotResumePreviewAfterASelectionGuard() = runBlocking {
        val frames = mutableListOf<Float>()
        var shown = true
        var committed = 0
        dispatchWmBackProgress(
            flow {
                emit(back(.2f))
                shown = false
                emit(back(.45f))
                shown = true
                emit(back(.9f))
            },
            { shown }, { frames.add(it) }, { error("unexpected cancellation") }, { committed++ },
        )
        assertEquals(listOf(.2f, 0f, 0f), frames)
        assertEquals(1, committed)
    }

    @Test fun standardBackStillCommitsWhenNoProgressEventsArrive() = runBlocking {
        var committed = 0
        dispatchWmBackProgress(
            flowOf(), { false }, { error("unexpected frame") },
            { error("unexpected cancellation") }, { committed++ },
        )
        assertEquals(1, committed)
    }

    private fun back(progress: Float, right: Boolean = false) = BackEventCompat(
        0f, 0f, progress, if (right) BackEventCompat.EDGE_RIGHT else BackEventCompat.EDGE_LEFT,
    )

}
