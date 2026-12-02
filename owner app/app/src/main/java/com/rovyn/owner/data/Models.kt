package com.rovyn.owner.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector

enum class OwnerTab(val label: String, val title: String, val icon: ImageVector) {
    Home("Home", "Garage", Icons.Outlined.Home),
    Map("Map", "Vehicle location", Icons.Outlined.Place),
    Trips("Trips", "Your trips", Icons.Outlined.Route),
    Security("Security", "Security", Icons.Outlined.Shield),
    Vehicle("Vehicle", "Vehicle", Icons.Outlined.Tune)
}

data class TripTimeline(
    val title: String,
    val detail: String,
    val time: String,
    val highlight: Boolean = false
)

data class TripRoutePoint(
    val latitude: Double,
    val longitude: Double,
    val timeMillis: Long,
    val speedMps: Double?,
    val altitudeMeters: Double?
)

data class Trip(
    val id: String,
    val title: String,
    val dayGroup: String,
    val dateLabel: String,
    val timeRange: String,
    val from: String,
    val to: String,
    val distanceKm: Double,
    val durationMinutes: Int,
    val avgSpeed: Int,
    val maxSpeed: Int,
    val timeline: List<TripTimeline>,
    val movingTime: String,
    val gpsSamples: Int,
    val minSpeed: Int? = null
) {
    val durationLabel: String
        get() = if (durationMinutes >= 60) {
            "${durationMinutes / 60}h ${durationMinutes % 60}m"
        } else {
            "$durationMinutes min"
        }
}

enum class EventSeverity { Info, Warning, Critical }

data class SecurityEvent(
    val title: String,
    val detail: String,
    val timestamp: String,
    val badge: String,
    val severity: EventSeverity
)

data class Geofence(
    val name: String,
    val detail: String,
    val active: Boolean,
    val id: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val radiusMeters: Double = 150.0
)

data class Driver(
    val initial: String,
    val name: String,
    val detail: String,
    val role: String
)

data class HealthItem(
    val title: String,
    val subtitle: String,
    val value: String,
    val note: String,
    val icon: ImageVector
)
