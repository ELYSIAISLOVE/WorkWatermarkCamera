package com.watermark.camera.ui.design.a11y

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

/**
 * 无障碍（docs/16 §3.3 / B-16、B-17）。
 *
 * 旧实现全项目 0 命中 announceForAccessibility / liveRegion / 自定义动作，
 * 这里把这些能力做成 Modifier，页面层只用语义化地"声明"。
 */

/** 读屏按标题粒度跳读。 */
fun Modifier.wmHeading(): Modifier = this.semantics { heading() }

/** 开关、选中之类的附加状态（"已开启"/"已选中 3 张"）。 */
fun Modifier.wmState(text: String?): Modifier =
    if (text.isNullOrBlank()) this else this.semantics { stateDescription = text }

/** 确定性进度：读屏播报"已完成 45%，正在保存"。 */
fun Modifier.wmProgress(value: Float, label: String? = null): Modifier = this.semantics {
    progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
    if (!label.isNullOrBlank()) contentDescription = label
}

/** 礼貌级实时区域：内容变化时自动播报，用于保存状态、错误提示。 */
fun Modifier.wmLiveRegion(text: String?): Modifier = this.semantics {
    liveRegion = LiveRegionMode.Polite
    if (!text.isNullOrBlank()) contentDescription = text
}

/** 附加无障碍动作（"移到左下角"等），不占视觉空间。 */
fun Modifier.wmAction(label: String, action: () -> Boolean): Modifier = this.semantics {
    customActions = customActions + CustomAccessibilityAction(label) { action() }
}

/** 纯装饰元素（渐变、网格线、光晕）对读屏隐藏。 */
fun Modifier.wmDecorative(): Modifier = this.clearAndSetSemantics { }

/**
 * 主动播报器：用于"已保存""已删除 3 张"这类没有焦点变化的瞬时反馈。
 * 视觉通道走 Snackbar，听觉通道走这里，二者文案一致（B-16）。
 */
class WmAnnouncer(private val view: View) {
    fun announce(message: String) {
        if (message.isBlank()) return
        view.announceForAccessibility(message)
    }
}

@Composable
fun rememberWmAnnouncer(): WmAnnouncer {
    val view = LocalView.current
    return remember(view) { WmAnnouncer(view) }
}
