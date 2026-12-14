package com.watermark.camera.ui.collage

import java.util.concurrent.atomic.AtomicReference

/**
 * 相册 → 拼图的进程内交接位。
 *
 * 选中项体积小（最多 9 个 uri 字符串），不写数据库也不塞进路由参数，
 * 避免 Navigation 的 URL 编码问题；取走后立即清空，防止重复进入时带旧数据。
 */
object CollageHandoff {

    private val store = AtomicReference<List<String>>(emptyList())

    fun put(uris: List<String>) {
        store.set(uris.toList())
    }

    fun peek(): List<String> = store.get()

    fun take(): List<String> = store.getAndSet(emptyList())

    fun clear() {
        store.set(emptyList())
    }
}
