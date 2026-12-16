package com.watermark.camera.ui.viewer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class PrivatePhotoShareTest {
    @Test
    fun removesExifXmpIptcAndCommentsWithoutChangingImageScan() {
        val soi = bytes(0xff, 0xd8)
        val jfif = bytes(0xff, 0xe0, 0, 3, 'J'.code)
        val exif = bytes(0xff, 0xe1, 0, 3, 'G'.code)
        val xmp = bytes(0xff, 0xe1, 0, 3, 'X'.code)
        val iptc = bytes(0xff, 0xed, 0, 3, 'I'.code)
        val comment = bytes(0xff, 0xfe, 0, 3, 'L'.code)
        val scan = bytes(0xff, 0xda, 0, 3, 1, 54, 0xff, 0, 22, 0xff, 0xd2, 31)
        val eoi = bytes(0xff, 0xd9)
        val input = soi + jfif + exif + xmp + iptc + scan + comment + scan + eoi + bytes(42)
        assertArrayEquals(soi + jfif + scan + scan + eoi, strip(input))
    }

    @Test(expected = EOFException::class)
    fun truncatedJpegIsNotAccepted() {
        strip(bytes(0xff, 0xd8, 0xff, 0xda, 0, 2, 1))
    }

    private fun strip(bytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        DataInputStream(ByteArrayInputStream(bytes)).use { source ->
            DataOutputStream(output).use { sink -> stripJpegMetadata(source, sink) }
        }
        return output.toByteArray()
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
