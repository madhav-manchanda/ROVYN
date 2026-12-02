package com.rovyn.car.data.repo

import com.rovyn.car.data.db.LocationDao
import com.rovyn.car.data.db.LocationPointEntity
import com.rovyn.car.data.db.TripDao
import com.rovyn.car.data.db.TripEntity
import com.rovyn.car.data.db.TripPointEntity
import com.rovyn.car.domain.trip.DetectedTrip
import com.rovyn.car.domain.trip.LocationSample
import com.rovyn.car.domain.trip.TripDetector
import com.rovyn.car.domain.trip.TripRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Location freshness as shown to the owner. Stale data is never labelled live. */
enum class LocationStatus { Live, Delayed, Stale, Unavailable, PermissionMissing }

data class LatestLocation(
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val status: LocationStatus
)

class LocationRepository(
    private val locationDao: LocationDao,
    private val clock: () -> Long = System::currentTimeMillis
) {
    suspend fun record(sample: LocationSample) {
        locationDao.insertIgnore(
            LocationPointEntity(
                timeMillis = sample.timeMillis,
                latitude = sample.latitude,
                longitude = sample.longitude,
                accuracyMeters = sample.accuracyMeters,
                speedMps = sample.speedMps,
                altitudeMeters = sample.altitudeMeters
            )
        )
    }

    /** Emits the newest point with a status derived from its age. [permissionGranted] is supplied by the platform layer. */
    fun observeLatest(permissionGranted: () -> Boolean): Flow<LatestLocation?> =
        locationDao.latest().map { entity ->
            when {
                !permissionGranted() -> null
                entity == null -> null
                else -> LatestLocation(
                    timeMillis = entity.timeMillis,
                    latitude = entity.latitude,
                    longitude = entity.longitude,
                    accuracyMeters = entity.accuracyMeters,
                    status = statusFor(entity.timeMillis, clock())
                )
            }
        }

    suspend fun pruneBefore(beforeMillis: Long): Int = locationDao.deleteBefore(beforeMillis)

    companion object {
        /** Thresholds: live < 30 s, delayed < 5 min, otherwise stale. */
        fun statusFor(fixMillis: Long, nowMillis: Long): LocationStatus {
            val age = nowMillis - fixMillis
            return when {
                age < 0L -> LocationStatus.Live
                age < 30_000L -> LocationStatus.Live
                age < 300_000L -> LocationStatus.Delayed
                else -> LocationStatus.Stale
            }
        }
    }
}

class TripRepository(
    private val tripDao: TripDao,
    private val locationDao: LocationDao,
    private val rules: TripRules = TripRules()
) {
    fun observeTrips(): Flow<List<TripEntity>> = tripDao.observeTrips()

    fun observePoints(tripStart: Long): Flow<List<TripPointEntity>> = tripDao.observePoints(tripStart)

    /**
     * Re-runs detection over the samples since [sinceMillis] and upserts the result.
     * Trips are keyed by start time, so overlapping windows and retries are idempotent.
     */
    suspend fun rebuildFrom(sinceMillis: Long) {
        val samples = locationDao.since(sinceMillis).map {
            LocationSample(it.timeMillis, it.latitude, it.longitude, it.accuracyMeters, it.speedMps, it.altitudeMeters)
        }
        val trips = TripDetector(rules).detect(samples)
        tripDao.deleteUncertainTrips()
        trips.forEach { trip -> persist(trip) }
    }

    private suspend fun persist(trip: DetectedTrip) {
        tripDao.upsertTrip(
            TripEntity(
                startTimeMillis = trip.startTimeMillis,
                endTimeMillis = trip.endTimeMillis,
                distanceMeters = trip.distanceMeters,
                durationMillis = trip.durationMillis,
                movingMillis = trip.movingMillis,
                maxSpeedMps = trip.maxSpeedMps,
                pointCount = trip.points.size,
                startUncertain = trip.startUncertain,
                endUncertain = trip.endUncertain
            ),
            trip.points.map {
                TripPointEntity(
                    tripStartMillis = trip.startTimeMillis,
                    timeMillis = it.timeMillis,
                    latitude = it.latitude,
                    longitude = it.longitude,
                    accuracyMeters = it.accuracyMeters,
                    speedMps = it.speedMps,
                    altitudeMeters = it.altitudeMeters
                )
            }
        )
    }

    suspend fun deleteOlderThan(beforeMillis: Long): Int = tripDao.deleteOlderThan(beforeMillis)
}
