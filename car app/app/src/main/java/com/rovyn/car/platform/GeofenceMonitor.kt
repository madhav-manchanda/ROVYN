package com.rovyn.car.platform

import android.location.Location
import com.rovyn.car.data.db.SecurityDao
import com.rovyn.car.domain.trip.LocationSample

/** Geofence transitions are inferred from GPS fixes and persisted before API synchronization. */
suspend fun recordGeofenceObservation(dao: SecurityDao, sample: LocationSample) {
    // Skip fixes too imprecise to make a useful boundary decision.
    if (!sample.accuracyMeters.isFinite() || sample.accuracyMeters > MAX_GEOFENCE_ACCURACY_METERS) return
    dao.activeFences().forEach { fence ->
        val distance = FloatArray(1)
        Location.distanceBetween(sample.latitude, sample.longitude, fence.latitude, fence.longitude, distance)
        val uncertainty = sample.accuracyMeters.coerceAtLeast(MIN_BOUNDARY_UNCERTAINTY_METERS)
        val definitelyInside = distance[0] + uncertainty <= fence.radiusMeters
        val definitelyOutside = distance[0] - uncertainty >= fence.radiusMeters
        val nextInside = when (fence.inside) {
            null -> when { definitelyInside -> true; definitelyOutside -> false; else -> null }
            true -> if (definitelyOutside) false else true
            false -> if (definitelyInside) true else false
        }
        if (nextInside != null && fence.inside != null && fence.inside != nextInside) {
            val kind = if (nextInside) "GEOFENCE_ENTER" else "GEOFENCE_EXIT"
            dao.insertEvent(com.rovyn.car.data.db.SecurityEventEntity(
                id = "${fence.id}:${sample.timeMillis}:$kind", geofenceId = fence.id, kind = kind,
                timeMillis = sample.timeMillis, latitude = sample.latitude, longitude = sample.longitude, observed = false
            ))
        }
        if (nextInside != null && nextInside != fence.inside) dao.upsertFence(fence.copy(inside = nextInside))
    }
}

private const val MAX_GEOFENCE_ACCURACY_METERS = 100f
private const val MIN_BOUNDARY_UNCERTAINTY_METERS = 15f
