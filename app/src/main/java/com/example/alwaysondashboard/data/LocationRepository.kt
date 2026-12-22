package com.example.alwaysondashboard.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class LocationRepository(
    private val fusedLocationClient: FusedLocationProviderClient,
    private val locationManager: LocationManager
) {
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(forceFresh: Boolean = false): Result<Location> {
        val cached = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { locationManager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.elapsedRealtimeNanos }
        if (!forceFresh && cached != null) return Result.success(cached)
        // Old Play Services versions can leave getCurrentLocation pending indefinitely.
        val fused = withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine<Result<Location>> { continuation ->
                val token = CancellationTokenSource()
                continuation.invokeOnCancellation { token.cancel() }
                try {
                    fusedLocationClient.getCurrentLocation(
                        if (forceFresh) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                        token.token
                    ).addOnSuccessListener { location ->
                        if (continuation.isActive) {
                            continuation.resume(if (location != null) Result.success(location)
                                else Result.failure(IllegalStateException("Location unavailable")))
                        }
                    }.addOnFailureListener { error ->
                        if (continuation.isActive) continuation.resume(Result.failure(error))
                    }
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resume(Result.failure(error))
                }
            }
        }
        if (fused?.isSuccess == true) return fused
        val legacy = legacyLocation()
        return if (legacy.isFailure && cached != null) Result.success(cached) else legacy
    }

    @SuppressLint("MissingPermission")
    private suspend fun legacyLocation(): Result<Location> = suspendCancellableCoroutine { continuation ->
        val handler = Handler(Looper.getMainLooper())
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { runCatching { locationManager.isProviderEnabled(it) }.getOrDefault(false) }
        if (provider == null) {
            continuation.resume(Result.failure(IllegalStateException("Turn on location to get your forecast.")))
            return@suspendCancellableCoroutine
        }
        lateinit var listener: LocationListener
        val timeout = Runnable {
            locationManager.removeUpdates(listener)
            if (continuation.isActive) {
                continuation.resume(Result.failure(IllegalStateException("Couldn't find your location. Please try again.")))
            }
        }
        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                handler.removeCallbacks(timeout)
                locationManager.removeUpdates(this)
                if (continuation.isActive) continuation.resume(Result.success(location))
            }
            @Deprecated("Required on older Android versions")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        continuation.invokeOnCancellation {
            handler.removeCallbacks(timeout)
            locationManager.removeUpdates(listener)
        }
        handler.postDelayed(timeout, 12_000L)
        try {
            locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        } catch (error: Exception) {
            handler.removeCallbacks(timeout)
            locationManager.removeUpdates(listener)
            if (continuation.isActive) continuation.resume(Result.failure(error))
        }
    }

    companion object {
        fun create(context: Context) = LocationRepository(
            LocationServices.getFusedLocationProviderClient(context),
            context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        )
    }
}
