package com.rovyn.owner.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rovyn.owner.data.EventSeverity
import com.rovyn.owner.data.Geofence
import com.rovyn.owner.data.HealthItem
import com.rovyn.owner.data.OwnerTab
import com.rovyn.owner.data.SecurityEvent
import com.rovyn.owner.data.Trip
import com.rovyn.owner.ui.theme.RovynType
import com.rovyn.owner.ui.theme.rovynPalette
import kotlinx.coroutines.launch
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode

private fun ownerCoordinates(state: OwnerAppState): String? = if (state.latestLatitude != null && state.latestLongitude != null) "${state.latestLatitude},${state.latestLongitude}" else null

private fun OwnerAppState.locationStatus(nowMillis: Long = System.currentTimeMillis()): Pair<String, Boolean> {
    val fixTime = locationTimeMillis ?: return "No vehicle location" to false
    val ageMillis = (nowMillis - fixTime).coerceAtLeast(0L)
    val ageSeconds = ageMillis / 1_000L
    val age = when {
        ageSeconds < 60 -> "${ageSeconds}s ago"
        ageSeconds < 3_600 -> "${ageSeconds / 60}m ago"
        ageSeconds < 86_400 -> "${ageSeconds / 3_600}h ago"
        else -> "${ageSeconds / 86_400}d ago"
    }
    val live = connected && ageMillis < 30_000L
    return when {
        live -> "Live location" to true
        ageMillis < 30_000L -> "Last fix · just now" to false
        ageMillis < 300_000L -> "Delayed · $age" to false
        else -> "Stale · $age" to false
    }
}

@Composable
fun OwnerHomeScreen(
    state: OwnerAppState,
    onOpenTrips: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = rovynPalette
    val scope = rememberCoroutineScope()
    val recentTrip = state.trips.firstOrNull()
    val battery = state.healthItems.firstOrNull { it.title.contains("battery", ignoreCase = true) }
    val speedIsFresh = state.connected && state.locationTimeMillis?.let { System.currentTimeMillis() - it in 0..30_000L } == true
    val (locationLabel, liveLocation) = state.locationStatus()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            RovynCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(state.vehicleName, style = RovynType.headline, color = p.text)
                        Spacer(Modifier.height(4.dp))
                        Text(if (state.connected) "Updated ${state.lastSyncSeconds}s ago" else state.connectionError ?: "Vehicle data is unavailable", style = RovynType.bodySmall, color = p.textDim)
                    }
                    StatusPill(state.connectionLabel, live = state.connected, container = p.park, contentColor = p.forest)
                }
                if (battery != null) {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.BatteryChargingFull, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("${battery.value}${if (battery.note == "Charging") " · Charging" else ""}", style = RovynType.body, color = p.text)
                    }
                }
                Spacer(Modifier.height(10.dp))
                val speedText = state.currentSpeedMps?.let { state.speedLabel((it * 3.6).toInt()) } ?: "Unavailable"
                Text(
                    "${if (speedIsFresh) "Current speed" else "Last recorded speed"} · $speedText",
                    style = RovynType.bodySmall,
                    color = p.textDim
                )
            }
        }

        item {
            RovynCard {
                Text("Live sound", style = RovynType.title, color = p.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (!state.paired) "Pair your vehicle to use live sound."
                    else "${state.audioStatusLabel} · in-car approval required",
                    style = RovynType.bodySmall,
                    color = p.textDim
                )
                Spacer(Modifier.height(10.dp))
                PrimaryAction(
                    text = when {
                        state.audioMonitoring -> "Stop listening"
                        state.audioRequesting -> "Waiting for in-car approval…"
                        else -> "Hear live sound"
                    },
                    icon = Icons.AutoMirrored.Outlined.VolumeOff,
                    enabled = state.paired && (!state.audioRequesting || state.audioSessionId != null)
                ) {
                    if (state.audioSessionId != null) scope.launch { state.stopLiveAudio() }
                    else if (!state.audioRequesting) scope.launch { state.hearLiveAudio() }
                }
            }
        }

        item {
            RovynCard(contentPadding = 0.dp) {
                Box(Modifier.fillMaxWidth().height(250.dp)) {
                    StylizedMap(Modifier.fillMaxSize(), latitude = state.latestLatitude, longitude = state.latestLongitude)
                    StatusPill(
                        locationLabel,
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                        live = liveLocation,
                        container = p.card.copy(alpha = 0.94f)
                    )
                    androidx.compose.material3.IconButton(
                        enabled = !state.refreshing && !state.locationRefreshInProgress,
                        onClick = { if (!state.refreshing) scope.launch { state.refreshVehicleLocation() } },
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).background(p.card.copy(alpha = 0.94f), CircleShape)
                    ) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh vehicle data", tint = p.forest) }
                }
            }
        }

        if (recentTrip != null) {
            item {
                RovynCard(onClick = { state.openTrip(recentTrip) }) {
                    SectionLabel(text = "Recent trip", trailing = { ArrowText("All trips", onClick = onOpenTrips) })
                    Spacer(Modifier.height(8.dp))
                    Text("${state.distanceLabel(recentTrip.distanceKm)} · ${recentTrip.durationLabel}", style = RovynType.title, color = p.text)
                    Spacer(Modifier.height(3.dp))
                    Text(recentTrip.dateLabel, style = RovynType.bodySmall, color = p.textDim)
                }
            }
        } else {
            item {
                RovynCard {
                    Text(if (state.paired) "No trips received yet" else "Connect your Car App", style = RovynType.title, color = p.text)
                    Spacer(Modifier.height(4.dp))
                    Text(if (state.paired) "Recorded journeys will appear here." else "Pair the vehicle to see its location and trips.", style = RovynType.bodySmall, color = p.textDim)
                    if (!state.paired) {
                        Spacer(Modifier.height(10.dp))
                        SecondaryAction("Open pairing settings", icon = Icons.Outlined.Key, onClick = { state.openSettings() })
                    }
                }
            }
        }
    }
}
@Composable
fun OwnerMapScreen(state: OwnerAppState, modifier: Modifier = Modifier) {
    val p = rovynPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val coords = ownerCoordinates(state)
    val (locationLabel, liveLocation) = state.locationStatus()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            RovynCard(contentPadding = 0.dp) {
                Box(Modifier.fillMaxWidth().height(390.dp)) {
                    StylizedMap(Modifier.fillMaxSize(), latitude = state.latestLatitude, longitude = state.latestLongitude)
                    StatusPill(
                        locationLabel,
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                        live = liveLocation,
                        container = p.card.copy(alpha = 0.94f)
                    )
                    androidx.compose.material3.IconButton(
                        enabled = !state.refreshing && !state.locationRefreshInProgress,
                        onClick = { if (!state.refreshing) scope.launch { state.refreshVehicleLocation() } },
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).background(p.card.copy(alpha = 0.94f), CircleShape)
                    ) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh vehicle data", tint = p.forest) }
                }
            }
        }

        item {
            RovynCard {
                Text("Vehicle location", style = RovynType.title, color = p.text)
                Spacer(Modifier.height(8.dp))
                Text(
                    state.locationTimeMillis?.let { "Accuracy ±${state.locationAccuracy?.toInt() ?: 0} m · ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))}" }
                        ?: "A location will appear when the Car App records a GPS fix.",
                    style = RovynType.bodySmall,
                    color = p.textDim
                )
                if (coords != null) {
                    Spacer(Modifier.height(12.dp))
                    PrimaryAction("Directions to vehicle", icon = Icons.Outlined.NearMe) {
                        openDirections(context, coords) { state.feedback = it }
                    }
                } else if (!state.paired) {
                    Spacer(Modifier.height(12.dp))
                    SecondaryAction("Pair Car App", icon = Icons.Outlined.Key, onClick = { state.openSettings() })
                }
            }
        }
    }
}
@Composable
fun OwnerTripsScreen(state: OwnerAppState, modifier: Modifier = Modifier) {
    val p = rovynPalette
    val scope = rememberCoroutineScope()
    val groups = state.filteredTrips.groupBy { it.dayGroup }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            RovynCard {
                Text("Trip history", style = RovynType.title, color = p.text)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Distance", style = RovynType.bodySmall, color = p.textDim)
                        Text(state.distanceLabel(state.totalDistance), style = RovynType.monoLarge, color = p.text)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Time on the road", style = RovynType.bodySmall, color = p.textDim)
                        Text(state.totalDurationLabel, style = RovynType.monoLarge, color = p.text)
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TripFilter.values().forEach { filter ->
                    ChoicePill(label = filter.label, selected = state.tripFilter == filter, onClick = { state.tripFilter = filter })
                }
            }
        }

        if (state.filteredTrips.isEmpty()) {
            item {
                RovynCard {
                    Text(if (state.paired) "No trips in this period" else "No vehicle trips yet", style = RovynType.title, color = p.text)
                    Spacer(Modifier.height(4.dp))
                    Text(if (state.paired) "Recorded journeys will appear after the Car App sends them." else "Pair a Car App to receive recorded journeys.", style = RovynType.bodySmall, color = p.textDim)
                    Spacer(Modifier.height(10.dp))
                    if (state.paired) {
                        SecondaryAction("Refresh trip history", icon = Icons.Outlined.Refresh, onClick = { scope.launch { state.refreshTelemetry() } })
                    } else {
                        SecondaryAction("Pair Car App", icon = Icons.Outlined.Key, onClick = { state.openSettings() })
                    }
                }
            }
        } else {
            groups.forEach { (day, trips) ->
                item(key = "header-$day") { SectionLabel(day) }
                items(items = trips, key = { it.id }) { trip ->
                    TripCard(state = state, trip = trip, onClick = { state.openTrip(trip) })
                }
            }
        }
    }
}
@Composable
fun OwnerSecurityScreen(state: OwnerAppState, modifier: Modifier = Modifier) {
    val p = rovynPalette
    val scope = rememberCoroutineScope()
    var radiusDialogVisible by remember { mutableStateOf(false) }
    var radiusInput by remember { mutableStateOf("150") }
    var editingFence by remember { mutableStateOf<Geofence?>(null) }
    var removingFence by remember { mutableStateOf<Geofence?>(null) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            RovynCard {
                Text("Security events", style = RovynType.title, color = p.text)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (state.securityEvents.isEmpty()) "The Car App is not sending security events yet." else "Events reported by the Car App.",
                    style = RovynType.bodySmall,
                    color = p.textDim
                )
            }
        }
        item {
            RovynCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Geofences", style = RovynType.title, color = p.text, modifier = Modifier.weight(1f))
                    SecondaryAction("Add here", icon = Icons.Outlined.Add) {
                        editingFence = null
                        radiusInput = "150"
                        radiusDialogVisible = true
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (state.geofences.isEmpty()) Text("Set a custom radius around the latest vehicle fix.", style = RovynType.bodySmall, color = p.textDim)
                state.geofences.forEachIndexed { index, fence ->
                    GeofenceCard(
                        fence = fence,
                        onCheckedChange = { enabled -> scope.launch { if (enabled != fence.active) state.toggleGeofence(index) } },
                        onEditRadius = {
                            editingFence = fence
                            radiusInput = fence.radiusMeters.toInt().toString()
                            radiusDialogVisible = true
                        },
                        onRemove = { removingFence = fence }
                    )
                }
            }
        }
        if (state.securityEvents.isNotEmpty()) {
            item {
                RovynCard {
                    state.securityEvents.forEachIndexed { index, event ->
                        SecurityEventRow(event, showDivider = index != state.securityEvents.lastIndex)
                    }
                }
            }
        } else if (!state.paired) {
            item {
                RovynCard {
                    Text("Connect your Car App to receive security updates.", style = RovynType.bodySmall, color = p.textDim)
                    Spacer(Modifier.height(10.dp))
                    SecondaryAction("Pair Car App", icon = Icons.Outlined.Key, onClick = { state.openSettings() })
                }
            }
        }
    }
    if (radiusDialogVisible) {
        val currentFence = editingFence
        AlertDialog(
            onDismissRequest = { radiusDialogVisible = false },
            title = { Text(if (currentFence == null) "Add geofence" else "Change geofence radius") },
            text = {
                Column {
                    Text(if (currentFence == null) "A boundary will be centered on the latest vehicle GPS fix." else currentFence.name, style = RovynType.bodySmall, color = p.textDim)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = radiusInput,
                        onValueChange = { radiusInput = it.filter(Char::isDigit).take(4) },
                        singleLine = true,
                        label = { Text("Radius in metres") },
                        supportingText = { Text("Choose 50–5,000 m") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val radius = radiusInput.toDoubleOrNull()
                    if (radius == null || radius !in 50.0..5_000.0) {
                        state.feedback = "Choose a radius between 50 and 5,000 metres"
                    } else {
                        radiusDialogVisible = false
                        scope.launch {
                            if (currentFence == null) state.addGeofence(radius)
                            else state.setGeofenceRadius(currentFence, radius)
                        }
                    }
                }) { Text(if (currentFence == null) "Add" else "Save") }
            },
            dismissButton = { TextButton(onClick = { radiusDialogVisible = false }) { Text("Cancel") } }
        )
    }
    removingFence?.let { fence ->
        AlertDialog(
            onDismissRequest = { removingFence = null },
            title = { Text("Remove geofence?") },
            text = { Text("${fence.name} will stop monitoring future entries and exits. Existing security events stay in history.") },
            confirmButton = {
                TextButton(onClick = {
                    removingFence = null
                    scope.launch { state.removeGeofence(fence) }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removingFence = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun OwnerVehicleScreen(state: OwnerAppState, modifier: Modifier = Modifier) {
    val p = rovynPalette
    val now = System.currentTimeMillis()
    val speedFresh = state.connected && state.locationTimeMillis?.let { now - it in 0..30_000L } == true
    val currentSpeed = state.currentSpeedMps?.let { state.speedLabel((it * 3.6).toInt()) }
    val maxSpeed = state.trips.maxOfOrNull { it.maxSpeed }
    val minSpeed = state.trips.mapNotNull { it.minSpeed }.minOrNull()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            RovynCard {
                Text("Vehicle speed", style = RovynType.title, color = p.text)
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SpeedMetric("Current", if (currentSpeed == null) "Unavailable" else currentSpeed,
                        if (currentSpeed == null) "No speed fix" else if (speedFresh) "Live location" else "Last recorded", Modifier.weight(1f))
                    SpeedMetric("Trip max", maxSpeed?.let(state::speedLabel) ?: "Unavailable",
                        if (maxSpeed == null) "No trip data" else "Saved trips", Modifier.weight(1f))
                    SpeedMetric("Trip min", minSpeed?.let(state::speedLabel) ?: "Unavailable",
                        if (minSpeed == null) "No trip data" else "Saved trips", Modifier.weight(1f))
                }
            }
        }
        item {
            RovynCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Vehicle health", style = RovynType.title, color = p.text)
                        Spacer(Modifier.height(4.dp))
                        Text(state.connectionLabel, style = RovynType.bodySmall, color = p.textDim)
                    }
                    StatusPill(state.connectionLabel, live = state.connected, container = p.park, contentColor = p.forest)
                }
                Spacer(Modifier.height(10.dp))
                if (state.healthItems.isEmpty()) {
                    Text(
                        if (state.paired) "Health details have not been received." else "Pair a Car App to see available phone health details.",
                        style = RovynType.bodySmall,
                        color = p.textDim
                    )
                } else {
                    state.healthItems.forEach { HealthRow(it) }
                }
            }
        }
    }
}

@Composable
private fun SpeedMetric(title: String, value: String, detail: String, modifier: Modifier = Modifier) {
    val p = rovynPalette
    Column(modifier) {
        Text(title, style = RovynType.bodySmall, color = p.textDim)
        Spacer(Modifier.height(5.dp))
        Text(value, style = RovynType.label, color = p.text)
        Spacer(Modifier.height(3.dp))
        Text(detail, style = RovynType.label.copy(fontSize = 12.sp), color = p.textDim)
    }
}
@Composable
fun OwnerTripDetailScreen(
    state: OwnerAppState,
    trip: Trip,
    modifier: Modifier = Modifier
) {
    val p = rovynPalette
    val context = LocalContext.current
    LaunchedEffect(trip.id) { state.loadTripRoute(trip) }
    val observedSpeeds = state.selectedTripSamples.mapNotNull { it.speedMps }.filter { it.isFinite() && it >= 0.0 }
    val estimatedSpeeds = state.selectedTripSamples.zipWithNext().mapNotNull { (a, b) ->
        val seconds = (b.timeMillis - a.timeMillis) / 1000.0
        if (seconds <= 0.0) null else ownerDistanceMeters(a.latitude, a.longitude, b.latitude, b.longitude) / seconds
    }
    val tripSpeeds = if (observedSpeeds.isNotEmpty()) observedSpeeds else estimatedSpeeds
    val minimumSpeed = tripSpeeds.minOrNull()
    val speedSource = if (observedSpeeds.isNotEmpty()) "Recorded by Android location" else "Estimated from recorded route"
    val elevationSamples = state.selectedTripSamples.mapNotNull { it.altitudeMeters?.takeIf(Double::isFinite) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Box(Modifier.fillMaxWidth().aspectRatio(1.55f)) {
                OsmMap(Modifier.fillMaxSize(), state.selectedTripRoute.getOrNull(state.routePlaybackIndex)?.first, state.selectedTripRoute.getOrNull(state.routePlaybackIndex)?.second,
                    emptyMessage = if (state.routeLoading) "Loading recorded route…" else "No route points were recorded for this trip",
                    routePoints = state.selectedTripRoute, playbackIndex = state.routePlaybackIndex)
            }
        }

        if (state.selectedTripRoute.size > 1) {
            item {
                RovynCard {
                    Text("Route playback · ${state.routePlaybackIndex + 1} of ${state.selectedTripRoute.size}", style = RovynType.bodySmall, color = p.textDim)
                    Slider(value = state.routePlaybackIndex.toFloat(), onValueChange = { state.routePlaybackIndex = it.toInt().coerceIn(0, state.selectedTripRoute.lastIndex) }, valueRange = 0f..state.selectedTripRoute.lastIndex.toFloat())
                }
            }
        }

        item {
            RovynCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Distance", style = RovynType.bodySmall, color = p.textDim)
                        Text(state.distanceLabel(trip.distanceKm), style = RovynType.monoLarge, color = p.text)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Duration", style = RovynType.bodySmall, color = p.textDim)
                        Text("${trip.durationMinutes} min", style = RovynType.monoLarge, color = p.text)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Column {
                    Text("Average speed", style = RovynType.bodySmall, color = p.textDim)
                    Text(state.speedLabel(trip.avgSpeed), style = RovynType.monoLarge, color = p.text)
                }
            }
        }

        item {
            RovynCard {
                SectionLabel("Trip timeline")
                Spacer(Modifier.height(10.dp))
                trip.timeline.forEachIndexed { index, point ->
                    TimelinePoint(
                        title = point.title,
                        detail = point.detail,
                        time = point.time,
                        highlight = point.highlight,
                        isLast = index == trip.timeline.lastIndex
                    )
                }
            }
        }

        item {
            RovynCard {
                SectionLabel("Trip details")
                Spacer(Modifier.height(4.dp))
                DetailRow("Maximum speed", state.speedLabel(trip.maxSpeed), "${speedSource} · trip summary")
                DetailRow("Minimum speed", minimumSpeed?.let { state.speedLabel((it * 3.6).toInt()) } ?: "Unavailable", speedSource)
                DetailRow("Moving time", trip.movingTime, "Excludes stationary segments")
            }
        }

        item {
            RovynCard {
                SectionLabel("Trip elevation")
                Spacer(Modifier.height(4.dp))
                if (elevationSamples.size >= 2) {
                    val stride = (elevationSamples.size / 80).coerceAtLeast(1)
                    Sparkline(
                        values = elevationSamples.filterIndexed { i, _ -> i % stride == 0 || i == elevationSamples.lastIndex }.map { it.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(72.dp),
                        lineColor = p.accent
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Low ${elevationSamples.minOrNull()!!.toInt()} m", style = RovynType.bodySmall, color = p.textDim)
                        Text("High ${elevationSamples.maxOrNull()!!.toInt()} m", style = RovynType.bodySmall, color = p.textDim)
                    }
                } else {
                    Text("Altitude was not available in the recorded GPS points for this trip.", style = RovynType.bodySmall, color = p.textDim)
                }
            }
        }

        item {
            PrimaryAction("Share trip log", icon = Icons.Outlined.Share) {
                shareTrip(context, trip, state)
            }
        }
    }
}

private fun ownerDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val earthRadiusMeters = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
        kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
        kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
    return 2 * earthRadiusMeters * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
}

@Composable
fun OwnerSettingsScreen(state: OwnerAppState, modifier: Modifier = Modifier) {
    val p = rovynPalette
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showManualPairing by remember { mutableStateOf(false) }
    val scannerOptions = remember {
        GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
    }
    val codeScanner = remember(context, scannerOptions) { GmsBarcodeScanning.getClient(context, scannerOptions) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsCard("Vehicle connection") {
                DetailRow(
                    "Status",
                    state.connectionLabel,
                    if (state.connected) "Updated ${state.lastSyncSeconds}s ago" else state.connectionError ?: "Check that the Car App is running and reachable"
                )
                if (state.paired) {
                    SecondaryAction("Disconnect vehicle", icon = Icons.Outlined.PowerSettingsNew, modifier = Modifier.fillMaxWidth(), onClick = state::disconnectCar)
                    Spacer(Modifier.height(8.dp))
                    SecondaryAction("Revoke this Owner device", icon = Icons.Outlined.Lock, modifier = Modifier.fillMaxWidth(), onClick = { scope.launch { state.revokeTrustedDevice() } })
                } else {
                    Text("Scan the QR code in Car App settings to pair.", style = RovynType.bodySmall, color = p.textDim)
                    Spacer(Modifier.height(8.dp))
                    SecondaryAction("Scan Car App pairing QR", icon = Icons.Outlined.Key, modifier = Modifier.fillMaxWidth()) {
                        codeScanner.startScan()
                            .addOnSuccessListener { barcode ->
                                val raw = barcode.rawValue
                                if (raw.isNullOrBlank()) state.feedback = "The scanned code was empty"
                                else {
                                    state.applyPairingQr(raw)
                                    showManualPairing = false
                                }
                            }
                            .addOnCanceledListener { }
                            .addOnFailureListener { error ->
                                state.feedback = error.localizedMessage ?: "QR scanner unavailable. Check Google Play services and try again."
                            }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { showManualPairing = !showManualPairing }) {
                        Text(if (showManualPairing) "Hide manual details" else "Enter details manually")
                    }
                    if (showManualPairing) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.pairingAddress,
                        onValueChange = { state.pairingAddress = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Car App address") },
                        placeholder = { Text("https://192.168.1.20:8443") }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.pairingCode,
                        onValueChange = { state.pairingCode = it.filter(Char::isDigit).take(6) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        label = { Text("Six-digit code") }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.pairingFingerprint,
                        onValueChange = { state.pairingFingerprint = it.take(256) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Car App security fingerprint") },
                        supportingText = { Text("On the Car App, tap ‘Copy full fingerprint’ and paste it here. Labelled or colon-separated SHA-256 text is also accepted.") }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.pairingRelayServerUrl,
                        onValueChange = { state.pairingRelayServerUrl = it.take(200) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Relay server HTTPS address (remote pairing)") },
                        placeholder = { Text("https://relay.your-domain.com") }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.pairingRelayDeviceId,
                        onValueChange = { state.pairingRelayDeviceId = it.take(80) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Car App relay device ID") }
                    )
                    }
                    Spacer(Modifier.height(8.dp))
                    PrimaryAction(
                        text = if (state.pairingInProgress) "Pairing…" else "Pair with Car App",
                        icon = Icons.Outlined.Key,
                        enabled = !state.pairingInProgress,
                        onClick = { scope.launch { state.pairWithCar() } }
                    )
                }
            }
        }

        if (state.paired) item {
            SettingsCard("Tracking profile") {
                Text("Changes take effect only after the Car App acknowledges them.", style = RovynType.bodySmall, color = p.textDim)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Parked", "Driving", "Low power").forEach { profile ->
                        ChoicePill(profile, state.trackingProfile == profile, onClick = {
                            scope.launch { state.changeTrackingProfile(profile) }
                        }, enabled = !state.commandInProgress)
                    }
                }
                DetailRow("Command status", state.commandLabel, "Authenticated response from Car App")
            }
        }

        item {
            SettingsCard("Appearance") {
                ToggleRow(
                    title = "Dark theme",
                    description = "Reduce screen glare.",
                    checked = state.darkTheme,
                    onCheckedChange = { state.toggleTheme() },
                    icon = if (state.darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode
                )
                ToggleRow(
                    title = "Metric units",
                    description = "Show kilometres and km/h.",
                    checked = state.useMetric,
                    onCheckedChange = { state.toggleUnits() },
                    icon = Icons.Outlined.Speed
                )
            }
        }

        item {
            SettingsCard("Privacy") {
                Text("Vehicle records stay on the Car App. Map tiles load online from OpenStreetMap, which receives the area shown on the map.", style = RovynType.bodySmall, color = p.textDim)
                Spacer(Modifier.height(8.dp))
                Text("No additional runtime permissions are needed on this phone for pairing or viewing vehicle location.", style = RovynType.bodySmall, color = p.textDim)
            }
        }
    }
}
@Composable
private fun TripCard(
    state: OwnerAppState,
    trip: Trip,
    onClick: () -> Unit
) {
    val p = rovynPalette
    RovynCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(trip.title, style = RovynType.label, color = p.accent)
                Spacer(Modifier.height(3.dp))
                Text(trip.dateLabel, style = RovynType.bodySmall, color = p.textDim)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${trip.from} → ${trip.to}",
                    style = RovynType.title,
                    color = p.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = p.olive, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat("Distance", state.distanceLabel(trip.distanceKm), Modifier.weight(1f))
            MiniStat("Time", "${trip.durationMinutes} min", Modifier.weight(1f))
            MiniStat("Avg", state.speedLabel(trip.avgSpeed), Modifier.weight(1f))
        }
    }
}

@Composable
private fun GeofenceCard(
    fence: Geofence,
    onCheckedChange: (Boolean) -> Unit,
    onEditRadius: () -> Unit,
    onRemove: () -> Unit
) {
    val p = rovynPalette
    RovynCard(contentPadding = 16.dp) {
        Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Place, contentDescription = null, tint = p.accent, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(fence.name, style = RovynType.bodySmall, color = p.text)
                }
                Spacer(Modifier.height(3.dp))
                Text(fence.detail, style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
            }
            Spacer(Modifier.width(12.dp))
            RovynSwitch(checked = fence.active, onCheckedChange = onCheckedChange)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onEditRadius) { Text("Change radius") }
            TextButton(onClick = onRemove) { Text("Remove") }
        }
        }
    }
}

@Composable
private fun SecurityEventRow(
    event: SecurityEvent,
    showDivider: Boolean
) {
    val p = rovynPalette
    val badgeColor = when (event.severity) {
        EventSeverity.Info -> p.accent
        EventSeverity.Warning -> p.copper
        EventSeverity.Critical -> p.critical
    }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(9.dp)
                .clip(CircleShape)
                .background(badgeColor)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    event.title,
                    style = RovynType.bodySmall,
                    color = p.text,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    event.badge,
                    container = p.recess,
                    contentColor = badgeColor
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(event.detail, style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
            Spacer(Modifier.height(3.dp))
            Text(event.timestamp, style = RovynType.label, color = p.olive)
        }
    }
    if (showDivider) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.divider))
    }
}

@Composable
private fun HealthRow(item: HealthItem) {
    val p = rovynPalette
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(p.recess),
            contentAlignment = Alignment.Center
        ) {
            Icon(item.icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.title, style = RovynType.bodySmall, color = p.text)
            Text(item.subtitle, style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
            Text(item.note, style = RovynType.label, color = p.olive)
        }
        Spacer(Modifier.width(8.dp))
        Text(item.value, style = RovynType.monoSmall, color = p.text, textAlign = TextAlign.End)
    }
}

@Composable
private fun DirectiveRow(
    title: String,
    detail: String,
    actionLabel: String,
    onClick: () -> Unit,
    actionColor: Color = rovynPalette.accent
) {
    val p = rovynPalette
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = RovynType.bodySmall, color = p.text)
            Text(detail, style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(p.recess)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(actionLabel, style = RovynType.label, color = actionColor)
        }
    }
}

@Composable
private fun TimelinePoint(
    title: String,
    detail: String,
    time: String,
    highlight: Boolean,
    isLast: Boolean
) {
    val p = rovynPalette
    Row {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (highlight) p.copper else p.accent)
            )
            if (!isLast) {
                Box(Modifier.width(2.dp).height(34.dp).background(p.divider))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(bottom = if (isLast) 0.dp else 10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(title, style = RovynType.bodySmall, color = p.text, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(time, style = RovynType.label, color = if (highlight) p.copper else p.textDim)
            }
            Text(detail, style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
        }
    }
}

@Composable
private fun MiniStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    color: Color = rovynPalette.text
) {
    val p = rovynPalette
    Column(modifier = modifier) {
        Text(label, style = RovynType.label.copy(fontSize = 12.sp), color = p.textDim, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, style = RovynType.monoSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    note: String,
    valueColor: Color = rovynPalette.text
) {
    val p = rovynPalette
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = RovynType.label.copy(fontSize = 12.sp), color = p.textDim)
            Spacer(Modifier.height(2.dp))
            Text(note, style = RovynType.bodySmall.copy(fontSize = 12.5.sp), color = p.textDim)
        }
        Spacer(Modifier.width(10.dp))
        Text(value, style = RovynType.monoSmall, color = valueColor, textAlign = TextAlign.End)
    }
}

@Composable
private fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = rovynPalette
    Text(
        text = label,
        style = RovynType.bodySmall,
        color = if (selected && enabled) p.onForest else p.textDim,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) p.forest else p.card)
            .border(1.dp, if (selected) p.forest else p.divider, RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    )
}

@Composable
private fun MapControl(icon: ImageVector, description: String, onClick: () -> Unit) {
    val p = rovynPalette
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(p.card.copy(alpha = 0.94f))
            .border(1.dp, p.divider, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = p.text, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    RovynCard {
        SectionLabel(title)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

private fun openDirections(context: Context, coordinates: String, onError: (String) -> Unit) {
    val uri = Uri.parse("geo:$coordinates?q=$coordinates(ROVYN%20Unit%2004A)")
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }.onFailure {
        onError("No navigation app available")
    }
}

private fun openMap(context: Context, url: String, onError: (String) -> Unit) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        onError("Could not open the map app")
    }
}

private fun shareTrip(context: Context, trip: Trip, state: OwnerAppState) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "ROVYN trip ${trip.id}")
        putExtra(
            Intent.EXTRA_TEXT,
            "${trip.dateLabel} • ${trip.from} to ${trip.to} • ${trip.distanceKm} km • ${trip.durationMinutes} min"
        )
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share trip log"))
    }.onFailure {
        state.feedback = "No share target available"
    }
}
