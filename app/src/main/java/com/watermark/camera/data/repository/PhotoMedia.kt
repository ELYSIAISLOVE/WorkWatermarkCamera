package com.watermark.camera.data.repository

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** 只读核对系统媒体库。回收站、权限变化和离线卷都不应触发 Room 删除。调用方使用 IO。 */
class PhotoMedia @Inject constructor(@ApplicationContext private val context: Context) {
    private fun collection(uri: Uri): Uri? {
        val id = uri.lastPathSegment?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        val volume = uri.pathSegments.firstOrNull() ?: return null
        if (volume != "external" && volume != "external_primary" && !volume.matches(Regex("[a-fA-F0-9-]+"))) return null
        val images = MediaStore.Images.Media.getContentUri(volume)
        return images.takeIf { ContentUris.withAppendedId(it, id) == uri }
    }

    fun visible(uris: List<String>): List<String> {
        val visible = mutableSetOf<String>()
        val groups = mutableMapOf<Uri, MutableList<Long>>()
        for (value in uris) {
            val uri = Uri.parse(value)
            val images = collection(uri)
            if (images != null) groups.getOrPut(images) { mutableListOf() }.add(ContentUris.parseId(uri))
            else if (uri.scheme == "file" && uri.path?.let { File(it).isFile } == true) visible.add(value)
        }
        groups.forEach { (images, ids) -> collectVisible(images, ids, visible) }
        return uris.filter { it in visible }
    }

    private fun collectVisible(images: Uri, ids: List<Long>, visible: MutableSet<String>) {
        val key = MediaStore.Images.Media._ID
        for (chunk in ids.chunked(400)) {
            // 按集合查，避免单项 URI 默认包含已移入回收站的记录。
            val where = "$key IN (${chunk.joinToString { "?" }})" +
                if (Build.VERSION.SDK_INT >= 30) " AND ${MediaStore.MediaColumns.IS_TRASHED}=0" else ""
            val cursor = context.contentResolver.query(
                images, arrayOf(key), where, chunk.map { it.toString() }.toTypedArray(), null,
            ) ?: error("媒体库暂时不可用")
            cursor.use {
                while (it.moveToNext()) visible.add(ContentUris.withAppendedId(images, it.getLong(0)).toString())
            }
        }
    }
}
