package com.rovyn.car.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.rovyn.car.RovynServiceLocator
import com.rovyn.car.domain.trip.LocationSample
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume

/** Requests one current Android location fix and persists it before reporting success. */
suspend fun refreshLocationOnce(context: Context): LocationSample {
    val permissionGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    check(permissionGranted) { "Location permission is required" }
    val token = CancellationTokenSource()
    val location = withTimeout(20_000L) {
        suspendCancellableCoroutine<Location> { continuation ->
            LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token)
                .addOnSuccessListener { value ->
                    if (continuation.isActive) {
                        if (value == null) continuation.resumeWith(Result.failure(IllegalStateException("Android did not return a fresh location fix")))
                        else continuation.resume(value)
                    }
                }
                .addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWith(Result.failure(error)) }
            continuation.invokeOnCancellation { token.cancel() }
        }
    }
    require(System.currentTimeMillis() - location.time in 0..30_000L) { "Android returned a stale location fix" }
    val sample = LocationSample(location.time, location.latitude, location.longitude, location.accuracy,
        if (location.hasSpeed()) location.speed else null,
        if (location.hasAltitude()) location.altitude else null)
    val services = RovynServiceLocator.get(context)
    services.locations.record(sample)
    recordGeofenceObservation(services.security, sample)
    services.health.recordFix(sample.timeMillis)
    return sample
}
