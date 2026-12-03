package com.watermark.camera.util

import android.view.View
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding

/**
 * 底部工具条：既要保持固定的内容高度，又要避开系统栏。
 *
 * 如果只在固定高度上加 `padding(bottom = inset)`，内容区会被 inset 直接吃掉
 * （实测系统栏 48dp 时按钮只剩 8dp，等于不可点）。正确做法是把 inset 叠加到高度上：
 * 外层高度 = 设计高度 + inset，padding 仍取 inset，内容区就还是设计高度。
 *
 * 该函数对同一 baseHeightPx 多次调用是幂等的，可以安全地放在 insets 回调里。
 */
fun View.applyBottomInset(baseHeightPx: Int, insetBottom: Int) {
    updateLayoutParams { height = baseHeightPx + insetBottom }
    updatePadding(bottom = insetBottom)
}
