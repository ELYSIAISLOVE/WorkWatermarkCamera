package com.watermark.camera.data.time

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import android.provider.Settings
import com.watermark.camera.domain.model.TrustedTime
import com.watermark.camera.util.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Trusted time for evidence photos (requirement R2 / decision D2).
 *
 * Strategy: read the `Date` response header of a few well-known HTTPS endpoints, keep the
 * sample with the smallest RTT, persist an [TimeAnchorMath.Anchor], and afterwards project
 * time from the monotonic clock so that changing the device clock cannot move the burned-in
 * timestamp. Never throws and never blocks capture: on total failure the previous anchor (or
 * the plain device clock) is used and the caller sees it through [TrustedTime.source].
 */
@Singleton
class TrustedTimeProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val TAG = "TrustedTime"
        private const val PREF = "trusted_time"
        private const val KEY_SERVER = "anchor_server_ms"
        private const val KEY_ELAPSED = "anchor_elapsed_ms"
        private const val KEY_OFFSET = "anchor_offset_ms"
        private const val KEY_UNCERTAINTY = "anchor_uncertainty_ms"
        private const val KEY_LAST_SYNC = "anchor_last_sync_at"
        private const val KEY_BOOT = "anchor_boot_count"
        private const val CONNECT_TIMEOUT_MS = 4_000
        private const val TICK_INTERVAL_MS = 60_000L
        private const val DATE_HEADER_RESOLUTION_MS = 1_000L
        private const val MAX_ACCEPTABLE_RTT_MS = 5_000L

        /** Endpoints used only to read the HTTP `Date` header (no payload is used). */
        private val DEFAULT_ENDPOINTS = listOf(
            "https://www.baidu.com",
            "https://www.taobao.com",
            "https://www.qq.com"
        )
    }

    private val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private val bootCount by lazy {
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }
            .getOrDefault(-1)
    }
    @Volatile private var currentAnchor: TimeAnchorMath.Anchor? = null
    private val syncMutex = Mutex()

    private val _syncing = MutableStateFlow(false)
    val syncing = _syncing.asStateFlow()
    private var lastAttemptElapsedMs: Long? = null
    private var lastAttemptNetwork: Network? = null

    @Volatile
    private var endpoints: List<String> = DEFAULT_ENDPOINTS

    /** Override endpoints (settings screen / tests). */
    fun setEndpoints(list: List<String>) {
        if (list.isNotEmpty()) endpoints = list
    }

    /** Current trusted time, computed locally (no network, never blocks). */
    fun now(): TrustedTime = TimeAnchorMath.estimate(
        anchor = readAnchor(),
        elapsedNow = SystemClock.elapsedRealtime(),
        wallNow = System.currentTimeMillis()
    )

    /** Calibrate only while the app is in use. Both opening and reconnecting wake it. */
    suspend fun runAutomaticSync() = withContext(Dispatchers.IO) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
            ?: return@withContext
        val networkChanged = Channel<Unit>(Channel.CONFLATED)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                networkChanged.trySend(Unit)
            }
        }
        val registered = runCatching { connectivity.registerDefaultNetworkCallback(callback) }
            .onFailure { Logger.w(TAG, "cannot watch network: ${it.message}") }.isSuccess
        try {
            while (currentCoroutineContext().isActive) {
                // No network means no probe, and therefore no retry throttle on initial reconnect.
                runCatching { connectivity.activeNetwork }.getOrNull()?.let { syncIfDue(it) }
                withTimeoutOrNull(TICK_INTERVAL_MS) { networkChanged.receive() }
            }
        } finally {
            if (registered) runCatching { connectivity.unregisterNetworkCallback(callback) }
            networkChanged.close()
        }
        Unit
    }

    private suspend fun syncIfDue(network: Network) = syncMutex.withLock {
        val elapsed = SystemClock.elapsedRealtime()
        if (!shouldCalibrateTime(elapsed, readAnchor()?.elapsedMs, lastAttemptElapsedMs,
                networkChanged = lastAttemptNetwork != network)) return@withLock

        lastAttemptElapsedMs = elapsed
        lastAttemptNetwork = network
        _syncing.value = true
        try {
            val anchor = probeAll()
            if (anchor == null) {
                Logger.w(TAG, "time sync failed on ${endpoints.size} endpoints; keeping previous anchor")
            } else {
                saveAnchor(anchor)
                Logger.i(TAG, "anchored: offset=${anchor.offsetMs}ms uncertainty=${anchor.uncertaintyMs}ms")
            }
        } finally {
            _syncing.value = false
        }
    }

    // region probing

    private suspend fun probeAll(): TimeAnchorMath.Anchor? {
        var best: Pair<TimeAnchorMath.Anchor, Long>? = null // anchor to rtt
        for (endpoint in endpoints) {
            if (!currentCoroutineContext().isActive) break
            val sample = probe(endpoint) ?: continue
            if (best == null || sample.second < best.second) best = sample
            if (sample.second <= 200L) break // good enough, stop early
        }
        return best?.first
    }

    private fun probe(endpoint: String): Pair<TimeAnchorMath.Anchor, Long>? =
        probeWith(endpoint, "HEAD") ?: probeWith(endpoint, "GET")

    private fun probeWith(endpoint: String, method: String): Pair<TimeAnchorMath.Anchor, Long>? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = CONNECT_TIMEOUT_MS
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "WatermarkCamera time-sync")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val elapsedStart = SystemClock.elapsedRealtime()
            conn.connect()
            val serverMs = conn.getHeaderFieldDate("Date", 0L)
            val localEnd = System.currentTimeMillis()
            val elapsedEnd = SystemClock.elapsedRealtime()
            val rtt = elapsedEnd - elapsedStart
            if (serverMs <= 0L) {
                Logger.w(TAG, "no Date header from $endpoint ($method)")
                return null
            }
            if (rtt > MAX_ACCEPTABLE_RTT_MS) {
                Logger.w(TAG, "rtt too high from $endpoint: ${rtt}ms")
                return null
            }
            val anchor = TimeAnchorMath.anchorFromProbe(
                serverMs = serverMs,
                localMidMs = localEnd - rtt / 2,
                rttMs = rtt,
                elapsedNow = elapsedEnd,
                wallNow = localEnd,
                dateResolutionMs = DATE_HEADER_RESOLUTION_MS
            )
            anchor to rtt
        } catch (e: Exception) {
            Logger.w(TAG, "probe failed $endpoint ($method): ${e.message}")
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    // endregion

    // region persistence

    private fun readAnchor(): TimeAnchorMath.Anchor? {
        currentAnchor?.let { return it }
        val server = prefs.getLong(KEY_SERVER, 0L)
        if (server <= 0L) return null
        val elapsed = prefs.getLong(KEY_ELAPSED, -1L)
        if (!canRestoreAnchor(prefs.getInt(KEY_BOOT, -1), bootCount, elapsed, SystemClock.elapsedRealtime())) return null
        return TimeAnchorMath.Anchor(
            serverMs = server,
            elapsedMs = elapsed,
            offsetMs = prefs.getLong(KEY_OFFSET, 0L),
            uncertaintyMs = prefs.getLong(KEY_UNCERTAINTY, 0L),
            lastSyncAtMs = prefs.getLong(KEY_LAST_SYNC, 0L)
        )
    }

    private fun saveAnchor(anchor: TimeAnchorMath.Anchor) {
        currentAnchor = anchor
        prefs.edit()
            .putInt(KEY_BOOT, bootCount)
            .putLong(KEY_SERVER, anchor.serverMs)
            .putLong(KEY_ELAPSED, anchor.elapsedMs)
            .putLong(KEY_OFFSET, anchor.offsetMs)
            .putLong(KEY_UNCERTAINTY, anchor.uncertaintyMs)
            .putLong(KEY_LAST_SYNC, anchor.lastSyncAtMs)
            .apply()
    }

    // endregion
}
