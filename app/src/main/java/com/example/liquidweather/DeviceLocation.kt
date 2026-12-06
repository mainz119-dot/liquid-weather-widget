package com.example.liquidweather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * 기기의 현재 위치(GPS/네트워크)를 읽습니다.
 *
 * 권한이 없으면 null 을 돌려주고, 화면은 기본 지역(동탄)으로 그대로 동작합니다.
 * 마지막 위치가 10분 이내면 그대로 쓰고, 아니면 한 번만 위치를 요청합니다(최대 6초).
 */
object DeviceLocation {

    private const val TAG = "DeviceLocation"
    private const val FRESH_ENOUGH_MS = 10 * 60 * 1000L

    fun hasPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): Location? = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext null

        val lastKnown = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }

        if (lastKnown != null && System.currentTimeMillis() - lastKnown.time < FRESH_ENOUGH_MS) {
            return@withContext lastKnown
        }

        // 최신 위치를 한 번 요청합니다. 기기가 응답하지 않으면 마지막 위치로 대체합니다.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val fresh = runCatching {
                withTimeoutOrNull(6_000L) { requestSingleUpdate(manager) }
            }.getOrNull()
            if (fresh != null) return@withContext fresh
        }
        lastKnown
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleUpdate(manager: LocationManager): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            val executor = Executors.newSingleThreadExecutor()
            val handler = Handler(Looper.getMainLooper())
            val timeout = Runnable {
                runCatching { signal.cancel() }
                if (continuation.isActive) continuation.resume(null)
            }
            handler.postDelayed(timeout, 6_000L)

            val deliver: (Location?) -> Unit = { location ->
                handler.removeCallbacks(timeout)
                executor.shutdown()
                if (continuation.isActive) continuation.resume(location)
            }

            continuation.invokeOnCancellation {
                handler.removeCallbacks(timeout)
                runCatching { signal.cancel() }
                executor.shutdown()
            }

            try {
                val provider = when {
                    manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                    manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                    else -> null
                }
                if (provider == null) {
                    deliver(null)
                } else {
                    manager.getCurrentLocation(provider, signal, executor) { location -> deliver(location) }
                }
            } catch (error: Exception) {
                Log.w(TAG, "위치 요청 실패", error)
                deliver(null)
            }
        }

    /** 좌표를 "동탄동" 같은 지명으로 바꿉니다. 실패하면 null. */
    suspend fun placeName(context: Context, location: Location): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        withTimeoutOrNull(4_000L) {
            runCatching {
                @Suppress("DEPRECATION")
                val address = Geocoder(context, Locale.KOREAN)
                    .getFromLocation(location.latitude, location.longitude, 1)
                    ?.firstOrNull()
                sequenceOf(
                    address?.subLocality,
                    address?.locality,
                    address?.featureName,
                    address?.subAdminArea,
                    address?.adminArea,
                ).firstOrNull { !it.isNullOrBlank() }
            }.getOrNull()
        }
    }

    suspend fun currentCity(context: Context): WeatherCity? {
        val location = current(context) ?: return null
        val name = placeName(context, location) ?: "현재 위치"
        return WeatherCity.currentLocation(
            name = name,
            latitude = location.latitude,
            longitude = location.longitude,
        )
    }
}
