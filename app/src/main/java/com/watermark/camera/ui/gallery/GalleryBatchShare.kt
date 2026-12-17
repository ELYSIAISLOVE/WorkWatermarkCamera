package com.watermark.camera.ui.gallery

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.watermark.camera.ui.common.PhotoLocator
import com.watermark.camera.ui.viewer.createLocationPrivateCopy
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal const val MAX_BATCH_SHARE = 27

/** One streamed JPEG at a time; on failure do not send a partial batch or originals instead. */
internal suspend fun shareGallerySelection(context: Context, items: List<GalleryItem>, privateCopies: Boolean) {
    require(items.size in 1..MAX_BATCH_SHARE)
    val copies = ArrayList<File>()
    try {
        val uris = withContext(Dispatchers.IO) {
            val jobContext = coroutineContext
            buildList<Uri> {
                items.forEach { item ->
                    jobContext.ensureActive()
                    val indexed = Uri.parse(item.uri)
                    if (indexed.scheme == "content") {
                        context.contentResolver.openAssetFileDescriptor(indexed, "r")?.use { }
                            ?: error("找不到照片")
                        if (!privateCopies) {
                            add(indexed)
                            return@forEach
                        }
                    }
                    val file = File(PhotoLocator.resolve(context, item.uri, item.filePath) ?: error("找不到照片"))
                    val outgoing = if (privateCopies) createLocationPrivateCopy(context.cacheDir, file)
                        .also { copies.add(it) } else file.takeIf(File::isFile) ?: error("找不到照片")
                    add(FileProvider.getUriForFile(context, context.packageName + ".fileprovider", outgoing))
                }
            }
        }
        val sharing = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            clipData = ClipData.newUri(context.contentResolver, "照片", uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sharing, "分享照片"))
    } catch (error: Exception) {
        withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { copies.forEach { it.delete() } }
        throw error
    }
}
