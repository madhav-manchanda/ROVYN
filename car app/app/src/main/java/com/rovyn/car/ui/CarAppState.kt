package com.rovyn.car.ui

import androidx.compose.runtime.Composable
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rovyn.car.data.CarTab
import com.rovyn.car.data.CarTrip
import com.rovyn.car.RovynServiceLocator
import com.rovyn.car.data.db.TripEntity
import com.rovyn.car.data.repo.LatestLocation
import com.rovyn.car.api.PairingDisplay
import com.rovyn.car.platform.LocationTrackingService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

enum class CarTripRange(val label: String) {
    Today("Today"),
    Week("Last 7 days"),
    All("All")
}

class CarAppState {
    private var appContext: Context? = null
    var requestLocationPermission: (() -> Unit)? = null
    var selectedTab by mutableStateOf(CarTab.Overview)
    var darkTheme by mutableStateOf(true)
    var lastSyncSeconds by mutableIntStateOf(14)
    var refreshing by mutableStateOf(false)
    var feedback by mutableStateOf<String?>(null)
    var vehicleName by mutableStateOf("My vehicle")

    var showSettings by mutableStateOf(false)
    var selectedTrip by mutableStateOf<CarTrip?>(null)
    var tripRange by mutableStateOf(CarTripRange.Week)
    var sortNewest by mutableStateOf(true)
    var trips by mutableStateOf(emptyList<CarTrip>())
    var latestLocation by mutableStateOf<LatestLocation?>(null)
    var trackingActive by mutableStateOf(false)
    var permissionMissing by mutableStateOf(false)
    var pairingDisplay by mutableStateOf<PairingDisplay?>(null)
    var apiAvailable by mutableStateOf(false)
    var internetAvailable by mutableStateOf(false)
    var networkTransport by mutableStateOf("Unavailable")
    var relayServerUrl by mutableStateOf("")
    var relayStatus by mutableStateOf("Not configured")
    var ownerConnectionStatus by mutableStateOf("No Owner paired")
    var trustedOwnerCount by mutableIntStateOf(0)
    var relayDeviceId by mutableStateOf<String?>(null)
    var relayRegistering by mutableStateOf(false)
    var securityEvents by mutableStateOf(emptyList<com.rovyn.car.data.db.SecurityEventEntity>())
    var geofences by mutableStateOf(emptyList<com.rovyn.car.data.db.GeofenceEntity>())
    var selectedTripRoute by mutableStateOf<List<Pair<Double, Double>>>(emptyList())
    var routePlaybackIndex by mutableIntStateOf(0)
    var health by mutableStateOf<com.rovyn.car.platform.DeviceHealth?>(null)
    var audioConsent by mutableStateOf<com.rovyn.car.api.AudioConsentRequest?>(null)
    var audioAllowedOwners by mutableStateOf(emptyList<Pair<String, String>>())

    var trackingProfile by mutableStateOf("Parked")
    var automaticTripDetection by mutableStateOf(true)

    val filteredTrips: List<CarTrip>
        get() {
            val filtered = when (tripRange) {
                CarTripRange.Today -> trips.filter { it.dayGroup.startsWith("Today") }
                CarTripRange.Week -> trips
                CarTripRange.All -> trips
            }
            return if (sortNewest) filtered else filtered.reversed()
        }

    val syncLabel: String
        get() = when {
            latestLocation == null -> "no fix yet"
            lastSyncSeconds < 5 -> "just now"
            lastSyncSeconds < 60 -> "${lastSyncSeconds}s ago"
            else -> "${lastSyncSeconds / 60}m ago"
        }

    fun selectTab(tab: CarTab) {
        selectedTab = tab
        selectedTrip = null
        showSettings = false
    }

    fun openTrip(trip: CarTrip) {
        selectedTrip = trip
        selectedTripRoute = emptyList()
        routePlaybackIndex = 0
        showSettings = false
    }

    suspend fun loadTripRoute(trip: CarTrip) {
        val start = trip.id.toLongOrNull() ?: return
        val context = appContext ?: return
        val points = RovynServiceLocator.get(context).database.tripDao().points(start)
        selectedTripRoute = points.map { it.latitude to it.longitude }
        routePlaybackIndex = (selectedTripRoute.lastIndex).coerceAtLeast(0)
    }

    fun closeTrip() {
        selectedTrip = null
    }

    fun openSettings() {
        selectedTrip = null
        showSettings = true
    }

    fun closeSettings() {
        showSettings = false
    }

    fun rememberAudioConsent(ownerId: String, ownerName: String) {
        val context = appContext ?: return
        RovynServiceLocator.get(context).api.allowAudioForOwner(ownerId)
        audioAllowedOwners = (audioAllowedOwners.filterNot { it.first == ownerId } + (ownerId to ownerName))
        feedback = "Future live audio requests from $ownerName can start without another prompt. Revoke consent in Settings."
    }

    fun revokeAudioConsent(ownerId: String) {
        val context = appContext ?: return
        RovynServiceLocator.get(context).api.revokeAudioConsent(ownerId)
        audioAllowedOwners = audioAllowedOwners.filterNot { it.first == ownerId }
        feedback = "Always-allow audio consent was revoked"
    }

    suspend fun refresh() {
        if (refreshing) return
        refreshing = true
        try {
            val context = appContext ?: error("Location service is unavailable")
            com.rovyn.car.platform.refreshLocationOnce(context)
            feedback = "A fresh location fix was recorded"
        } catch (error: Exception) {
            feedback = "Location refresh failed: ${error.message ?: "no fresh fix"}"
        } finally { refreshing = false }
    }

    fun attach(context: android.content.Context) {
        appContext = context.applicationContext
        trackingActive = LocationTrackingService.isRunning
        val prefs = context.getSharedPreferences(LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
        vehicleName = prefs.getString(LocationTrackingService.VEHICLE_NAME, "My vehicle") ?: "My vehicle"
        trackingProfile = prefs.getString(LocationTrackingService.TRACKING_PROFILE, "Parked") ?: "Parked"
        automaticTripDetection = prefs.getBoolean(LocationTrackingService.AUTO_TRIPS, true)
        health = RovynServiceLocator.get(context).health.snapshot()
        updateNetwork(context)
        val relay = RovynServiceLocator.get(context).relay
        relayServerUrl = relay.baseUrl.orEmpty()
        relayDeviceId = relay.deviceId
        relayStatus = relay.state
    }

    suspend fun registerRelay() {
        if (relayRegistering) return
        val context = appContext ?: return
        relayRegistering = true
        try {
            val relay = RovynServiceLocator.get(context).relay
            relay.register(relayServerUrl)
            relayDeviceId = relay.deviceId
            relayStatus = relay.state
            if (trackingActive) LocationTrackingService.start(context)
            feedback = "Car App registered with your relay. Remote pairing code is now published securely."
        } catch (error: Exception) {
            relayStatus = "Registration failed"
            feedback = "Relay registration failed: ${error.message ?: "check the public HTTPS address"}"
        } finally { relayRegistering = false }
    }

    fun updateNetwork(context: Context) {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        val active = manager?.activeNetwork
        val capabilities = active?.let(manager::getNetworkCapabilities)
        internetAvailable = capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        networkTransport = when {
            capabilities == null -> "Unavailable"
            capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other network"
        }
    }

    fun startTracking(context: Context) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            requestLocationPermission?.invoke() ?: run { feedback = "Allow location permission to start tracking" }
            return
        }
        context.getSharedPreferences(LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
            .edit().putBoolean(LocationTrackingService.TRACKING_ENABLED, true).apply()
        LocationTrackingService.start(context)
        trackingActive = true
        feedback = "Location tracking started"
    }

    fun stopTracking(context: Context) {
        context.getSharedPreferences(LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
            .edit().putBoolean(LocationTrackingService.TRACKING_ENABLED, false).apply()
        LocationTrackingService.stop(context)
        trackingActive = false
        feedback = "Location tracking stopped"
    }

    fun regeneratePairingCode() {
        val context = appContext ?: return
        pairingDisplay = RovynServiceLocator.get(context).api.refreshPairingCode()
        feedback = "A new one-time pairing code was generated"
    }

    fun updateLocation(location: LatestLocation?) {
        latestLocation = location
        lastSyncSeconds = location?.let { ((System.currentTimeMillis() - it.timeMillis).coerceAtLeast(0L) / 1000L).toInt() } ?: 0
    }

    fun updateTrips(rows: List<TripEntity>) {
        val time = SimpleDateFormat("HH:mm", Locale.getDefault())
        val day = SimpleDateFormat("EEE · d MMM", Locale.getDefault())
        trips = rows.map { row ->
            val start = Date(row.startTimeMillis)
            val end = Date(row.endTimeMillis)
            val duration = (row.durationMillis / 60_000L).toInt()
            CarTrip(
                id = "${row.startTimeMillis}",
                dayGroup = day.format(start),
                timeRange = "${time.format(start)} – ${time.format(end)}",
                from = "Recorded start",
                to = if (row.endUncertain) "End not confirmed" else "Recorded end",
                distanceKm = row.distanceMeters / 1000.0,
                durationMinutes = duration,
                avgSpeed = if (row.durationMillis > 0) (row.distanceMeters / (row.durationMillis / 1000.0) * 3.6).toInt() else 0,
                maxSpeed = (row.maxSpeedMps * 3.6).toInt(),
                movingTime = "${row.movingMillis / 60_000L}m ${(row.movingMillis / 1000L) % 60L}s",
                gpsSamples = row.pointCount,
                timeline = listOf(
                    com.rovyn.car.data.CarTripPoint("Trip started", if (row.startUncertain) "Start boundary uncertain" else "Start observed", time.format(start)),
                    com.rovyn.car.data.CarTripPoint("Trip ended", if (row.endUncertain) "Recording ended before a stop was confirmed" else "Stationary boundary observed", time.format(end), true)
                )
            )
        }
    }

    fun selectProfile(profile: String) {
        trackingProfile = profile
        val context = appContext
        if (context == null) {
            feedback = "Tracking service is not ready"
            return
        }
        context.getSharedPreferences(LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
            .edit().putString(LocationTrackingService.TRACKING_PROFILE, profile).apply()
        if (trackingActive) {
            LocationTrackingService.stop(context)
            LocationTrackingService.start(context)
        }
        feedback = "Tracking profile set to $profile"
    }

    fun saveVehicleName() {
        val name = vehicleName.trim().take(40).ifBlank { "My vehicle" }
        vehicleName = name
        appContext?.getSharedPreferences(LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
            ?.edit()?.putString(LocationTrackingService.VEHICLE_NAME, name)?.apply()
        feedback = "Car name saved"
    }

    fun toggleAutoTripDetection() {
        automaticTripDetection = !automaticTripDetection
        appContext?.getSharedPreferences(LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(LocationTrackingService.AUTO_TRIPS, automaticTripDetection)?.apply()
        feedback = if (automaticTripDetection) "Automatic trip detection enabled" else "Automatic trip detection disabled"
    }

    fun toggleTheme() {
        darkTheme = !darkTheme
    }

    fun toggleSort() {
        sortNewest = !sortNewest
    }

}

@Composable
fun rememberCarAppState(): CarAppState = remember { CarAppState() }
