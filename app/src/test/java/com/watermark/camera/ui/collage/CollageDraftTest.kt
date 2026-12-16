package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CollageDraftTest {
    @Test fun restoresOrderFrameHeadingRotationAndSpacing() {
        val a = "content://media/external/images/media/6"
        val b = "content://documents/some id"
        val draft = CollageDraft(listOf(b, a), 0, CollageFrame.FORMAL,
            CollageHeading("整改前后", "东区", "情况说明", "2026-12-16"), mapOf(b to 3), 5f, 8f)
        assertEquals(draft, CollageDraft.decode(draft.encode()))
    }

    @Test fun malformedDraftIsNotTreatedAsAnEmptyDraft() {
        assertNull(CollageDraft.decode("""{"photos":["a","a"]}"""))
        assertNull(CollageDraft.decode("not-json"))
    }
}
