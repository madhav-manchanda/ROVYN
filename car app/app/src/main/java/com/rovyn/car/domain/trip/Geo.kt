package com.rovyn.car.domain.trip

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Geographic helpers. Pure Kotlin so they can be unit tested on the JVM. */
object Geo {
    private const val EARTH_RADIUS_METERS = 6_371_008.8

    /** Great-circle distance (haversine) between two WGS84 coordinates, in metres. */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val sinLat = sin(dLat / 2)
        val sinLon = sin(dLon / 2)
        val a = sinLat * sinLat +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sinLon * sinLon
        return 2.0 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(a)))
    }
}
