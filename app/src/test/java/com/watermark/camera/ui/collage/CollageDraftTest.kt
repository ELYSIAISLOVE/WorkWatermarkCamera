package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageTemplate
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

    @Test fun gridOf27AndAddedPaperStylesSurviveRestartWithSelection() {
        val paths = List(27) { "content://images/$it" }
        val gridIndex = CollageTemplate.ALL.indexOf(CollageTemplate.Grid9)
        for (frame in listOf(CollageFrame.PAPER_CHECKLIST, CollageFrame.BLUE_DOCUMENT, CollageFrame.SPIRAL_NOTEBOOK)) {
            val draft = CollageDraft(paths, gridIndex, frame, CollageHeading("巡检", date = "2026-12-17"),
                mapOf(paths.last() to 1), 2f, 0f, paths.last())
            assertEquals(draft, CollageDraft.decode(draft.encode()))
            assertNull(CollageDraft.decode(draft.copy(photos = paths + "photo-28").encode()))
        }
        val older = CollageDraft.decode("""{"photos":["a","b"],"template":2,"frame":"FORMAL"}""")!!
        assertEquals(CollageFrame.FORMAL, older.frame)
        assertEquals(CollageTemplate.Grid9, CollageTemplate.fromIndex(older.template))
        assertNull(older.selectedPath)
    }

    @Test fun malformedDraftIsNotTreatedAsAnEmptyDraft() {
        assertNull(CollageDraft.decode("""{"photos":["a","a"]}"""))
        assertNull(CollageDraft.decode("not-json"))
    }
}
