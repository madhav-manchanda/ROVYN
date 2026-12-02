package com.rovyn.car.domain.trip

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoTest {

    @Test
    fun `identical points are zero metres apart`() {
        assertEquals(0.0, Geo.distanceMeters(57.7, 11.9, 57.7, 11.9), 1e-9)
    }

    @Test
    fun `one degree of latitude is about 111 km`() {
        val d = Geo.distanceMeters(0.0, 0.0, 1.0, 0.0)
        assertEquals(111_195.0, d, 100.0)
    }
}
