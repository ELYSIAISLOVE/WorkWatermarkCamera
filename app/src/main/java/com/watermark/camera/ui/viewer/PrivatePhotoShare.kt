package com.watermark.camera.ui.viewer

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Generated photos are JPEGs. Keep their compressed pixels exactly as-is, but omit APP metadata
 * carriers (EXIF, XMP, IPTC, vendor chunks), comments, and trailing bytes in the shared copy.
 */
internal fun createLocationPrivateCopy(cacheDir: File, original: File): File {
    val directory = File(cacheDir, "private_photo_share")
    check(directory.isDirectory || directory.mkdirs()) { "无法创建分享目录" }
    val expiry = System.currentTimeMillis() - 86_400_000L
    directory.listFiles()?.filter { it.isFile && it.lastModified() < expiry }?.forEach { it.delete() }
    val copy = File.createTempFile("share-", ".jpg", directory)
    try {
        DataInputStream(original.inputStream().buffered()).use { from ->
            DataOutputStream(copy.outputStream().buffered()).use { to ->
                stripJpegMetadata(from, to)
            }
        }
        return copy
    } catch (e: Exception) {
        copy.delete()
        throw e
    }
}

/** Independent from Android, so the privacy copy's byte-level behavior can be unit tested. */
internal fun stripJpegMetadata(from: DataInputStream, to: DataOutputStream) {
    val soi = from.readUnsignedShort()
    require(soi == 0xffd8) { "分享副本仅支持 JPEG 照片" }
    to.writeShort(soi)
    var nextMarker = readMarker(from)
    while (nextMarker != 0xd9) {
        val marker = nextMarker
        require(marker !in 0xd0..0xd8 && marker != 0x00 && marker != 0x01) { "JPEG 标记无效" }
        val length = from.readUnsignedShort()
        require(length >= 2) { "JPEG 数据不完整" }
        val data = ByteArray(length - 2)
        from.readFully(data)
        // APP0 JFIF defines the color transform; remove other application metadata wholesale.
        if (marker !in 0xe1..0xef && marker != 0xfe) {
            to.writeShort(0xff00 or marker)
            to.writeShort(length)
            to.write(data)
        }
        nextMarker = if (marker == 0xda) copyJpegScan(from, to) else readMarker(from)
    }
    to.writeShort(0xffd9)
}

private fun readMarker(input: DataInputStream): Int {
    require(input.readUnsignedByte() == 0xff) { "JPEG 格式无效" }
    var marker = input.readUnsignedByte()
    while (marker == 0xff) marker = input.readUnsignedByte()
    return marker
}

private fun copyJpegScan(input: DataInputStream, output: DataOutputStream): Int {
    while (true) {
        val first = input.readUnsignedByte()
        if (first != 0xff) {
            output.writeByte(first)
            continue
        }
        var marker = input.readUnsignedByte()
        while (marker == 0xff) marker = input.readUnsignedByte()
        if (marker == 0 || marker in 0xd0..0xd7) {
            output.writeShort(0xff00 or marker)
        } else {
            return marker
        }
    }
}
