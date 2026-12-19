package com.watermark.camera.data.location

import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.math.*

/** Android and the OSM extracts use WGS84 here. This label is never location evidence. */
internal data class OfflinePoiPoint(val lat: Double, val lon: Double, val name: String)
internal data class PoiCell(val y: Int, val x: Int) {
    val id: String get() = "${y}_${x}"
    fun accepts(lat: Double, lon: Double) =
        lat in (y / 10.0 - .00401)..((y + 1) / 10.0 + .00401) &&
            lon in (x / 10.0 - .00401)..((x + 1) / 10.0 + .00401)
}
internal object OfflinePoi {
    const val MAX_MATCH_AGE_MS = 25_000L
    const val ZIP_LIMIT = 4 * 1024 * 1024
    const val INDEX_LIMIT = 2 * 1024 * 1024
    private const val RAW_LIMIT = 8 * 1024 * 1024
    private const val MAX_ROWS = 20_000
    private val hex = Regex("[0-9a-f]{64}")
    private val cellId = Regex("-?[0-9]{1,4}_-?[0-9]{1,4}")

    data class Entry(val size: Int, val sha256: String)

    fun cell(lat: Double, lon: Double): PoiCell? {
        if (lat !in -89.999999..89.999999 || lon !in -180.0..179.999999) return null
        return PoiCell(floor(lat * 10.0).toInt(), floor(lon * 10.0).toInt())
    }

    fun index(bytes: ByteArray): Map<String, Entry> =
        reader(bytes).use { reader ->
            require(reader.readLine() == "WMC_POI_INDEX_V1")
            buildMap {
                reader.lineSequence().forEach { row ->
                    val v = row.split('\t')
                    require(v.size == 3 && cellId.matches(v[0]) && hex.matches(v[2]))
                    val n = v[1].toInt()
                    require(n in 1..ZIP_LIMIT && put(v[0], Entry(n, v[2])) == null)
                }
            }
        }

    fun decode(bytes: ByteArray, expected: Entry, cell: PoiCell): List<OfflinePoiPoint> {
        require(bytes.size == expected.size && bytes.size <= ZIP_LIMIT)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        require(hash == expected.sha256)
        val raw = GZIPInputStream(ByteArrayInputStream(bytes)).use { readBounded(it, RAW_LIMIT) }
        return reader(raw).use { rows ->
            require(rows.readLine() == "WMC_POI_V1\t${cell.id}")
            buildList {
                rows.lineSequence().forEach { row ->
                    require(size < MAX_ROWS)
                    val v = row.split('\t')
                    require(v.size == 3 && v[2].length in 1..160 && v[2].isNotBlank())
                    val lat = v[0].toDouble()
                    val lon = v[1].toDouble()
                    require(lat in -90.0..90.0 && lon in -180.0..180.0 && cell.accepts(lat, lon))
                    require(v[2].none { it.isISOControl() || it.category == CharCategory.FORMAT })
                    add(OfflinePoiPoint(lat, lon, v[2]))
                }
            }
        }
    }

    fun readBounded(input: InputStream, max: Int, checkTime: () -> Unit = {}): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            checkTime()
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > max) throw IOException("POI payload exceeds limit")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun reader(bytes: ByteArray): BufferedReader =
        ByteArrayInputStream(bytes).bufferedReader(Charsets.UTF_8)

    fun select(lat: Double, lon: Double, accuracy: Float?, fixAgeMs: Long?, pois: List<OfflinePoiPoint>): String? {
        if (cell(lat, lon) == null || accuracy == null || accuracy !in 1f..12f ||
            fixAgeMs == null || fixAgeMs !in 0L..MAX_MATCH_AGE_MS) return null
        var nearest: OfflinePoiPoint? = null
        var closest = Double.POSITIVE_INFINITY
        var second = Double.POSITIVE_INFINITY
        for (p in pois) {
            val dist = distance(lat, lon, p.lat, p.lon)
            if (dist < closest) {
                second = closest
                closest = dist
                nearest = p
            } else if (dist < second) second = dist
        }
        // Conservative for storefronts, and certainly no automatic guess inside a crowded mall.
        if (closest > 22.0 || second - closest < 18.0 + 2 * accuracy) return null
        return nearest?.name
    }

    private fun distance(lat: Double, lon: Double, otherLat: Double, otherLon: Double): Double {
        val dLat = (otherLat - lat) * PI / 180.0
        val dLon = (otherLon - lon) * PI / 180.0
        val s = sin(dLat / 2).pow(2) +
            cos(lat * PI / 180.0) * cos(otherLat * PI / 180.0) * sin(dLon / 2).pow(2)
        return 12_742_000.0 * asin(sqrt(s.coerceIn(0.0, 1.0)))
    }
}
