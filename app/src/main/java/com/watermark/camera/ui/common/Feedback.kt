package com.watermark.camera.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.a11y.WmAnnouncer
import com.watermark.camera.ui.design.tokens.WmRadius
import com.watermark.camera.ui.design.tokens.WmSpace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 反馈承载位（docs/16 §3.6 / B-15）。
 *
 * 旧实现的问题：成功只有 Toast、保存队列只有计数没有视图、错误弹对话框。
 * 这里统一为"页面内 Snackbar + 同文案读屏播报"，并支持"撤销"动作（删除 10 秒内可撤回）。
 * 视觉与听觉共用一条文案，避免两套说法。
 */
@Stable
class FeedbackState internal constructor(
    private val scope: CoroutineScope,
    private val announcer: WmAnnouncer,
    internal val hostState: SnackbarHostState,
) {
    private var job: Job? = null

    fun show(
        message: String,
        actionLabel: String? = null,
        long: Boolean = false,
        onAction: (() -> Unit)? = null,
    ) {
        if (message.isBlank()) return
        announcer.announce(message)
        job?.cancel()
        job = scope.launch {
            val result = hostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                withDismissAction = actionLabel == null,
                duration = if (long || actionLabel != null) {
                    SnackbarDuration.Long
                } else {
                    SnackbarDuration.Short
                },
            )
            if (result == SnackbarResult.ActionPerformed) {
                onAction?.invoke()
            }
        }
    }

    /** 可撤销操作：删除照片后 10 秒内可撤回（对应 integers.delete_undo_seconds）。 */
    fun undoable(message: String, undoLabel: String = "撤销", onUndo: () -> Unit) {
        show(message = message, actionLabel = undoLabel, long = true, onAction = onUndo)
    }

    fun error(message: String, retryLabel: String? = null, onRetry: (() -> Unit)? = null) {
        show(message = message, actionLabel = retryLabel, long = true, onAction = onRetry)
    }

    fun dismiss() {
        job?.cancel()
        hostState.currentSnackbarData?.dismiss()
    }
}

@Composable
fun rememberFeedbackState(): FeedbackState {
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    val announcer = WmTheme.announcer
    return remember(scope, host, announcer) { FeedbackState(scope, announcer, host) }
}

/**
 * Snackbar 承载组件：放在 Scaffold 的 snackbarHost 槽位。
 * 用 surfaceRaised 而非反色，保证明暗主题下都清晰且不抢主色。
 */
@Composable
fun FeedbackHost(state: FeedbackState, modifier: Modifier = Modifier) {
    val colors = WmTheme.colors
    SnackbarHost(
        hostState = state.hostState,
        modifier = modifier.padding(WmSpace.x4),
    ) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(WmRadius.medium),
            containerColor = colors.surfaceRaised,
            contentColor = colors.onSurface,
            actionColor = colors.primaryText,
            dismissActionContentColor = colors.onSurfaceVariant,
        )
    }
}
