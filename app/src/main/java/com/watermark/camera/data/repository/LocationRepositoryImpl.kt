package com.watermark.camera.data.repository

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import android.location.GnssStatus
import android.os.Handler
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.tasks.await
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.watermark.camera.domain.repository.LocationData
import com.watermark.camera.domain.repository.LocationRepository
import com.watermark.camera.domain.repository.LocationState
import com.watermark.camera.util.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** 单次定位并行请求系统来源，有 Google 服务时同时尝试融合定位。 */
@Singleton
class LocationRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : LocationRepository {
    private val fusedClient by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val _locationState = MutableStateFlow<LocationState>(LocationState.Idle)
    override val locationState: StateFlow<LocationState> = _locationState.asStateFlow()
    companion object {
        private const val TAG = "LocationRepo"
        private const val FASTEST_UPDATE_INTERVAL_MS = 10000L
        /** Continuous location read interval (ms). */
        private const val DEFAULT_UPDATE_INTERVAL_MS = 20000L
        private const val SMALLEST_DISPLACEMENT_M = 5f
    }

    private var locationCallback: LocationCallback? = null
    private var gnssCallback: GnssStatus.Callback? = null
    private val beidouInView = AtomicBoolean(false)
    private val gpsInView = AtomicBoolean(false)

    override fun isBeidouInUse(): Boolean = beidouInView.get()

    override fun getConstellationLabel(): String {
        val parts = mutableListOf<String>()
        if (beidouInView.get()) parts.add("北斗")
        if (gpsInView.get()) parts.add("GPS")
        return if (parts.isEmpty()) "卫星定位" else parts.joinToString("+")
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun startGnssMonitoring() {
        if (!hasFinePermission()) return
        if (gnssCallback != null) return
        val cb = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                var bds = 0
                var gps = 0
                for (i in 0 until status.satelliteCount) {
                    if (!status.usedInFix(i)) continue
                    when (status.getConstellationType(i)) {
                        GnssStatus.CONSTELLATION_BEIDOU -> bds++
                        GnssStatus.CONSTELLATION_GPS -> gps++
                        else -> Unit
                    }
                }
                beidouInView.set(bds > 0)
                gpsInView.set(gps > 0)
            }
        }
        gnssCallback = cb
        try {
            manager.registerGnssStatusCallback(cb, Handler(android.os.Looper.getMainLooper()))
        } catch (_: Exception) {
            gnssCallback = null
        }
    }


    // region Location Updates

    // 运行时已用 hasLocationPermission() 前置校验；lint 无法穿透自定义校验函数，故显式声明。
    @android.annotation.SuppressLint("MissingPermission")
    override suspend fun startLocationUpdates(updateIntervalMs: Long) {
        if (!hasLocationPermission()) {
            _locationState.value = LocationState.PermissionDenied
            Logger.w(TAG, "Location permission not granted")
            return
        }

        if (!isLocationEnabled()) {
            _locationState.value = LocationState.Error("GPS和网络定位均已关闭")
            Logger.w(TAG, "GPS and network location disabled")
            return
        }

        _locationState.value = LocationState.Searching
        startGnssMonitoring()
        Logger.i(TAG, "Starting location updates, interval=${updateIntervalMs}ms")

        val request = LocationRequest.Builder(updateIntervalMs).apply {
            setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            setMinUpdateIntervalMillis(minOf(1000L, FASTEST_UPDATE_INTERVAL_MS))
            setMinUpdateDistanceMeters(minOf(3f, SMALLEST_DISPLACEMENT_M))
            setWaitForAccurateLocation(true)
        }.build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    val data = location.toLocationData()
                    _locationState.value = LocationState.Available(data)
                    Logger.d(TAG, "Location update: ${data.latitude}, ${data.longitude} " +
                        "(accuracy=${data.accuracy}m, provider=${data.provider})")
                }
            }

            override fun onLocationAvailability(availability: LocationAvailability) {
                if (!availability.isLocationAvailable) {
                    Logger.w(TAG, "Location not available")
                }
            }
        }

        locationCallback = callback

        try {
            fusedClient.requestLocationUpdates(
                request,
                callback,
                Looper.getMainLooper()
            ).await()
        } catch (e: Exception) {
            _locationState.value = LocationState.Error("启动定位失败: ${e.message}")
            Logger.e(TAG, "Failed to start location updates", e)
        }
    }

    override fun stopLocationUpdates() {
        locationCallback?.let {
            fusedClient.removeLocationUpdates(it)
            Logger.i(TAG, "Location updates stopped")
        }
        locationCallback = null
        gnssCallback?.let { runCatching { manager.unregisterGnssStatusCallback(it) } }
        gnssCallback = null
        gpsInView.set(false)
        beidouInView.set(false)
        if (_locationState.value is LocationState.Available) {
            _locationState.value = LocationState.Idle
        }
    }

    // endregion

    private fun hasFinePermission() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    override fun hasLocationPermission() = hasFinePermission() || ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    override fun isGpsEnabled(): Boolean = providerEnabled(LocationManager.GPS_PROVIDER)

    override fun isLocationEnabled(): Boolean = runCatching {
        LocationManagerCompat.isLocationEnabled(manager)
    }.getOrDefault(false)

    private fun providerEnabled(provider: String) = runCatching {
        manager.isProviderEnabled(provider)
    }.getOrDefault(false)

    private fun providers() = buildList {
        add(LocationManager.NETWORK_PROVIDER)
        if (hasFinePermission()) add(LocationManager.GPS_PROVIDER)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
    }.filter(::providerEnabled)

    private fun gmsAvailable(): Boolean = runCatching {
        com.google.android.gms.common.GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context) == com.google.android.gms.common.ConnectionResult.SUCCESS
    }.getOrDefault(false)

    // 单调时钟不受手动调整系统日期影响，杜绝旧坐标被无限期写入新照片。
    private fun Location.isRecent() = elapsedRealtimeNanos > 0 &&
        SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos in 0L..30_000_000_000L

    @SuppressLint("MissingPermission")
    override suspend fun getLastKnownLocation(): LocationData? {
        if (!hasLocationPermission() || !isLocationEnabled()) return null
        return (providers() + LocationManager.PASSIVE_PROVIDER).mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.filter { it.isRecent() }.maxByOrNull { it.elapsedRealtimeNanos }?.toLocationData()
    }

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentLocation(timeoutMs: Long): Result<LocationData> {
        if (!hasLocationPermission()) {
            _locationState.value = LocationState.PermissionDenied
            return Result.failure(SecurityException("未授权定位"))
        }
        if (!isLocationEnabled()) {
            _locationState.value = LocationState.Error("系统定位已关闭")
            return Result.failure(IllegalStateException("系统定位已关闭"))
        }
        _locationState.value = LocationState.Searching
        // 高德未配置密钥。单个 ROM 拒绝某来源时保留其余请求。
        val first = CompletableDeferred<Location?>()
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (location.isRecent()) first.complete(location)
            }
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        }
        val token = CancellationTokenSource()
        val fix = try {
            var registered = false
            for (provider in providers()) {
                runCatching {
                    manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                }.onSuccess { registered = true }
            }
            if (gmsAvailable()) {
                val priority = if (hasFinePermission()) Priority.PRIORITY_HIGH_ACCURACY
                    else Priority.PRIORITY_BALANCED_POWER_ACCURACY
                val hasPlatform = registered
                runCatching {
                    fusedClient.getCurrentLocation(priority, token.token).addOnCompleteListener { task ->
                        val location = if (task.isSuccessful) task.result else null
                        if (location != null && location.isRecent()) first.complete(location)
                        else if (!hasPlatform) first.complete(null)
                    }
                }.onSuccess { registered = true }
            }
            if (registered) withTimeoutOrNull(timeoutMs) { first.await() } else null
        } finally {
            first.cancel()
            token.cancel()
            runCatching { manager.removeUpdates(listener) }
        }
        val data = fix?.toLocationData() ?: getLastKnownLocation()
        if (data == null || !hasLocationPermission() || !isLocationEnabled()) {
            _locationState.value = LocationState.Error("定位失败")
            return Result.failure(IllegalStateException("定位失败"))
        }
        _locationState.value = LocationState.Available(data)
        return Result.success(data)
    }

    override fun formatForWatermark(location: LocationData?): String {
        if (location == null) return "未获取位置"
        return try {
            if (!Geocoder.isPresent()) return location.coordinates()
            @Suppress("DEPRECATION")
            val address = Geocoder(context, Locale.getDefault())
                .getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
            val text = address?.let {
                it.getAddressLine(0).orEmpty().trim().ifBlank {
                    listOfNotNull(it.adminArea, it.locality, it.subLocality, it.thoroughfare, it.subThoroughfare)
                        .filter { it.isNotBlank() }.distinct().joinToString("")
                }
            }
            when {
                text.isNullOrBlank() -> location.coordinates()
                location.beidouUsed -> "[北斗] $text"
                else -> text
            }
        } catch (e: Exception) {
            Logger.w("LocationRepo", "Geocoding failed", e)
            location.coordinates()
        }
    }

    private fun Location.toLocationData(): LocationData {
        val bds = beidouInView.get()
        return LocationData(
            latitude = latitude,
            longitude = longitude,
            altitude = if (hasAltitude()) altitude else null,
            accuracy = if (hasAccuracy()) accuracy else null,
            provider = if (bds) "beidou" else (provider ?: "fused"),
            timestamp = time,
            constellations = getConstellationLabel(),
            beidouUsed = bds,
            elapsedRealtimeNanos = elapsedRealtimeNanos.takeIf { it > 0L },
        )
    }

}
