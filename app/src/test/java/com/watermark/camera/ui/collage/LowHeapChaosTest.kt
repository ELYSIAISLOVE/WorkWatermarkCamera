package com.watermark.camera.ui.collage

import com.watermark.camera.data.collage.CollageFrame
import com.watermark.camera.data.collage.CollageHeading
import com.watermark.camera.data.collage.CollageTemplate
import com.watermark.camera.ui.camera.cameraChromeBounds
import com.watermark.camera.ui.camera.cameraFrameBounds
import com.watermark.camera.ui.camera.zoomFaceBounds
import com.watermark.camera.ui.camera.zoomAfterDrag
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class LowHeapChaosTest {
    private val seed = System.getProperty("wm.seed","777").toInt()
    @Test fun burstControlsAndRotateUnderLowHeap() {
        val random=Random(seed)
        var current=1f
        repeat(5_000) { action ->
            current=zoomAfterDrag(current,.65f,12f,random.nextFloat()*1.4f-.7f)
            assertTrue("zoom at action $action", current.isFinite() && current in .65f..12f)
            val w = listOf(280f,320f,360f,412f)[random.nextInt(4)]
            val h = listOf(440f,497f,568f,640f,780f,840f)[random.nextInt(6)]
            val chrome = cameraChromeBounds(w, h, false, 72f, 96f)
            assertEquals(chrome, cameraChromeBounds(h, w, true, 72f, 96f))
            val remaining = h - chrome.toolStrip - chrome.shutterStrip
            val portrait = cameraFrameBounds(w, remaining, false)
            val landscape = cameraFrameBounds(remaining, w, true)
            assertTrue(portrait.width > 0f && portrait.width <= w)
            assertEquals(remaining, portrait.height, .02f)
            assertEquals(portrait.width, landscape.height, .01f)
            assertEquals(portrait.height, landscape.width, .01f)
            assertEquals(zoomFaceBounds(portrait.width, portrait.height), zoomFaceBounds(landscape.height, landscape.width))
        }
    }
    @Test fun repeatedReorderRemoveReplaceAndCrashRecoveryKeepsLastDraft() {
        val random=Random(seed xor 0xD55)
        val pending = (1..10).map { "content://images/$it" }.toMutableList()
        val turns = mutableMapOf<String,Int>()
        var generation=100
        repeat(2_000) { i ->
            when(random.nextInt(5)) {
                0 -> if(pending.size>2) { val removed=pending.removeAt(random.nextInt(pending.size));turns.remove(removed) }
                1 -> if(pending.size<10) pending.add(random.nextInt(pending.size+1),"content://outside/${generation++}")
                2 -> { val pick=random.nextInt(pending.size); pending.add(random.nextInt(pending.size),pending.removeAt(pick)) }
                3 -> { val path=pending.random(random);turns[path]=((turns[path]?:0)+1)%4 }
                else -> { val index=random.nextInt(pending.size);turns.remove(pending[index]);pending[index]="content://replaced/${generation++}" }
            }
            val layout = CollageTemplate.ALL.indexOf(CollageTemplate.VerticalLong)
            val snapshot=CollageDraft(pending.toList(),layout,CollageFrame.entries[i%3],CollageHeading("班次 $i", "项目","备注","2026-12-16"),
                turns.filterValues { it != 0 },(i%25).toFloat(),(i%20).toFloat())
            val reopened=CollageDraft.decode(snapshot.encode())
            assertEquals("restore $i",snapshot,reopened)
            if(i%57==0) {
                assertNull(CollageDraft.decode(snapshot.encode().dropLast(9)))
                assertEquals(snapshot,CollageDraft.decode(snapshot.encode()))
            }
        }
    }
}
