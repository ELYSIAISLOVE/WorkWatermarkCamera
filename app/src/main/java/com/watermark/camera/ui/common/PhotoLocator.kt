package com.watermark.camera.ui.common

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.watermark.camera.util.Logger
import java.io.File
import java.security.MessageDigest

/**
 * 把「库里存的 uri」翻译成「解码器能读的文件路径」。
 *
 * 保存管线只把 content:// 写进 photos 表，filePath 列始终为空；而缩略图、查看器
 * 与拼图引擎都只认文件路径。这里统一翻译一次：先认入库的 filePath，再查 MediaStore
 * 的 _data 列，最后兜底把字节复制进应用缓存目录。只读操作，不写任何业务表。
 */
object PhotoLocator {

    private const val TAG = "PhotoLocator"
    private const val CACHE_DIR = "photo-cache"

    /** 返回可直接交给 BitmapFactory 的绝对路径；解析不出来返回 null。 */
    fun resolve(context: Context, uriOrPath: String, storedPath: String? = null): String? {
        storedPath?.takeIf { it.isNotBlank() && File(it).exists() }?.let { return it }
        val value = uriOrPath.trim()
        if (value.isEmpty()) return null
        val parsed = runCatching { Uri.parse(value) }.getOrNull() ?: return null
        when (parsed.scheme) {
            null -> return value.takeIf { File(it).exists() }
            "file" -> return parsed.path?.takeIf { File(it).exists() }
            "content" -> Unit
            else -> return null
        }
        mediaStorePath(context, parsed)?.let { return it }
        return copyToCache(context, parsed)
    }

    private fun mediaStorePath(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (index < 0) return@use null
                cursor.getString(index)?.takeIf { it.isNotBlank() && File(it).exists() }
            }
        }.onFailure { Logger.w(TAG, "MediaStore 查询失败: ${it.message}") }.getOrNull()

    private fun copyToCache(context: Context, uri: Uri): String? =
        runCatching {
            val dir = File(context.cacheDir, CACHE_DIR)
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, digest(uri.toString()) + ".jpg")
            if (!target.exists() || target.length() == 0L) {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: return null
            }
            target.takeIf { it.length() > 0L }?.absolutePath
        }.onFailure { Logger.w(TAG, "复制到缓存失败: ${it.message}") }.getOrNull()

    /** 取媒体库里的显示名；取不到时退回 uri 尾段。 */
    fun displayName(context: Context, uriOrPath: String): String {
        val fallback = uriOrPath.substringAfterLast('/').ifEmpty { "照片" }
        val parsed = runCatching { Uri.parse(uriOrPath) }.getOrNull() ?: return fallback
        if (parsed.scheme != "content") return java.io.File(uriOrPath).name.ifEmpty { fallback }
        return runCatching {
            context.contentResolver.query(
                parsed,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use fallback
                val index = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                if (index < 0) return@use fallback
                cursor.getString(index)?.takeIf { it.isNotBlank() } ?: fallback
            } ?: fallback
        }.getOrDefault(fallback)
    }

    private fun digest(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }.take(16)
    }
}
