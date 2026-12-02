package com.rovyn.car.domain.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripDetectorTest {

    private val t0 = 1_700_000_000_000L

    /** Builds samples at [stepSeconds] intervals moving east at [speedMps] (or stationary). */
    private fun drive(
        startMillis: Long,
        count: Int,
        stepSeconds: Long,
        speedMps: Double,
        lat0: Double = 57.7,
        lon0: Double = 11.9,
        startLon: Double = lon0
    ): List<LocationSample> {
        // 1 degree of longitude at lat 57.7 ≈ 61.5 km; move speedMps * step each sample.
        val metersPerDegree = 111_320.0 * kotlin.math.cos(Math.toRadians(lat0))
        var lon = startLon
        return (0 until count).map { i ->
            val s = LocationSample(
                timeMillis = startMillis + i * stepSeconds * 1000,
                latitude = lat0,
                longitude = lon,
                accuracyMeters = 5f,
                speedMps = speedMps.toFloat()
            )
            lon += speedMps * stepSeconds / metersPerDegree
            s
        }
    }

    @Test
    fun `no trip from fewer than two samples`() {
        assertTrue(TripDetector().detect(emptyList()).isEmpty())
        assertTrue(TripDetector().detect(drive(t0, 1, 5, 10.0)).isEmpty())
    }

    @Test
    fun `single drive produces one trip with distance and duration`() {
        // 60 samples x 5 s at 10 m/s = 295 s of motion, ~2.95 km.
        val samples = drive(t0, 60, 5, 10.0)
        val trips = TripDetector().detect(samples)

        assertEquals(1, trips.size)
        val trip = trips.single()
        assertEquals(t0, trip.startTimeMillis)
        assertEquals(t0 + 59 * 5_000, trip.endTimeMillis)
        assertEquals(59 * 5_000L, trip.durationMillis)
        assertEquals(10.0, trip.maxSpeedMps, 0.01)
        // Distance should match summed haversine segments within 1 %.
        val expected = 59 * 10.0 * 5.0
        assertEquals(expected, trip.distanceMeters, expected * 0.01)
        assertEquals(trip.durationMillis, trip.movingMillis)
    }

    @Test
    fun `start boundary is flagged uncertain when recording began mid-session`() {
        val trips = TripDetector().detect(drive(t0, 60, 5, 10.0))
        assertTrue(trips.single().startUncertain)
        assertTrue(trips.single().endUncertain)
    }

    @Test
    fun `trip ends only after sustained stillness`() {
        val moving = drive(t0, 40, 5, 10.0)
        val lastLon = moving.last().longitude
        val stopStart = moving.last().timeMillis + 5_000
        // Stationary for 10 minutes, sampled every 10 s.
        val parked = (0 until 60).map { i ->
            LocationSample(stopStart + i * 10_000L, moving.last().latitude, lastLon, 5f, 0f)
        }
        val trips = TripDetector().detect(moving + parked)
        assertEquals(1, trips.size)
        assertFalse(trips.single().endUncertain)
        // End boundary is the last moving sample, not the end of the stationary tail.
        assertEquals(moving.last().timeMillis, trips.single().endTimeMillis)
    }

    @Test
    fun `short stop at traffic lights does not split the trip`() {
        val first = drive(t0, 30, 5, 10.0)
        val lastLon = first.last().longitude
        val pause = (1..6).map { i -> // 30 s stationary, below the 180 s end rule
            LocationSample(first.last().timeMillis + i * 5_000L, 57.7, lastLon, 5f, 0f)
        }
        val resumeStart = pause.last().timeMillis + 5_000
        val second = drive(resumeStart, 30, 5, 10.0, startLon = lastLon)
        val trips = TripDetector().detect(first + pause + second)
        assertEquals(1, trips.size)
    }

    @Test
    fun `trip still in progress at end of data is marked as ending uncertain`() {
        val trips = TripDetector().detect(drive(t0, 40, 5, 10.0))
        assertEquals(1, trips.size)
        assertTrue(trips.single().endUncertain)
    }

    @Test
    fun `GPS jitter below the start window does not create a trip`() {
        // Only 10 s of motion, shorter than the 30 s start requirement.
        val samples = drive(t0, 3, 5, 10.0)
        assertTrue(TripDetector().detect(samples).isEmpty())
    }

    @Test
    fun `low accuracy samples are ignored`() {
        val good = drive(t0, 60, 5, 10.0)
        val noisy = good.map { it.copy(accuracyMeters = 500f) }
        assertTrue(TripDetector().detect(noisy).isEmpty())
    }

    @Test
    fun `duplicate timestamps are collapsed so replay does not inflate distance`() {
        val samples = drive(t0, 60, 5, 10.0)
        val once = TripDetector().detect(samples).single()
        val replayed = TripDetector().detect(samples + samples).single()
        assertEquals(once.distanceMeters, replayed.distanceMeters, 0.001)
        assertEquals(once.startTimeMillis, replayed.startTimeMillis)
    }

    @Test
    fun `detection is deterministic so retried windows yield identical trip identities`() {
        val samples = drive(t0, 60, 5, 10.0)
        val a = TripDetector().detect(samples)
        val b = TripDetector().detect(samples.shuffled())
        assertEquals(a.map { it.startTimeMillis }, b.map { it.startTimeMillis })
        assertEquals(a.map { it.endTimeMillis }, b.map { it.endTimeMillis })
    }

    @Test
    fun `short trips below minimum distance are dropped`() {
        // 60 s at 2.5 m/s ≈ 150 m, under the 200 m minimum.
        val samples = drive(t0, 13, 5, 2.5)
        assertTrue(TripDetector().detect(samples).isEmpty())
    }
}
