package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import org.junit.Assert.*
import org.junit.Test

class CollageWorkspaceFlowTest {
    @Test fun dragFromLastToFirstShiftsPhotosAndBackToLastRestoresOrder() {
        val photos = listOf("A", "B", "C", "D")
        val reordered = moveCollagePhoto(photos, "D", "A")
        assertEquals(listOf("D", "A", "B", "C"), reordered)
        assertEquals(photos, moveCollagePhoto(reordered, "D", "C"))
    }

    @Test fun dragOnStaleIdentityAndSameSlotNeverReordersOtherPhotos() {
        val photos = listOf("alpha", "beta", "gamma")
        assertSame(photos, moveCollagePhoto(photos, "removed", "gamma"))
        assertSame(photos, moveCollagePhoto(photos, "alpha", "replaced"))
        assertSame(photos, moveCollagePhoto(photos, "alpha", "alpha"))
    }

    @Test fun replacingSelectedPhotoKeepsItsSlotAndSelectionButNotOldRotation() {
        val original = CollageUiState(photoPaths = listOf("a", "old", "c"), selectedPath = "old",
            turns = mapOf("old" to 1, "c" to 3))
        val replaced = original.replacePhoto("old", "new")
        assertEquals(listOf("a", "new", "c"), replaced.photoPaths)
        assertEquals("new", replaced.selectedPath)
        assertEquals(mapOf("c" to 3), replaced.turns)
        assertSame(original, original.replacePhoto("old", "c"))
        assertSame(original, original.replacePhoto("removed", "new"))
    }

    @Test fun draftRetainsNewDragOrderAndRotationFollowsIdentityNotSlot() {
        val source = listOf("portrait", "missing-placeholder", "landscape")
        val reordered = moveCollagePhoto(source, "landscape", "portrait")
        val heading = CollageHeading("巡检", "东区", "整改后", "2026-12-16")
        val draft = CollageDraft(reordered, 2, CollageFrame.FORMAL, heading,
            mapOf("landscape" to 1), 4f, 6f)
        assertEquals(draft, CollageDraft.decode(draft.encode()))
        assertEquals("missing-placeholder", CollageDraft.decode(draft.encode())?.photos?.last())
    }
}
