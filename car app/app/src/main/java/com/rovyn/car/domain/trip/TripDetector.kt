package com.rovyn.car.domain.trip

/** One GNSS observation. Times are epoch milliseconds (UTC); the UI formats them in local time. */
data class LocationSample(
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float? = null,
    val altitudeMeters: Double? = null
)

/** Configurable, testable trip thresholds. */
data class TripRules(
    /** Samples with a worse horizontal accuracy than this are ignored. */
    val maxAccuracyMeters: Float = 50f,
    /** Speed at or above which a sample counts as moving. */
    val moveSpeedMps: Double = 2.0,
    /** Speed below which a moving segment is excluded from moving time. */
    val stopSpeedMps: Double = 0.5,
    /** Continuous movement required before a trip starts (filters GPS jitter). */
    val tripStartMinMovingMillis: Long = 30_000L,
    /** Continuous stillness required before a trip ends. */
    val tripEndStationaryMillis: Long = 180_000L,
    /** Trips shorter than this distance are treated as noise and dropped. */
    val minDistanceMeters: Double = 200.0,
    /** Trips shorter than this duration are treated as noise and dropped. */
    val minDurationMillis: Long = 120_000L
)

/**
 * A trip reconstructed from location samples.
 * [startUncertain]/[endUncertain] are true when the boundary could not be observed directly:
 * the start is the first sample of the recording session, or the end is the last sample
 * when recording stopped mid-trip.
 */
data class DetectedTrip(
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val points: List<LocationSample>,
    val distanceMeters: Double,
    val durationMillis: Long,
    val movingMillis: Long,
    val maxSpeedMps: Double,
    val startUncertain: Boolean,
    val endUncertain: Boolean
) {
    val averageSpeedKmh: Double
        get() = if (durationMillis <= 0L) 0.0 else distanceMeters / (durationMillis / 1000.0) * 3.6
}

/**
 * Stateless trip detection over an ordered window of samples.
 * Given the same input and rules it always returns the same trips, so replaying samples
 * after a service restart cannot create duplicates when trip IDs are derived from start time.
 */
class TripDetector(private val rules: TripRules = TripRules()) {

    fun detect(input: List<LocationSample>): List<DetectedTrip> {
        val samples = input
            .filter { it.accuracyMeters <= rules.maxAccuracyMeters }
            .sortedBy { it.timeMillis }
            .distinctBy { it.timeMillis }
        if (samples.size < 2) return emptyList()

        val speeds = DoubleArray(samples.size)
        for (i in samples.indices) {
            speeds[i] = samples[i].speedMps?.toDouble()
                ?: if (i == 0) 0.0 else derivedSpeed(samples[i - 1], samples[i])
        }

        val trips = mutableListOf<DetectedTrip>()
        var candidateStart: Int? = null
        var tripStart: Int? = null
        var lastMoving = -1
        var stationarySince: Int? = null

        for (i in samples.indices) {
            val moving = speeds[i] >= rules.moveSpeedMps
            val start = tripStart
            if (start == null) {
                if (moving) {
                    val cs = candidateStart ?: i.also { candidateStart = it }
                    if (samples[i].timeMillis - samples[cs].timeMillis >= rules.tripStartMinMovingMillis) {
                        tripStart = cs
                        lastMoving = i
                        stationarySince = null
                    }
                } else {
                    candidateStart = null
                }
            } else if (moving) {
                lastMoving = i
                stationarySince = null
            } else {
                val since = stationarySince ?: i.also { stationarySince = it }
                if (samples[i].timeMillis - samples[since].timeMillis >= rules.tripEndStationaryMillis) {
                    finish(samples, speeds, start, lastMoving, endUncertain = false)?.let(trips::add)
                    tripStart = null
                    candidateStart = null
                    stationarySince = null
                }
            }
        }
        tripStart?.let { start ->
            finish(samples, speeds, start, samples.lastIndex, endUncertain = true)?.let(trips::add)
        }
        return trips
    }

    private fun finish(
        samples: List<LocationSample>,
        speeds: DoubleArray,
        startIndex: Int,
        endIndex: Int,
        endUncertain: Boolean
    ): DetectedTrip? {
        if (endIndex <= startIndex) return null
        val points = samples.subList(startIndex, endIndex + 1)
        var distance = 0.0
        var moving = 0L
        var maxSpeed = 0.0
        for (j in startIndex until endIndex) {
            val a = samples[j]
            val b = samples[j + 1]
            distance += Geo.distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
            val segmentMillis = b.timeMillis - a.timeMillis
            if (speeds[j + 1] >= rules.stopSpeedMps) moving += segmentMillis
        }
        for (j in startIndex..endIndex) maxSpeed = maxOf(maxSpeed, speeds[j])

        val duration = samples[endIndex].timeMillis - samples[startIndex].timeMillis
        if (distance < rules.minDistanceMeters || duration < rules.minDurationMillis) return null

        return DetectedTrip(
            startTimeMillis = samples[startIndex].timeMillis,
            endTimeMillis = samples[endIndex].timeMillis,
            points = points,
            distanceMeters = distance,
            durationMillis = duration,
            movingMillis = moving,
            maxSpeedMps = maxSpeed,
            startUncertain = startIndex == 0,
            endUncertain = endUncertain
        )
    }

    private fun derivedSpeed(a: LocationSample, b: LocationSample): Double {
        val seconds = (b.timeMillis - a.timeMillis) / 1000.0
        if (seconds <= 0.0) return 0.0
        return Geo.distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude) / seconds
    }
}
