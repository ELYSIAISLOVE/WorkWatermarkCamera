package com.watermark.camera.data.collage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Guards [CollageTemplate.ALL] against class-initialization order bugs.
 *
 * 回归背景：UI 默认模板是 [CollageTemplate.Grid4]。若 ALL 在本类 `<clinit>` 里直接读取子类
 * INSTANCE，先触碰 Grid4 的线程会读到仍为 null 的 INSTANCE，使 ALL 混入 null，点击该模板闪退。
 * 故本测试刻意“先触碰子类，再读列表”。
 */
class CollageTemplateTest {

    @Test
    fun subclassFirstTouchKeepsAllIntact() {
        // 1) 复刻运行时顺序：先触碰子类（拼图页默认模板），再读 ALL
        val firstTouch = CollageTemplate.Grid4
        assertEquals(4, firstTouch.maxPhotos)

        // 2) 列表必须保留原四种布局的编号，且顺序与 UI 一致
        val all = CollageTemplate.ALL
        assertEquals(5, all.size)
        assertSame(CollageTemplate.Grid2, all[0])
        assertSame(CollageTemplate.Grid4, all[1])
        assertSame(CollageTemplate.Grid9, all[2])
        assertSame(CollageTemplate.VerticalLong, all[3])
        assertSame(CollageTemplate.Dense, all[4])
        assertEquals(27, CollageTemplate.Grid9.maxPhotos)
        assertEquals(
            listOf("双图并排", "四宫格", "九宫格", "竖向长图", "智能密排"),
            all.map { it.displayName }
        )
    }

    @Test
    fun fromIndexFallsBackToGrid2() {
        assertSame(CollageTemplate.Grid4, CollageTemplate.fromIndex(1))
        assertSame(CollageTemplate.Grid2, CollageTemplate.fromIndex(-1))
        assertSame(CollageTemplate.Grid2, CollageTemplate.fromIndex(99))
    }
}
