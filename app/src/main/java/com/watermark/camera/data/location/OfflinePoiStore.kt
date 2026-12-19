package com.watermark.camera.data.location

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.AtomicFile
import com.watermark.camera.BuildConfig
import com.watermark.camera.domain.repository.LocationData
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.coroutineContext

@Singleton
class OfflinePoiStore internal constructor(
    private val context: Context,
    origin: String,
    private val transport: Transport?,
) {
    internal interface Transport {
        fun canDownload(): Boolean
        fun fetch(name: String, max: Int): ByteArray
    }

    @Inject constructor(@ApplicationContext context: Context) :
        this(context, BuildConfig.OFFLINE_POI_ORIGIN, null)

    private val lock = Mutex()
    private val assetRoot = "offline-poi"
    private val files = File(context.filesDir, assetRoot)
    private var ready: Pair<PoiCell, List<OfflinePoiPoint>>? = null
    private val retry = LinkedHashMap<PoiCell, Long>()
    private val bundled by lazy {
        safe { OfflinePoi.index(context.assets.open("$assetRoot/index.tsv").use {
            OfflinePoi.readBounded(it, OfflinePoi.INDEX_LIMIT)
        }) }.orEmpty()
    }
    private var catalog: Map<String, OfflinePoi.Entry>? = null
    private var catalogRetryAfter = 0L
    private val origin = origin.trimEnd('/')

    /** Disk reads and downloads are off the main thread and single-flight. */
    suspend fun find(fix: LocationData, download: Boolean): String? = withContext(Dispatchers.IO) {
        val cell = OfflinePoi.cell(fix.latitude, fix.longitude) ?: return@withContext null
        val age = {
            fix.elapsedRealtimeNanos?.takeIf { it > 0L }?.let { recorded ->
                val now = SystemClock.elapsedRealtimeNanos()
                if (recorded <= now) (now - recorded) / 1_000_000 else null
            }
        }
        // A coarse fix cannot fill a name, but a recent ~100 m fix can prefetch the local cell.
        if (fix.accuracy?.let { it in 1f..100f } != true || age()?.let { it in 0L..30_000L } != true)
            return@withContext null
        val points = lock.withLock {
            ready?.takeIf { it.first == cell }?.second ?: load(cell, download)?.also { ready = cell to it }
        } ?: return@withContext null
        coroutineContext.ensureActive()
        OfflinePoi.select(fix.latitude, fix.longitude, fix.accuracy, age(), points)
    }

    private suspend fun load(cell: PoiCell, download: Boolean): List<OfflinePoiPoint>? {
        val key = cell.id
        val filename = "$key.tsv.gz"
        bundled[key]?.let { entry ->
            safe {
                OfflinePoi.decode(context.assets.open("$assetRoot/$key.poi").use {
                    OfflinePoi.readBounded(it, entry.size)
                }, entry, cell)
            }?.let { return it }
        }
        if (origin.isEmpty()) return null
        val entries = getIndex(download) ?: return null
        val entry = entries[key] ?: return null
        val path = File(files, filename)
        if (path.isFile) safe {
            OfflinePoi.decode(path.inputStream().use { OfflinePoi.readBounded(it, entry.size) }, entry, cell)
        }?.let { return it }
        val now = SystemClock.elapsedRealtime()
        if (!download || !canDownload() || now < (retry[cell] ?: 0L)) return null
        retry[cell] = now + 15 * 60_000L
        if (retry.size > 64) retry.remove(retry.keys.first())
        return safe {
            val bytes = fetch(filename, entry.size)
            val data = OfflinePoi.decode(bytes, entry, cell)
            coroutineContext.ensureActive()
            put(path, bytes)
            // Bound retained cell cache; index is not pruned.
            files.listFiles().orEmpty().filter { it.name.endsWith(".tsv.gz") }
                .sortedByDescending { it.lastModified() }.drop(32).forEach { it.delete() }
            data
        }
    }

    private suspend fun getIndex(download: Boolean): Map<String, OfflinePoi.Entry>? {
        catalog?.let { return it }
        val path = File(files, "index.tsv")
        val originPath = File(files, "origin.txt")
        safe {
            val previousOrigin = originPath.inputStream().use { OfflinePoi.readBounded(it, 4096) }.toString(Charsets.UTF_8)
            if (previousOrigin == origin)
                path.inputStream().use { OfflinePoi.index(OfflinePoi.readBounded(it, OfflinePoi.INDEX_LIMIT)) }
            else null
        }
            ?.let { catalog = it; return it }
        val now = SystemClock.elapsedRealtime()
        if (!download || !canDownload() || now < catalogRetryAfter) return null
        catalogRetryAfter = now + 15 * 60_000L
        return safe {
            val bytes = fetch("index.tsv", OfflinePoi.INDEX_LIMIT)
            val entries = OfflinePoi.index(bytes)
            coroutineContext.ensureActive()
            put(path, bytes)
            put(originPath, origin.toByteArray(Charsets.UTF_8))
            entries.also { catalog = it }
        }
    }

    private fun canDownload(): Boolean {
        transport?.let { return it.canDownload() }
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun fetch(name: String, max: Int): ByteArray {
        transport?.let { return it.fetch(name, max).also { bytes -> require(bytes.size <= max) } }
        val url = URL("$origin/$name")
        require(url.protocol == "https" && url.userInfo == null && url.query == null && url.ref == null)
        val conn = url.openConnection() as HttpsURLConnection
        val deadline = SystemClock.elapsedRealtime() + 12_000L
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 4_000
            conn.readTimeout = 5_000
            conn.useCaches = false
            if (conn.responseCode != 200) error("POI download unavailable")
            return conn.inputStream.use {
                OfflinePoi.readBounded(it, max) {
                    if (SystemClock.elapsedRealtime() > deadline) error("POI download timed out")
                }
            }
        } finally { conn.disconnect() }
    }

    private fun put(path: File, bytes: ByteArray) {
        if (!files.isDirectory && !files.mkdirs()) error("POI directory unavailable")
        val atomic = AtomicFile(path)
        val out = atomic.startWrite()
        try { out.write(bytes); atomic.finishWrite(out) }
        catch (e: Exception) { atomic.failWrite(out); throw e }
    }

    private inline fun <T> safe(block: () -> T): T? = try { block() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { null }
}
