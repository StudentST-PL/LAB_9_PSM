package com.example.lab_7_psm

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val LOCATION_TAG = "LocationHelper"
private const val PROVIDER_TIMEOUT_MS = 10_000L

sealed interface LocationFetchResult {
    data class Success(
        val latitude: Double,
        val longitude: Double,
        val provider: String
    ) : LocationFetchResult

    data object Disabled : LocationFetchResult
    data object Unavailable : LocationFetchResult
    data object PermissionDenied : LocationFetchResult
}

suspend fun fetchCurrentLocation(context: Context): LocationFetchResult {
    val fineGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val coarseGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    if (!fineGranted && !coarseGranted) {
        Log.d(LOCATION_TAG, "Brak uprawnień do lokalizacji")
        return LocationFetchResult.PermissionDenied
    }

    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        ?: return LocationFetchResult.Unavailable

    if (!LocationManagerCompat.isLocationEnabled(locationManager)) {
        Log.d(LOCATION_TAG, "Usługi lokalizacji są wyłączone")
        return LocationFetchResult.Disabled
    }

    val candidates = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(LocationManager.FUSED_PROVIDER)
        }
        if (fineGranted) {
            add(LocationManager.GPS_PROVIDER)
        }
        add(LocationManager.NETWORK_PROVIDER)
    }.filter { provider ->
        provider in runCatching { locationManager.allProviders }.getOrDefault(emptyList()) &&
                runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
    }

    if (candidates.isEmpty()) {
        Log.d(LOCATION_TAG, "Brak aktywnego dostawcy lokalizacji (fine=$fineGranted, coarse=$coarseGranted)")
        return LocationFetchResult.Unavailable
    }

    for (provider in candidates) {
        val location = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
            awaitProviderLocation(context, locationManager, provider)
        }
        if (location != null) {
            Log.d(
                LOCATION_TAG,
                "Pobrano położenie ($provider): lat=${location.latitude}, lon=${location.longitude}, accuracy=${location.accuracy}m"
            )
            return LocationFetchResult.Success(
                latitude = location.latitude,
                longitude = location.longitude,
                provider = provider
            )
        }
        Log.d(LOCATION_TAG, "Dostawca $provider nie zwrócił położenia")
    }

    return LocationFetchResult.Unavailable
}

private suspend fun awaitProviderLocation(
    context: Context,
    locationManager: LocationManager,
    provider: String
): Location? = suspendCancellableCoroutine { continuation ->
    val cancellationSignal = CancellationSignal()
    continuation.invokeOnCancellation {
        cancellationSignal.cancel()
    }

    try {
        LocationManagerCompat.getCurrentLocation(
            locationManager,
            provider,
            cancellationSignal,
            ContextCompat.getMainExecutor(context)
        ) { location ->
            if (continuation.isActive) {
                continuation.resume(location)
            }
        }
    } catch (e: SecurityException) {
        Log.w(LOCATION_TAG, "Brak uprawnienia dla dostawcy $provider", e)
        if (continuation.isActive) {
            continuation.resume(null)
        }
    } catch (e: IllegalArgumentException) {
        Log.w(LOCATION_TAG, "Nieobsługiwany dostawca $provider", e)
        if (continuation.isActive) {
            continuation.resume(null)
        }
    }
}