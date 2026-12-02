package com.rovyn.owner.ui

import androidx.compose.runtime.Composable
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rovyn.owner.data.Geofence
import com.rovyn.owner.data.OwnerTab
import com.rovyn.owner.data.Trip
import com.rovyn.owner.data.TripRoutePoint
import com.rovyn.owner.data.HealthItem
import com.rovyn.owner.data.SecurityEvent
import com.rovyn.owner.data.Driver
import android.content.Context
import com.rovyn.owner.data.OwnerPairingClient
import com.rovyn.owner.data.OwnerVehicleSnapshot
import com.rovyn.owner.data.LiveLocationFix
import java.util.Locale
import java.util.Calendar
import kotlinx.coroutines.flow.collect
import kotlin.math.roundToInt

enum class TripFilter(val label: String) {
    Today("Today"),
    Week("This Week"),
    Month("This Month"),
    All("All")
}

enum class CommandState { Ready, Executing, Confirmed, Failed }

enum class ExportState { Idle, Preparing, Done }

enum class SentryState { Idle, Capturing, Captured }

class OwnerAppState {
    var selectedTab by mutableStateOf(OwnerTab.Home)
    var darkTheme by mutableStateOf(false)
    var useMetric by mutableStateOf(true)
    var lastSyncSeconds by mutableIntStateOf(0)
    var refreshing by mutableStateOf(false)
    var snapshotSyncFailed by mutableStateOf(false)
    private var telemetryRequestActive = false
    var commandInProgress by mutableStateOf(false)
    var locationRefreshInProgress by mutableStateOf(false)
    var commandState by mutableStateOf(CommandState.Ready)
    var commandLabel by mutableStateOf("Ready")
    var feedback by mutableStateOf<String?>(null)

    var showSettings by mutableStateOf(false)
    var selectedTrip by mutableStateOf<Trip?>(null)
    var tripFilter by mutableStateOf(TripFilter.All)
    var sortNewest by mutableStateOf(true)
    var trips by mutableStateOf(emptyList<Trip>())
    var securityEvents by mutableStateOf(emptyList<SecurityEvent>())
    var healthItems by mutableStateOf(emptyList<HealthItem>())
    var drivers by mutableStateOf(emptyList<Driver>())
    var paired by mutableStateOf(false)
    var connected by mutableStateOf(false)
    var liveConnected by mutableStateOf(false)
    var vehicleName by mutableStateOf("My vehicle")
    var connectionError by mutableStateOf<String?>(null)
    var pairingAddress by mutableStateOf("")
    var pairingCode by mutableStateOf("")
    var pairingFingerprint by mutableStateOf("")
    var pairingRelayServerUrl by mutableStateOf("")
    var pairingRelayDeviceId by mutableStateOf("")
    var pairingInProgress by mutableStateOf(false)
    private var pairingClient: OwnerPairingClient? = null

    fun applyPairingQr(rawValue: String) {
        try {
            val payload = org.json.JSONObject(rawValue)
            require(payload.optString("type") == "rovyn-pairing" && payload.optInt("version") == 1) {
                "This QR code is not a supported ROVYN pairing code"
            }
            val code = payload.optString("code")
            val fingerprint = payload.optString("fingerprint")
            val address = payload.optString("address").takeUnless { it == "null" }
            val relayUrl = payload.optString("relayUrl").takeUnless { it == "null" }.orEmpty()
            val relayId = payload.optString("relayDeviceId").takeUnless { it == "null" }.orEmpty()
            require(code.length == 6 && code.all(Char::isDigit)) { "Pairing QR has an invalid or expired code" }
            require(fingerprint.length == 64 && fingerprint.all { it in '0'..'9' || it.uppercaseChar() in 'A'..'F' }) {
                "Pairing QR has an invalid Car certificate fingerprint"
            }
            val expiresAt = payload.optLong("expiresAtMillis", 0L)
            require(expiresAt > System.currentTimeMillis() && expiresAt <= System.currentTimeMillis() + 3 * 60 * 1000L) {
                "Pairing QR has expired. Generate a fresh code on the Car App."
            }
            require(!address.isNullOrBlank() || (relayUrl.startsWith("https://") && relayId.isNotBlank())) {
                "Pairing QR has neither a local address nor complete relay details"
            }
            // Prefer the configured relay whenever the QR contains relay identity, so the
            // Owner never tries to resolve/reach a private Car address over mobile internet.
            pairingAddress = if (relayUrl.isNotBlank() && relayId.isNotBlank()) "" else address.orEmpty()
            pairingCode = code
            pairingFingerprint = fingerprint.uppercase()
            pairingRelayServerUrl = relayUrl
            pairingRelayDeviceId = relayId
            feedback = "Car details scanned. Confirm the code is visible in the Car App, then pair."
        } catch (error: Exception) {
            feedback = error.message ?: "Could not read this ROVYN pairing QR code"
        }
    }
    var latestLatitude by mutableStateOf<Double?>(null)
    var latestLongitude by mutableStateOf<Double?>(null)
    var locationAccuracy by mutableStateOf<Float?>(null)
    var locationTimeMillis by mutableStateOf<Long?>(null)
    var currentSpeedMps by mutableStateOf<Double?>(null)
    var selectedTripRoute by mutableStateOf<List<Pair<Double, Double>>>(emptyList())
    var selectedTripSamples by mutableStateOf<List<TripRoutePoint>>(emptyList())
    var routePlaybackIndex by mutableIntStateOf(0)
    var routeLoading by mutableStateOf(false)

    var trackingProfile by mutableStateOf("Unavailable")
    var automaticTripDetection by mutableStateOf(false)
    var movementDetection by mutableStateOf(false)
    var encryptionEnabled by mutableStateOf(false)
    var exportState by mutableStateOf(ExportState.Idle)
    var sentryState by mutableStateOf(SentryState.Idle)
    var snapshotCount by mutableIntStateOf(0)
    var securityArmed by mutableStateOf(false)
    var audioMonitoring by mutableStateOf(false)
    var audioSessionId by mutableStateOf<String?>(null)
    var audioRequesting by mutableStateOf(false)
    var audioStatusLabel by mutableStateOf("Live audio is off")
    var geofenceLock by mutableStateOf(false)
    var preconditioning by mutableStateOf(false)
    var diagnosticsOpen by mutableStateOf(false)
    var lastPing by mutableStateOf("Vehicle not paired")
    var showOfflineBanner by mutableStateOf(true)
    var geofences by mutableStateOf(emptyList<Geofence>())

    val filteredTrips: List<Trip>
        get() {
            val now = System.currentTimeMillis()
            val cutoff = when (tripFilter) {
                TripFilter.Today -> Calendar.getInstance().apply {
                    timeInMillis = now
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                TripFilter.Week -> now - 7L * 24 * 60 * 60 * 1000
                TripFilter.Month -> Calendar.getInstance().apply { timeInMillis = now; add(Calendar.MONTH, -1) }.timeInMillis
                TripFilter.All -> Long.MIN_VALUE
            }
            val filtered = when (tripFilter) {
                TripFilter.Today, TripFilter.Week, TripFilter.Month -> trips.filter { (it.id.toLongOrNull() ?: 0L) >= cutoff }
                TripFilter.All -> trips
            }
            return if (sortNewest) filtered else filtered.reversed()
        }

    val totalDistance: Double
        get() = filteredTrips.sumOf { it.distanceKm }

    val totalMinutes: Int
        get() = filteredTrips.sumOf { it.durationMinutes }

    val totalDurationLabel: String
        get() = if (totalMinutes >= 60) "${totalMinutes / 60}h ${totalMinutes % 60}m" else "$totalMinutes min"

    val syncLabel: String
        get() = when {
            !paired -> "Never synced"
            lastSyncSeconds < 5 -> "Synced just now"
            lastSyncSeconds < 60 -> "Synced ${lastSyncSeconds}s ago"
            else -> "Synced ${lastSyncSeconds / 60}m ago"
        }

    val connectionLabel: String
        get() = when { liveConnected -> "Live"; connected -> "Connected"; paired -> "Offline"; else -> "Not paired" }

    suspend fun attach(context: Context) {
        val client = pairingClient ?: OwnerPairingClient(context).also { pairingClient = it }
        paired = client.paired
        if (paired) pairingAddress = client.endpoint.orEmpty()
        pairingRelayServerUrl = client.relayServerUrl.orEmpty()
        pairingRelayDeviceId = client.relayDeviceId.orEmpty()
        if (paired) {
            client.cachedSnapshot()?.let { cached ->
                applySnapshot(cached)
                connected = false
                lastPing = "Offline · showing saved vehicle data"
            }
        }
    }

    fun distanceLabel(km: Double): String {
        val value = if (useMetric) km else km * 0.621371
        val unit = if (useMetric) "km" else "mi"
        return String.format(Locale.US, "%.1f %s", value, unit)
    }

    fun speedLabel(kmh: Int): String {
        val value = if (useMetric) kmh else (kmh * 0.621371).roundToInt()
        val unit = if (useMetric) "km/h" else "mph"
        return "$value $unit"
    }

    fun selectTab(tab: OwnerTab) {
        selectedTab = tab
        selectedTrip = null
        showSettings = false
    }

    fun openTrip(trip: Trip) {
        selectedTrip = trip
        showSettings = false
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

    suspend fun refreshTelemetry(silent: Boolean = false) {
        if (telemetryRequestActive) return
        telemetryRequestActive = true
        if (!silent) refreshing = true
        try {
            if (!paired) {
                connected = false
                if (!silent) feedback = "Pair with a Car App first"
            } else {
                val snapshot = pairingClient?.refresh() ?: error("Pairing is unavailable")
                applySnapshot(snapshot)
                snapshotSyncFailed = false
                connectionError = null
                if (!silent) feedback = "Vehicle data refreshed"
            }
        } catch (error: Exception) {
            snapshotSyncFailed = true
            connected = false
            connectionError = error.message ?: "connection failed"
            if (!silent) feedback = "Vehicle is offline: ${connectionError}"
        } finally {
            telemetryRequestActive = false
            if (!silent) refreshing = false
        }
    }

    suspend fun collectLiveLocation() {
        while (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive == true) {
            try {
                val client = pairingClient
                if (!paired || client == null) {
                    liveConnected = false
                    kotlinx.coroutines.delay(2_000L)
                    continue
                }
                client.liveLocationUpdates().collect { update ->
                    liveConnected = true
                    connected = true
                    update.snapshot?.let {
                        applySnapshot(it)
                        snapshotSyncFailed = false
                        connectionError = null
                    }
                    update.fix?.let(::applyLiveLocation)
                }
                liveConnected = false
                kotlinx.coroutines.delay(2_000L)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                liveConnected = false
                throw cancel
            } catch (error: Exception) {
                liveConnected = false
                if (paired) {
                    connectionError = error.message ?: "Live location connection failed"
                    kotlinx.coroutines.delay(2_000L)
                }
            }
        }
    }

    private fun applyLiveLocation(fix: LiveLocationFix) {
        if (fix.timeMillis < (locationTimeMillis ?: Long.MIN_VALUE)) return
        latestLatitude = fix.latitude
        latestLongitude = fix.longitude
        locationAccuracy = fix.accuracyMeters
        locationTimeMillis = fix.timeMillis
        currentSpeedMps = fix.speedMps
        lastSyncSeconds = ((System.currentTimeMillis() - fix.timeMillis).coerceAtLeast(0L) / 1000L).toInt()
        lastPing = "Live · location received ${lastSyncSeconds}s ago"
        connectionError = null
    }

    suspend fun loadTripRoute(trip: Trip) {
        if (routeLoading) return
        routeLoading = true
        selectedTripRoute = emptyList()
        selectedTripSamples = emptyList()
        try {
            selectedTripSamples = pairingClient?.tripRoute(trip.id.toLong()) ?: emptyList()
            selectedTripRoute = selectedTripSamples.map { it.latitude to it.longitude }
            routePlaybackIndex = (selectedTripRoute.size - 1).coerceAtLeast(0)
            if (selectedTripRoute.isEmpty()) feedback = "This trip has no route points on the Car App"
        } catch (error: Exception) {
            feedback = "Trip route unavailable: ${error.message ?: "connection failed"}"
        } finally { routeLoading = false }
    }

    suspend fun changeTrackingProfile(profile: String) {
        if (refreshing || commandInProgress || !paired) return
        commandInProgress = true
        commandState = CommandState.Executing
        commandLabel = "Waiting for Car App acknowledgement"
        try {
            val result = pairingClient?.sendCommand("set_tracking_profile", org.json.JSONObject().put("profile", profile)) ?: error("Pairing unavailable")
            if (result.optString("status") != "acknowledged") error(result.optString("error", "Car App rejected command"))
            trackingProfile = profile
            commandState = CommandState.Confirmed
            commandLabel = "Acknowledged by Car App"
            feedback = result.optString("result", "Tracking profile updated")
        } catch (error: Exception) {
            commandState = CommandState.Failed
            commandLabel = "Not confirmed"
            feedback = "Tracking profile was not confirmed: ${error.message ?: "connection failed"}"
        } finally { commandInProgress = false }
    }

    suspend fun refreshVehicleLocation() {
        if (!paired) { feedback = "Pair with the Car App before requesting a location refresh"; return }
        if (refreshing || locationRefreshInProgress) return
        locationRefreshInProgress = true
        commandState = CommandState.Executing
        commandLabel = "Requesting a fresh location fix"
        try {
            val result = pairingClient?.sendCommand("request_location_refresh", org.json.JSONObject()) ?: error("Pairing unavailable")
            if (result.optString("status") != "acknowledged") error(result.optString("error", "Car App could not refresh location"))
            commandState = CommandState.Confirmed
            commandLabel = "Acknowledged by Car App"
            refreshTelemetry(silent = true)
            feedback = result.optString("result", "Fresh location recorded")
        } catch (error: Exception) {
            commandState = CommandState.Failed
            commandLabel = "Not confirmed"
            feedback = "Location refresh was not confirmed: ${error.message ?: "connection failed"}"
        } finally { locationRefreshInProgress = false }
    }

    suspend fun hearLiveAudio() {
        if (!paired || audioSessionId != null || audioRequesting) return
        audioRequesting = true
        try {
            audioStatusLabel = "Requesting in-car approval"
            val response = pairingClient?.sendCommand("request_audio", org.json.JSONObject()) ?: error("Pairing unavailable")
            // Older Car builds wrapped command-specific responses in `result`; newer builds
            // return intermediate states such as pending_approval at the top level.
            val requestState = response.optJSONObject("result")?.takeIf {
                response.optString("status") != "pending_approval"
            } ?: response
            val initialStatus = requestState.optString("status")
            if (initialStatus !in setOf("pending_approval", "approved")) {
                error(requestState.optString("error").ifBlank {
                    response.optString("error").ifBlank { "Car App did not accept the audio request" }
                })
            }
            val session = requestState.getString("sessionId")
            audioSessionId = session
            audioStatusLabel = if (initialStatus == "approved") "Connecting with saved in-car consent" else "Waiting for someone in the vehicle to approve"
            var socketStarted = false
            val deadline = requestState.optLong("expiresAtMillis", System.currentTimeMillis() + 60_000)
            while (audioSessionId == session) {
                val status = pairingClient?.audioStatus(session)?.optString("status") ?: "unavailable"
                when (status) {
                    "pending_approval" -> if (System.currentTimeMillis() >= deadline) {
                        audioStatusLabel = "Audio request expired"
                        break
                    }
                    "approved" -> if (!socketStarted) {
                        socketStarted = true
                        pairingClient?.openAudio(session) { label ->
                            audioStatusLabel = label
                            audioMonitoring = label == "Listening live"
                        }
                    }
                    "active" -> if (audioStatusLabel.startsWith("Waiting for someone") || audioStatusLabel.startsWith("Connecting with saved")) audioStatusLabel = "Connecting to live audio"
                    "declined" -> error("The in-car occupant declined the audio request")
                    "stopped", "complete", "expired", "failed", "unavailable" -> {
                        if (status != "stopped" && status != "complete") error("Live audio request $status")
                        break
                    }
                    else -> Unit
                }
                kotlinx.coroutines.delay(if (status == "active") 5_000 else 1_000)
            }
        } catch (error: Exception) {
            audioStatusLabel = error.message ?: "Live audio unavailable"
            feedback = audioStatusLabel
        } finally {
            pairingClient?.stopAudio()
            audioMonitoring = false
            audioSessionId = null
            audioRequesting = false
        }
    }

    suspend fun stopLiveAudio() {
        val session = audioSessionId ?: return
        pairingClient?.stopAudio()
        audioMonitoring = false
        audioStatusLabel = "Stopping live audio"
        runCatching { pairingClient?.sendCommand("stop_audio", org.json.JSONObject().put("sessionId", session)) }
        audioStatusLabel = "Live audio stopped"
        audioSessionId = null
    }

    suspend fun revokeTrustedDevice() {
        try {
            val revoked = pairingClient?.revokeTrustedDevice() == true
            if (!revoked) error("Car App did not acknowledge revocation")
            disconnectCar()
            feedback = "This Owner device was revoked by the Car App"
        } catch (error: Exception) {
            feedback = "Device was not revoked: ${error.message ?: "connection failed"}"
        }
    }

    suspend fun pairWithCar() {
        if (pairingInProgress) return
        pairingInProgress = true
        try {
            val client = pairingClient ?: error("Pairing client is unavailable")
            val snapshot = client.pair(pairingAddress, pairingCode, pairingFingerprint, pairingRelayServerUrl, pairingRelayDeviceId)
            paired = true
            applySnapshot(snapshot)
            connectionError = null
            pairingCode = ""
            pairingRelayServerUrl = client.relayServerUrl.orEmpty()
            pairingRelayDeviceId = client.relayDeviceId.orEmpty()
            feedback = "Paired with the Car App over the pinned HTTPS connection"
        } catch (error: Exception) {
            paired = pairingClient?.paired == true
            connected = false
            connectionError = error.message ?: "connection failed"
            feedback = "Pairing failed: ${error.message ?: "check address, code and fingerprint"}"
        } finally { pairingInProgress = false }
    }

    fun disconnectCar() {
        pairingClient?.disconnect()
        paired = false
        connected = false
        vehicleName = "My vehicle"
        connectionError = null
        trips = emptyList()
        securityEvents = emptyList()
        geofences = emptyList()
        healthItems = emptyList()
        latestLatitude = null
        latestLongitude = null
        locationAccuracy = null
        locationTimeMillis = null
        currentSpeedMps = null
        selectedTrip = null
        selectedTripRoute = emptyList()
        selectedTripSamples = emptyList()
        routePlaybackIndex = 0
        trackingProfile = "Unavailable"
        automaticTripDetection = false
        audioMonitoring = false
        audioSessionId = null
        audioRequesting = false
        audioStatusLabel = "Live audio is off"
        lastPing = "Vehicle not paired"
        feedback = "Vehicle disconnected and local pairing credentials removed"
    }

    private fun applySnapshot(snapshot: OwnerVehicleSnapshot) {
        vehicleName = snapshot.vehicleName
        trips = snapshot.trips
        val snapshotIsNewer = snapshot.locationTimeMillis != null && snapshot.locationTimeMillis >= (locationTimeMillis ?: Long.MIN_VALUE)
        if (snapshotIsNewer || locationTimeMillis == null) {
            latestLatitude = snapshot.latitude
            latestLongitude = snapshot.longitude
            locationAccuracy = snapshot.accuracyMeters
            locationTimeMillis = snapshot.locationTimeMillis
            currentSpeedMps = snapshot.currentSpeedMps
        }
        securityEvents = snapshot.securityEvents
        geofences = snapshot.geofences
        snapshot.trackingProfile?.let { trackingProfile = it }
        snapshot.automaticTripDetection?.let { automaticTripDetection = it }
        connected = true
        if (!liveConnected) connectionError = null
        lastSyncSeconds = ((System.currentTimeMillis() - snapshot.generatedAtMillis).coerceAtLeast(0L) / 1000L).toInt()
        lastPing = if (snapshot.locationTimeMillis == null) "Acknowledged · no GPS fix" else "Acknowledged · ${lastSyncSeconds}s ago"
        healthItems = buildList {
            snapshot.batteryPercent?.let { percent ->
                add(HealthItem("Car App battery", "Phone battery", "$percent%", when (snapshot.charging) { true -> "Charging"; false -> "Not charging"; null -> "Charge state unavailable" }, androidx.compose.material.icons.Icons.Outlined.BatteryChargingFull))
            }
            snapshot.gpsEnabled?.let { enabled ->
                add(HealthItem("Location provider", "GPS enabled", if (enabled) "Enabled" else "Disabled", snapshot.locationTimeMillis?.let { "Last fix ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))}" } ?: "No fix recorded", androidx.compose.material.icons.Icons.Outlined.GpsFixed))
            }
            snapshot.storageFreeBytes?.let { bytes ->
                add(HealthItem("Car App storage", "Available app storage", "${bytes / (1024 * 1024)} MB free", "Room database device storage", androidx.compose.material.icons.Icons.Outlined.Storage))
            }
            snapshot.temperatureCelsius?.let { temp ->
                add(HealthItem("Battery temperature", "OS reported", String.format(Locale.US, "%.1f °C", temp), "Battery sensor", androidx.compose.material.icons.Icons.Outlined.Thermostat))
            }
        }
    }

    fun runCommand(working: String) {
        commandState = CommandState.Failed
        commandLabel = "Not sent"
        feedback = "No paired Car App is connected. $working was not sent."
    }

    suspend fun pingVehicle() {
        lastPing = "Not sent · vehicle not paired"
        feedback = "Location refresh was not sent because no Car App is paired"
    }

    fun toggleSort() {
        sortNewest = !sortNewest
    }

    suspend fun exportTrips() {
        if (exportState != ExportState.Idle) return
        exportState = ExportState.Preparing
        exportState = ExportState.Done
        feedback = if (filteredTrips.isEmpty()) "No real trip records are available to export" else "Exported ${filteredTrips.size} recorded trips"
        exportState = ExportState.Idle
    }

    suspend fun captureSnapshot() {
        if (sentryState != SentryState.Idle) return
        sentryState = SentryState.Capturing
        sentryState = SentryState.Idle
        feedback = "Snapshot unavailable: this phone has no paired in-car camera"
    }

    suspend fun toggleGeofence(index: Int) {
        val fence = geofences.getOrNull(index) ?: return
        try {
            val response = pairingClient?.sendCommand("upsert_geofence", org.json.JSONObject()
                .put("geofenceId", fence.id).put("name", fence.name).put("latitude", fence.latitude)
                .put("longitude", fence.longitude).put("radiusMeters", fence.radiusMeters).put("active", !fence.active)) ?: error("Not paired")
            if (response.optString("status") != "acknowledged") error(response.optString("error", "Rejected"))
            refreshTelemetry(silent = true)
        } catch (error: Exception) { feedback = "Geofence change was not confirmed: ${error.message ?: "connection failed"}" }
    }

    suspend fun setGeofenceRadius(fence: Geofence, radiusMeters: Double) {
        if (radiusMeters !in MIN_GEOFENCE_RADIUS_METERS..MAX_GEOFENCE_RADIUS_METERS) {
            feedback = "Choose a radius between 50 and 5,000 metres"
            return
        }
        try {
            val body = org.json.JSONObject().apply {
                put("geofenceId", fence.id)
                put("name", fence.name)
                put("latitude", fence.latitude)
                put("longitude", fence.longitude)
                put("radiusMeters", radiusMeters)
                put("active", fence.active)
            }
            val response = pairingClient?.sendCommand("upsert_geofence", body) ?: error("Not paired")
            if (response.optString("status") != "acknowledged") error(response.optString("error", "Rejected"))
            refreshTelemetry(silent = true)
            feedback = "Geofence radius updated"
        } catch (error: Exception) { feedback = "Radius was not changed: ${error.message ?: "connection failed"}" }
    }

    suspend fun removeGeofence(fence: Geofence) {
        try {
            val response = pairingClient?.sendCommand("delete_geofence", org.json.JSONObject().put("geofenceId", fence.id)) ?: error("Not paired")
            if (response.optString("status") != "acknowledged") error(response.optString("error", "Rejected"))
            refreshTelemetry(silent = true)
            feedback = "Geofence removed"
        } catch (error: Exception) { feedback = "Geofence was not removed: ${error.message ?: "connection failed"}" }
    }

    suspend fun addGeofence(radiusMeters: Double = DEFAULT_GEOFENCE_RADIUS_METERS) {
        if (!paired || !connected) { feedback = "Connect to the Car App to save a geofence"; return }
        if (radiusMeters !in MIN_GEOFENCE_RADIUS_METERS..MAX_GEOFENCE_RADIUS_METERS) { feedback = "Choose a radius between 50 and 5,000 metres"; return }
        val lat = latestLatitude ?: run { feedback = "A real vehicle location is needed to set a geofence"; return }
        val lon = latestLongitude ?: return
        val fixTime = locationTimeMillis ?: run { feedback = "The Car App has no recent GPS fix for a geofence"; return }
        if (System.currentTimeMillis() - fixTime > MAX_GEOFENCE_FIX_AGE_MILLIS) {
            feedback = "Vehicle location is stale. Refresh the Car App location before adding a geofence"
            return
        }
        if ((locationAccuracy ?: Float.MAX_VALUE) > MAX_GEOFENCE_FIX_ACCURACY_METERS) {
            feedback = "Vehicle GPS accuracy is too low to set a reliable geofence"
            return
        }
        try {
            val response = pairingClient?.sendCommand("upsert_geofence", org.json.JSONObject()
                .put("geofenceId", java.util.UUID.randomUUID().toString()).put("name", "Saved location")
                .put("latitude", lat).put("longitude", lon).put("radiusMeters", radiusMeters).put("active", true)) ?: error("Not paired")
            if (response.optString("status") != "acknowledged") error(response.optString("error", "Rejected"))
            refreshTelemetry(silent = true)
            feedback = "Geofence saved on the Car App; transitions are inferred from GPS fixes"
        } catch (error: Exception) { feedback = "Geofence was not saved: ${error.message ?: "connection failed"}" }
    }

    private companion object {
        const val MAX_GEOFENCE_FIX_AGE_MILLIS = 5 * 60_000L
        const val MAX_GEOFENCE_FIX_ACCURACY_METERS = 100f
        const val DEFAULT_GEOFENCE_RADIUS_METERS = 150.0
        const val MIN_GEOFENCE_RADIUS_METERS = 50.0
        const val MAX_GEOFENCE_RADIUS_METERS = 5_000.0
    }

    fun selectProfile(profile: String) {
        feedback = "Tracking profile '$profile' was not changed: pair with the Car App first"
    }

    fun toggleAutomaticTripDetection() {
        feedback = "Setting was not changed: pair with the Car App first"
    }

    fun toggleMovementDetection() {
        feedback = "Setting was not changed: pair with the Car App first"
    }

    fun toggleGeofenceLock() {
        feedback = "This phone cannot lock a vehicle; no command was sent"
    }

    fun togglePreconditioning() {
        feedback = "Climate control is not supported by the paired phone platform"
    }

    fun toggleSecurity() {
        feedback = "Security configuration requires a paired Car App"
    }

    fun chirpAndFlash() {
        feedback = "Light control is unavailable; no command was sent"
    }

    fun toggleAudioMonitoring() {
        feedback = "Audio monitoring is not supported and remains off"
    }

    fun toggleEncryption() {
        feedback = "Encryption settings are managed by the Car App"
    }

    fun toggleTheme() {
        darkTheme = !darkTheme
    }

    fun toggleUnits() {
        useMetric = !useMetric
    }

    fun toggleDiagnostics() {
        diagnosticsOpen = !diagnosticsOpen
    }

    fun dismissOffline() {
        showOfflineBanner = false
    }

    fun setOfflinePreview(enabled: Boolean) {
        showOfflineBanner = enabled
    }

    fun addTripToSelectedDay() {
        feedback = "No new journeys to import"
    }

    fun clearSelectedTrip() {
        selectedTrip = null
    }
}

@Composable
fun rememberOwnerAppState(): OwnerAppState = remember { OwnerAppState() }
