package com.rovyn.car.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.ui.graphics.vector.ImageVector

enum class CarTab(val label: String, val icon: ImageVector) {
    Overview("Overview", Icons.Outlined.Dashboard),
    Location("Location", Icons.Outlined.LocationOn),
    Trips("Trips", Icons.Outlined.Route),
    Security("Security", Icons.Outlined.Shield),
    System("System", Icons.Outlined.Memory)
}

data class CarTripPoint(
    val title: String,
    val detail: String,
    val time: String,
    val highlight: Boolean = false
)

data class CarTrip(
    val id: String,
    val dayGroup: String,
    val timeRange: String,
    val from: String,
    val to: String,
    val distanceKm: Double,
    val durationMinutes: Int,
    val avgSpeed: Int,
    val maxSpeed: Int,
    val movingTime: String,
    val gpsSamples: Int,
    val timeline: List<CarTripPoint>
)

val carProfiles = listOf(
    "Parked" to "Low draw, guard on",
    "Driving" to "High-rate trip log",
    "Security" to "Priority sensors",
    "Low power" to "Minimal background"
)
