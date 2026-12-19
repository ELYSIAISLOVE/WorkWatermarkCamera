package com.watermark.camera.data.location

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

class OfflinePoiTest {
    private val lat = 22.951
    private val lon = 113.937
    private val cell = OfflinePoi.cell(lat, lon)!!
    private val nearby = OfflinePoiPoint(lat + .000055, lon, "测试便利店")
    private val remote = OfflinePoiPoint(lat + .001, lon, "其他店")

    @Test fun selectsOnlyDistinctCloseMatch() {
        assertEquals("测试便利店", OfflinePoi.select(lat, lon, 5f, 500, listOf(remote, nearby)))
        assertNull(OfflinePoi.select(lat, lon, 5f, 500, listOf(remote)))
        assertNull(OfflinePoi.select(lat, lon, 5f, 500, listOf(nearby, nearby.copy(lat = lat + .00013, name = "隔壁店"))))
    }

    @Test fun staleCoarseOrInvalidFixCannotLabel() {
        for (accuracy in listOf(null, 0f, 13f, Float.NaN))
            assertNull(OfflinePoi.select(lat, lon, accuracy, 100, listOf(nearby)))
        for (age in listOf(null, -1L, 25_001L))
            assertNull(OfflinePoi.select(lat, lon, 5f, age, listOf(nearby)))
        assertNull(OfflinePoi.select(Double.NaN, lon, 5f, 100, listOf(nearby)))
    }

    @Test fun regionSelectionHandlesMovementAndNegativeCoordinates() {
        assertEquals("229_1139", cell.id)
        assertEquals("229_1140", OfflinePoi.cell(lat, 114.001)?.id)
        assertEquals("-1_-1", OfflinePoi.cell(-.01, -.01)?.id)
        assertNull(OfflinePoi.cell(91.0, 113.0))
    }

    @Test fun validCellAndBorderPaddingParse() {
        val bytes = gzip("WMC_POI_V1\t${cell.id}\n22.899\t113.937\t邻边店\n")
        val entry = entry(bytes)
        val idx = OfflinePoi.index("WMC_POI_INDEX_V1\n${cell.id}\t${entry.size}\t${entry.sha256}\n".toByteArray())
        assertEquals("邻边店", OfflinePoi.decode(bytes, idx.getValue(cell.id), cell).single().name)
    }

    @Test fun damagedWrongCellAndOutOfCellAreRejected() {
        val good = gzip("WMC_POI_V1\t${cell.id}\n$lat\t$lon\t测试地点\n")
        val corrupt = good.copyOf().also { it[it.lastIndex] = 0x7f }
        assertThrows(IllegalArgumentException::class.java) { OfflinePoi.decode(corrupt, entry(good), cell) }
        for (text in listOf("WMC_POI_V1\t1_1\n", "WMC_POI_V1\t${cell.id}\n30.00\t110.00\t错区\n")) {
            val bytes = gzip(text)
            assertThrows(IllegalArgumentException::class.java) { OfflinePoi.decode(bytes, entry(bytes), cell) }
        }
    }
    @Test fun indexRejectsTraversalOversizeAndRepeat() {
        val h = "a".repeat(64)
        for (body in listOf("../../x\t3\t$h", "${cell.id}\t9999999\t$h",
            "${cell.id}\t3\t$h\n${cell.id}\t3\t$h")) {
            assertThrows(IllegalArgumentException::class.java) {
                OfflinePoi.index("WMC_POI_INDEX_V1\n$body\n".toByteArray())
            }
        }
    }
    @Test fun boundedReaderRejectsOversize() {
        assertThrows(java.io.IOException::class.java) {
            OfflinePoi.readBounded(ByteArray(513).inputStream(), 512)
        }
    }
    private fun gzip(text: String) = ByteArrayOutputStream().also {
        GZIPOutputStream(it).use { stream -> stream.write(text.toByteArray()) }
    }.toByteArray()
    private fun entry(bytes: ByteArray) = OfflinePoi.Entry(bytes.size,
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
}
