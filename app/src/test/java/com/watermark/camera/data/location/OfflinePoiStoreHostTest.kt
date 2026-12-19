package com.watermark.camera.data.location

import android.os.SystemClock
import com.watermark.camera.domain.repository.LocationData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
class OfflinePoiStoreHostTest {
    @Test fun actualBundledShopMatchesOfflineButMoveAndCoarseFixDoNotReuseIt() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val entries = OfflinePoi.index(context.assets.open("offline-poi/index.tsv").use {
            OfflinePoi.readBounded(it, OfflinePoi.INDEX_LIMIT)
        })
        assertTrue(entries.size >= 40)
        val verified = entries.entries.asSequence().mapNotNull { (key, entry) ->
            val parts = key.split('_')
            val cell = PoiCell(parts[0].toInt(), parts[1].toInt())
            val points = OfflinePoi.decode(context.assets.open("offline-poi/$key.poi").use {
                OfflinePoi.readBounded(it, entry.size)
            }, entry, cell)
            points.firstOrNull {
                OfflinePoi.cell(it.lat, it.lon) == cell &&
                    OfflinePoi.select(it.lat, it.lon, 5f, 0L, points) == it.name
            }
        }.first()
        val store = OfflinePoiStore(context)
        val age = SystemClock.elapsedRealtimeNanos()
        val fix = LocationData(verified.lat, verified.lon, accuracy = 5f, provider = "gps",
            timestamp = 0, elapsedRealtimeNanos = age)
        assertEquals(verified.name, store.find(fix, download = false))
        assertNull(store.find(fix.copy(latitude = 46.0, longitude = 3.0), download = false))
        assertNull(store.find(fix.copy(accuracy = 80f), download = true))
        assertEquals(verified.name, store.find(fix, download = false))
    }
    @Test fun twoCellsDownloadOnceAndPersistAcrossRestart() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        java.io.File(context.filesDir, "offline-poi").deleteRecursively()
        val files = linkedMapOf<String, ByteArray>()
        val catalog = StringBuilder("WMC_POI_INDEX_V1\n")
        for ((lat, lon, label) in listOf(Triple(46.05, 3.05, "第一片区"), Triple(46.15, 3.05, "第二片区"))) {
            val cell = OfflinePoi.cell(lat, lon)!!
            val bytes = java.io.ByteArrayOutputStream().also { out ->
                java.util.zip.GZIPOutputStream(out).use {
                    it.write("WMC_POI_V1\t${cell.id}\n$lat\t$lon\t$label\n".toByteArray())
                }
            }.toByteArray()
            files["${cell.id}.tsv.gz"] = bytes
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
            catalog.append("${cell.id}\t${bytes.size}\t$digest\n")
        }
        files["index.tsv"] = catalog.toString().toByteArray()
        val requests = mutableListOf<String>()
        var nonMetered = false
        val transport = object : OfflinePoiStore.Transport {
            override fun canDownload() = nonMetered
            override fun fetch(name: String, max: Int) = files.getValue(name).also { requests.add(name) }
        }
        val store = OfflinePoiStore(context, "https://example.org/offline-poi-test", transport)
        val ago = SystemClock.elapsedRealtimeNanos()
        val fix = LocationData(46.05, 3.05, accuracy = 5f, provider = "gps",
            timestamp = 0, elapsedRealtimeNanos = ago)
        assertNull(store.find(fix, download = true))
        assertTrue(requests.isEmpty())
        nonMetered = true
        assertEquals("第一片区", store.find(fix, download = true))
        assertEquals("第一片区", store.find(fix, download = true))
        assertEquals("第二片区", store.find(fix.copy(latitude = 46.15), download = true))
        assertEquals(listOf("index.tsv", "460_30.tsv.gz", "461_30.tsv.gz"), requests)
        nonMetered = false
        val reopened = OfflinePoiStore(context, "https://example.org/offline-poi-test", transport)
        assertEquals("第一片区", reopened.find(fix, download = false))
        assertEquals(3, requests.size)
    }
}
