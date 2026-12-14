package com.watermark.camera.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import com.watermark.camera.ui.design.tokens.WmSpace
import kotlinx.coroutines.delay

private const val UNDO_WINDOW_MS = 10_000L

/** Only commit after the full undo window. Leaving the screen keeps the original. */
@Composable
fun rememberDeleteRequest(): DeleteRequest = remember { DeleteRequest() }

class DeleteRequest {
    var count by mutableStateOf(0)
        private set
    fun start(size: Int) { count = size }
    fun cancel() { count = 0 }
}

@Composable
fun DeleteFeedback(
    request: DeleteRequest,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (request.count == 0) return
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { request.cancel() }
    BackHandler { request.cancel() }
    fun commit() {
        if (request.count > 0) {
            request.cancel()
            onDelete()
        }
    }
    if (request.count > 1) {
        AlertDialog(
            onDismissRequest = request::cancel,
            title = { Text("删除 ${request.count} 张照片？") },
            text = { Text("这些照片也会从系统相册删除，删除后无法恢复。") },
            confirmButton = { TextButton(onClick = { commit() }) { Text("删除") } },
            dismissButton = { TextButton(onClick = request::cancel) { Text("保留") } },
        )
    } else {
        val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
            UNDO_WINDOW_MS, containsText = true, containsControls = true,
        ) ?: UNDO_WINDOW_MS
        LaunchedEffect(request, timeout) {
            delay(timeout)
            commit()
        }
        Snackbar(
            modifier = modifier.padding(WmSpace.x4).semantics { liveRegion = LiveRegionMode.Polite },
            action = { TextButton(onClick = request::cancel) { Text("撤销") } },
        ) { Text("即将从应用和系统相册删除这张照片") }
    }
}
