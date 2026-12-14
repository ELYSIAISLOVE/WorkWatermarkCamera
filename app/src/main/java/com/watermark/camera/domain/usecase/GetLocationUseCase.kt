package com.watermark.camera.domain.usecase

import com.watermark.camera.domain.repository.LocationData
import com.watermark.camera.domain.repository.LocationRepository
import com.watermark.camera.util.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import javax.inject.Inject

/**
 * Location for watermark. Prefers last-known; retries current fix up to maxAttempts.
 * Display string uses repository.formatForWatermark (Chinese address when Geocoder works).
 */
class GetLocationUseCase @Inject constructor(
    private val locationRepository: LocationRepository,
    @com.watermark.camera.di.IoDispatcher private val io: CoroutineDispatcher
) : UseCase<GetLocationUseCase.Params, LocationData>(io) {

    companion object {
        private const val TAG = "GetLocationUC"
        private const val DEFAULT_TIMEOUT_MS = 15_000L
        private const val MAX_ATTEMPTS = 1
        private const val RETRY_DELAY_MS = 300L
    }

    data class Params(
        val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        val formatForDisplay: Boolean = true,
        val maxAttempts: Int = MAX_ATTEMPTS
    )

    /** 供界面显示「未授权 / 获取中 / 失败」三态中的未授权态（规范 §4）。 */
    fun hasPermission(): Boolean = locationRepository.hasLocationPermission()

    fun isLocationEnabled(): Boolean = locationRepository.isLocationEnabled()

    override suspend fun execute(params: Params): Result<LocationData> {
        if (!locationRepository.hasLocationPermission()) {
            return Result.failure(SecurityException("定位权限未授予"))
        }

        try {
            val last = locationRepository.getLastKnownLocation()
            if (last != null) {
                Logger.i(TAG, "lastKnown OK")
                return Result.success(last)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }

        val attempts = params.maxAttempts.coerceIn(1, 5)
        var lastError: Throwable = IllegalStateException("定位失败")
        for (attempt in 1..attempts) {
            val result = locationRepository.getCurrentLocation(params.timeoutMs)
            if (result.isSuccess) return Result.success(result.getOrThrow())
            lastError = result.exceptionOrNull() ?: lastError
            if (attempt < attempts) delay(RETRY_DELAY_MS)
        }
        return Result.failure(IllegalStateException("定位失败: ${lastError.message}"))
    }

    suspend fun getLocationString(timeoutMs: Long = DEFAULT_TIMEOUT_MS): String {
        return getLocationWithText(timeoutMs)?.second ?: "定位失败"
    }

    /**
     * One-shot fix that returns BOTH the raw [LocationData] (for EXIF/Room evidence)
     * and the formatted display text (for the watermark address line).
     *
     * @return null when no fix could be obtained.
     */
    suspend fun getLocationWithText(
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        onFix: (LocationData) -> Unit = {}
    ): Pair<LocationData, String>? {
        return withContext(io) { execute(Params(timeoutMs = timeoutMs)) }.fold(
            onSuccess = { data ->
                onFix(data)
                data to resolveAddress(data)
            },
            onFailure = {
                Logger.w(TAG, "getLocationWithText failed: ${it.message}")
                null
            }
        )
    }

    // 旧系统的同步 Geocoder 无取消接口。超时即保留坐标，迟到的结果不覆盖下一次定位。
    private suspend fun resolveAddress(data: LocationData): String = withTimeoutOrNull(3_000L) {
        suspendCancellableCoroutine<String> { continuation ->
            io.dispatch(continuation.context) {
                if (continuation.isActive) {
                    val text = runCatching { locationRepository.formatForWatermark(data) }
                        .getOrElse { data.coordinates() }
                    continuation.resume(text)
                }
            }
        }
    } ?: data.coordinates()
}
