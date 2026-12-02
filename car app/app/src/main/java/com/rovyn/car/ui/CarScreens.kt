package com.rovyn.car.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rovyn.car.data.CarTrip
import com.rovyn.car.data.carProfiles
import com.rovyn.car.ui.theme.CarType
import com.rovyn.car.ui.theme.carPalette
import java.util.Locale
import kotlinx.coroutines.launch
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject

private fun carPairingQr(state: CarAppState, pairing: com.rovyn.car.api.PairingDisplay): String = JSONObject().apply {
    put("type", "rovyn-pairing")
    put("version", 1)
    put("code", pairing.code)
    put("fingerprint", pairing.certificateFingerprint)
    put("address", pairing.address ?: JSONObject.NULL)
    put("relayUrl", state.relayServerUrl.takeIf { state.relayDeviceId != null } ?: "")
    put("relayDeviceId", state.relayDeviceId ?: "")
    put("expiresAtMillis", pairing.expiresAtMillis)
}.toString()

private fun createPairingQrBitmap(payload: String): Bitmap? = runCatching {
    val hints = mapOf(EncodeHintType.MARGIN to 2, EncodeHintType.CHARACTER_SET to "UTF-8")
    val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 640, 640, hints)
    Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).also { bitmap ->
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
}.getOrNull()

private fun carCoordinates(state: CarAppState): String? = state.latestLocation?.let {
    String.format(Locale.US, "%.6f, %.6f", it.latitude, it.longitude)
}

private fun ownerConnectionDescription(state: CarAppState): String = when {
    state.ownerConnectionStatus == "Connected" -> "Owner is online and connected to this Car App"
    state.trustedOwnerCount > 0 -> "Paired Owner is currently offline"
    state.relayServerUrl.isNotBlank() -> "Relay configured · ${state.relayStatus}"
    state.apiAvailable -> "Nearby pairing needs both phones on reachable Wi-Fi"
    else -> "Start tracking to enable local pairing"
}

private fun locationAge(state: CarAppState): String = when {
    state.permissionMissing -> "Location permission missing"
    state.health?.gpsEnabled == false -> "GPS disabled"
    state.latestLocation == null -> "No location fix"
    state.lastSyncSeconds < 30 -> "Live · ${state.lastSyncSeconds}s ago"
    state.lastSyncSeconds < 300 -> "Delayed · ${state.lastSyncSeconds / 60}m ago"
    else -> "Stale · ${state.lastSyncSeconds / 60}m ago"
}

@Composable
fun CarOverviewScreen(
    state: CarAppState,
    modifier: Modifier = Modifier
) {
    val p = carPalette
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val trip = state.trips.firstOrNull()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            CarCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(if (state.trackingActive) "Tracking" else "Stopped", style = CarType.display, color = p.text)
                            Spacer(Modifier.width(10.dp))
                            Text(locationAge(state), style = CarType.monoSmall, color = p.sand)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(if (state.latestLocation == null) "Waiting for first location fix" else "Last fix · ${state.syncLabel}", style = CarType.label, color = p.olive)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (state.trackingActive) "Location recording is active on this phone." else "Start tracking to record real location and trip data.",
                            style = CarType.bodySmall,
                            color = p.textDim
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(p.recess),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.DirectionsCar, contentDescription = null, tint = p.sand, modifier = Modifier.size(25.dp))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(150.dp)) {
                    CarMap(Modifier.fillMaxSize(), latitude = state.latestLocation?.latitude, longitude = state.latestLocation?.longitude)
                    StatusBadge(
                        state.latestLocation?.let { "${it.latitude}, ${it.longitude}" } ?: "Location unavailable",
                        modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                        tone = p.sand,
                        container = p.surface.copy(alpha = 0.94f)
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CarMetric("Last location", if (state.latestLocation == null) "—" else "${state.lastSyncSeconds}s", if (state.latestLocation == null) "unavailable" else "ago", Modifier.weight(1f), p.olive, Icons.Outlined.MyLocation)
                CarMetric("GPS accuracy", state.latestLocation?.let { "±${it.accuracyMeters.toInt()}" } ?: "—", if (state.latestLocation == null) "unavailable" else "m", Modifier.weight(1f), p.text, Icons.Outlined.GpsFixed)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CarMetric("Tracking", if (state.trackingActive) state.trackingProfile else "Stopped", "", Modifier.weight(1f), p.sand, Icons.Outlined.DirectionsCar)
                CarMetric("Car app", if (state.trackingActive) "Active" else "Stopped", "", Modifier.weight(1f), p.olive, Icons.Outlined.Memory)
            }
        }

        item {
            CarCard(onClick = { state.selectTab(com.rovyn.car.data.CarTab.Location) }) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Latest recorded location", style = CarType.title, color = p.text)
                        Spacer(Modifier.height(3.dp))
                        Text(state.latestLocation?.let { "${it.latitude}, ${it.longitude}" } ?: "No GPS fix recorded", style = CarType.bodySmall, color = p.textDim)
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = p.sand, modifier = Modifier.size(20.dp))
                }
            }
        }

        if (trip != null) {
            item {
                CarCard(onClick = { state.openTrip(trip) }) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Last recorded trip", style = CarType.title, color = p.text)
                            Spacer(Modifier.height(4.dp))
                            Text("${trip.timeRange} · ${trip.durationMinutes} min · ${km(trip.distanceKm)}", style = CarType.bodySmall, color = p.textDim)
                            Spacer(Modifier.height(4.dp))
                            Text("${trip.from} to ${trip.to}", style = CarType.bodySmall, color = p.sand)
                        }
                        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = p.sand, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        item {
            CarCard {
                SectionLabel("Device power")
                Spacer(Modifier.height(6.dp))
                DetailRow("Device battery", state.health?.batteryPercent?.let { "$it%" } ?: "Unavailable", when (state.health?.charging) { true -> "Charging"; false -> "Not charging"; null -> "Unavailable" }, valueColor = p.olive)
                DetailRow("Location service", if (state.trackingActive) "Running" else "Stopped", if (state.permissionMissing) "Location permission needed" else "On this phone", valueColor = p.olive)
                DetailRow("Owner connection", state.ownerConnectionStatus, ownerConnectionDescription(state), valueColor = if (state.ownerConnectionStatus == "Connected") p.olive else p.textDim)
            }
        }

        item {
            SectionLabel(
                text = "Tracking profile",
                trailing = {
                    ArrowText("Configure", onClick = { state.openSettings() })
                }
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                carProfiles.chunked(2).forEach { rowProfiles ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowProfiles.forEach { (name, description) ->
                            ProfileOption(
                                name = name,
                                description = description,
                                selected = state.trackingProfile == name,
                                onClick = { state.selectProfile(name) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        item {
            PrimaryAction(if (state.trackingActive) "Refresh telemetry" else "Start location tracking", icon = if (state.refreshing) Icons.Outlined.Sync else Icons.Outlined.Refresh) {
                if (!state.trackingActive) state.startTracking(context) else if (!state.refreshing) scope.launch { state.refresh() }
            }
            if (state.trackingActive) {
                Spacer(Modifier.height(8.dp))
                SecondaryAction("Stop tracking", icon = Icons.Outlined.PowerSettingsNew, modifier = Modifier.fillMaxWidth()) {
                    state.stopTracking(context)
                }
            }
        }
    }
}

@Composable
fun CarLocationScreen(state: CarAppState, modifier: Modifier = Modifier) {
    val p = carPalette
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Box(Modifier.fillMaxWidth().height(330.dp)) {
                CarMap(Modifier.fillMaxSize(), latitude = state.latestLocation?.latitude, longitude = state.latestLocation?.longitude)
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusBadge(locationAge(state), live = state.lastSyncSeconds < 30 && state.latestLocation != null, tone = p.olive)
                    StatusBadge(if (state.permissionMissing) "Location permission missing" else "Android location", tone = p.textDim)
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MapControl(Icons.Outlined.MyLocation, "Vehicle location") { state.feedback = if (state.latestLocation == null) "No recorded location to show" else "Map is centered on the latest recorded location" }
                    MapControl(Icons.Outlined.Refresh, "Refresh position") {
                        if (!state.refreshing) {
                            scope.launch { state.refresh() }
                        }
                    }
                    MapControl(Icons.AutoMirrored.Outlined.OpenInNew, "Open in maps") {
                        val coordinates = carCoordinates(state)
                        if (coordinates == null) state.feedback = "No location available" else openMaps(context, coordinates) { state.feedback = it }
                    }
                }
                if (state.latestLocation == null) StatusBadge("Waiting for a real GPS fix", modifier = Modifier.align(Alignment.BottomStart).padding(12.dp), tone = p.textDim, container = p.surface.copy(alpha = 0.94f))
            }
        }

        item {
            CarCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Recorded GPS location", style = CarType.headline, color = p.text)
                        Spacer(Modifier.height(4.dp))
                        Text(carCoordinates(state) ?: "No GPS fix recorded", style = CarType.monoSmall, color = p.textDim)
                    }
                    StatusBadge(state.latestLocation?.let { "± ${it.accuracyMeters.toInt()} m" } ?: "No fix", tone = p.olive)
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Last GPS observation", style = CarType.bodySmall, color = p.textDim, modifier = Modifier.weight(1f))
                    SecondaryAction("Copy", icon = Icons.Outlined.ContentCopy) {
                        val coordinates = carCoordinates(state)
                        if (coordinates == null) state.feedback = "No location available to copy" else {
                            clipboard.setText(AnnotatedString(coordinates))
                            state.feedback = "Coordinates copied"
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                DetailRow("Freshness", state.latestLocation?.let { locationAge(state) } ?: "Unavailable", if (state.latestLocation == null) "No fix recorded" else "Updated ${state.syncLabel}", valueColor = p.olive)
                DetailRow("Heading", "Unavailable", "Heading is not recorded")
                DetailRow("Source", "Android location provider", "Fused location")
            }
        }

        item {
            PrimaryAction("Open in Maps", icon = Icons.Outlined.NearMe) {
            val coordinates = carCoordinates(state)
            if (coordinates == null) state.feedback = "No location available" else openMaps(context, coordinates) { state.feedback = it }
            }
            Spacer(Modifier.height(8.dp))
            SecondaryAction(
                "Copy coordinates",
                icon = Icons.Outlined.ContentCopy,
                modifier = Modifier.fillMaxWidth()
            ) {
                val coordinates = carCoordinates(state)
                if (coordinates == null) state.feedback = "No location available to copy" else {
                    clipboard.setText(AnnotatedString(coordinates))
                    state.feedback = "Coordinates copied"
                }
            }
        }

        item {
            CarCard {
                SectionLabel("Location services")
                Spacer(Modifier.height(6.dp))
                DetailRow("GPS availability", if (state.latestLocation != null) locationAge(state) else "Unavailable", state.latestLocation?.let { "± ${it.accuracyMeters} m" } ?: "No fix recorded", valueColor = p.olive)
                DetailRow("Local API", if (state.apiAvailable) "Ready" else "Unavailable", "Secure pairing API · local network")
                DetailRow("Owner App", state.ownerConnectionStatus, ownerConnectionDescription(state), valueColor = if (state.ownerConnectionStatus == "Connected") p.olive else p.textDim)
            }
        }
    }
}

@Composable
fun CarSecurityScreen(state: CarAppState, modifier: Modifier = Modifier) {
    val p = carPalette
    val activeFences = state.geofences.filter { it.active }
    val fenceState = when {
        activeFences.isEmpty() -> "Not configured"
        !state.trackingActive -> "Paused"
        activeFences.any { it.inside == null } -> "Waiting for a reliable GPS fix"
        activeFences.any { it.inside == true } -> "Vehicle inside a boundary"
        else -> "Vehicle outside boundaries"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            CarCard {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(p.park),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = p.olive, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                    StatusBadge(if (state.trackingActive) "Location tracking active" else "Tracking stopped", live = state.trackingActive, tone = p.olive)
                        Spacer(Modifier.height(8.dp))
                Text("${activeFences.size} active geofence${if (activeFences.size == 1) "" else "s"}. Entry and exit are inferred from reliable GPS fixes; this phone cannot confirm tampering or towing.", style = CarType.bodySmall, color = p.textDim)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(160.dp)) {
                    CarMap(Modifier.fillMaxSize(), latitude = state.latestLocation?.latitude, longitude = state.latestLocation?.longitude)
                    if (state.latestLocation == null) StatusBadge("No location fix", modifier = Modifier.align(Alignment.BottomStart).padding(10.dp), tone = p.textDim, container = p.surface.copy(alpha = 0.94f))
                }
            }
        }

        item {
            CarCard {
                SectionLabel("Guard status")
                Spacer(Modifier.height(6.dp))
                DetailRow("Geofence monitoring", fenceState, if (activeFences.isEmpty()) "Create a boundary from the Owner App" else "GPS accuracy must be within 100 m to update boundary state")
                if (activeFences.isNotEmpty()) {
                    activeFences.take(3).forEach { fence ->
                        DetailRow(fence.name, when (fence.inside) { true -> "Inside"; false -> "Outside"; null -> "Waiting for GPS" }, "${fence.radiusMeters.toInt()} m radius")
                    }
                }
                DetailRow("Movement alerts", "Not configured", "No movement threshold is set")
                DetailRow("Power & service health", if (state.trackingActive) "Tracking active" else "Tracking stopped", "See device health", valueColor = p.olive)
                Spacer(Modifier.height(6.dp))
            }
        }

        item {
            CarCard {
                SectionLabel("Security events")
                Spacer(Modifier.height(6.dp))
                if (state.securityEvents.isEmpty()) Text("No geofence transitions recorded.", style = CarType.bodySmall, color = p.textDim)
                state.securityEvents.take(5).forEach { event ->
                    DetailRow(event.kind.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase),
                        java.text.DateFormat.getDateTimeInstance().format(java.util.Date(event.timeMillis)),
                        if (event.observed) "Observed sensor event" else "Inferred from GPS · ${event.latitude}, ${event.longitude}",
                        valueColor = p.sand)
                }
            }
        }

        item {
            CarCard {
                SectionLabel("Privacy & sensor bounds")
                Spacer(Modifier.height(6.dp))
                Text("Live audio can start only after someone in the vehicle approves an Owner request. The microphone stays visibly active, audio is never recorded, and it can be stopped here or from the notification.", style = CarType.bodySmall, color = p.textDim)
                DetailRow("Location retention", "30 days", "Recorded GPS fixes stored on this phone", valueColor = p.olive)
            }
        }
    }
}

@Composable
fun CarSystemScreen(state: CarAppState, modifier: Modifier = Modifier) {
    val p = carPalette
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            CarCard {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(p.recess),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Memory, contentDescription = null, tint = p.sand, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Device & services", style = CarType.headline, color = p.text)
                        Spacer(Modifier.height(4.dp))
                        Text("Status reported by this phone and the tracking service.", style = CarType.bodySmall, color = p.textDim)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CarMetric("Battery", state.health?.batteryPercent?.toString() ?: "—", if (state.health?.batteryPercent == null) "unavailable" else "%", Modifier.weight(1f), p.olive, Icons.Outlined.BatteryChargingFull)
                    CarMetric("Battery temp", state.health?.temperatureCelsius?.let { String.format(Locale.US, "%.1f", it) } ?: "—", if (state.health?.temperatureCelsius == null) "unavailable" else "°C", Modifier.weight(1f), p.text, Icons.Outlined.Thermostat)
                    CarMetric("Location", if (state.trackingActive) "On" else "Off", "service", Modifier.weight(1f), p.sand, Icons.Outlined.Sync)
                }
            }
        }

        item {
            CarCard {
                SectionLabel("Hardware & sensors")
                Spacer(Modifier.height(6.dp))
                DetailRow("GPS availability", state.latestLocation?.let { locationAge(state) } ?: "Unavailable", state.latestLocation?.let { "± ${it.accuracyMeters} m" } ?: "No GPS fix", valueColor = p.olive)
                DetailRow("GPS setting", when (state.health?.gpsEnabled) { true -> "On"; false -> "Off"; null -> "Unavailable" }, "Android location services")
                DetailRow("Battery & charging", state.health?.batteryPercent?.let { "$it%" } ?: "Unavailable", when (state.health?.charging) { true -> "Charging"; false -> "Not charging"; null -> "Unavailable" }, valueColor = p.olive)
                DetailRow("Device temperature", state.health?.temperatureCelsius?.let { "${it} °C" } ?: "Unavailable", "Battery temperature where exposed")
                DetailRow("Local storage", state.health?.storageFreeBytes?.let { "${it / (1024 * 1024)} MB free" } ?: "Unavailable", "Available app storage")
            }
        }

        item {
            CarCard {
                SectionLabel("Car App services")
                Spacer(Modifier.height(6.dp))
                DetailRow("Application health", "Running", "App process active", valueColor = p.olive)
                DetailRow("Location service", if (state.trackingActive) "Running" else "Stopped", if (state.latestLocation == null) "Waiting for GPS fix" else locationAge(state), valueColor = p.olive)
                DetailRow("Tracking engine", if (state.trackingActive) "Active (${state.trackingProfile})" else "Stopped", "")
                DetailRow("Owner pairing API", if (state.apiAvailable) "Ready" else "Unavailable", "TLS API for nearby or relay connections")
                DetailRow("Local database", "Available", "App-private storage")
                DetailRow("Last successful update", state.syncLabel, "Auto refresh")
            }
        }

        item {
            PrimaryAction("Refresh diagnostics", icon = if (state.refreshing) Icons.Outlined.Sync else Icons.Outlined.Refresh) {
                if (!state.refreshing) {
                    scope.launch { state.refresh() }
                }
            }
        }
    }
}

@Composable
fun CarTripsScreen(state: CarAppState, modifier: Modifier = Modifier) {
    val p = carPalette
    val groups = state.filteredTrips.groupBy { it.dayGroup }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            CarCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Recorded journeys", style = CarType.headline, color = p.text)
                        Spacer(Modifier.height(3.dp))
                        Text("${state.filteredTrips.size} journeys · ${km(state.filteredTrips.sumOf { it.distanceKm })}", style = CarType.bodySmall, color = p.textDim)
                    }
                    StatusBadge("Local log", tone = p.olive)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CarTripRange.values().forEach { range ->
                        ChoicePill(
                            label = range.label,
                            selected = state.tripRange == range,
                            onClick = { state.tripRange = range }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SecondaryAction(
                        text = if (state.sortNewest) "Newest first" else "Oldest first",
                        icon = Icons.Outlined.Sync,
                        onClick = state::toggleSort
                    )
                    StatusBadge("GPS V4", tone = p.textDim)
                }
            }
        }

        if (state.filteredTrips.isEmpty()) {
            item {
                EmptyState(
                    title = "No journeys in this period",
                    message = "Choose a wider range or refresh the local trip log.",
                    actionLabel = "Show all",
                    onAction = { state.tripRange = CarTripRange.All }
                )
            }
        } else {
            groups.forEach { (day, trips) ->
                item(key = "car-header-$day") {
                    SectionLabel(day)
                }
                items(items = trips, key = { it.id }) { trip ->
                    TripRow(trip = trip, onClick = { state.openTrip(trip) })
                }
            }
        }

        item {
            CarCard {
                SectionLabel("Trip privacy")
                Spacer(Modifier.height(4.dp))
                DetailRow("Storage", "Local-only", "App-private Room database; not encrypted", valueColor = p.olive)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
fun CarTripDetailScreen(
    state: CarAppState,
    trip: CarTrip,
    modifier: Modifier = Modifier
) {
    val p = carPalette
    val context = LocalContext.current
    LaunchedEffect(trip.id) { state.loadTripRoute(trip) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Box(Modifier.fillMaxWidth().aspectRatio(1.65f)) {
                CarMap(Modifier.fillMaxSize(), state.selectedTripRoute.getOrNull(state.routePlaybackIndex)?.first,
                    state.selectedTripRoute.getOrNull(state.routePlaybackIndex)?.second,
                    emptyMessage = "No route points were recorded for this trip", routePoints = state.selectedTripRoute,
                    playbackIndex = state.routePlaybackIndex)
            }
        }

        if (state.selectedTripRoute.size > 1) item {
            CarCard {
                Text("Route playback · ${state.routePlaybackIndex + 1} of ${state.selectedTripRoute.size}", style = CarType.bodySmall, color = p.textDim)
                Slider(value = state.routePlaybackIndex.toFloat(), onValueChange = { state.routePlaybackIndex = it.toInt().coerceIn(0, state.selectedTripRoute.lastIndex) }, valueRange = 0f..state.selectedTripRoute.lastIndex.toFloat())
            }
        }

        item {
            CarCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Distance", style = CarType.bodySmall, color = p.textDim)
                        Text(km(trip.distanceKm), style = CarType.monoLarge, color = p.text)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Duration", style = CarType.bodySmall, color = p.textDim)
                        Text("${trip.durationMinutes} min", style = CarType.monoLarge, color = p.text)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Avg speed", style = CarType.bodySmall, color = p.textDim)
                        Text(speed(trip.avgSpeed), style = CarType.monoLarge, color = p.text)
                    }
                }
            }
        }

        item {
            CarCard {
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
            CarCard {
                SectionLabel("Speed statistics")
                Spacer(Modifier.height(4.dp))
                DetailRow("Peak speed", speed(trip.maxSpeed), "Recorded maximum")
                DetailRow("Moving time", trip.movingTime, "Excludes stationary segments")
                DetailRow("GPS samples", "${trip.gpsSamples}", "1 Hz recorded points")
                DetailRow("Journey id", trip.id, "Local trip record", valueColor = p.sand)
            }
        }

        item {
            PrimaryAction("Share journey", icon = Icons.Outlined.Share) {
                shareTrip(context, trip, state)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun CarSettingsScreen(state: CarAppState, modifier: Modifier = Modifier) {
    val p = carPalette
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsCard("Vehicle") {
                Text("Choose a name for this car. It will appear in the Car App and Owner App.", style = CarType.bodySmall, color = p.textDim)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.vehicleName,
                    onValueChange = { state.vehicleName = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Car name") },
                    placeholder = { Text("My vehicle") }
                )
                Spacer(Modifier.height(8.dp))
                PrimaryAction("Save car name", icon = Icons.Outlined.DirectionsCar, onClick = state::saveVehicleName)
            }
        }

        item {
            SettingsCard("Tracking") {
                DetailRow(
                    label = "Active profile",
                    value = state.trackingProfile,
                    note = "Minimise battery and network usage while maintaining monitoring.",
                    valueColor = p.sand
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    carProfiles.forEach { (name, _) ->
                        ChoicePill(
                            label = name,
                            selected = state.trackingProfile == name,
                            onClick = { state.selectProfile(name) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Automatic trip detection",
                    description = "Switch to Driving profile when sustained motion is detected.",
                    checked = state.automaticTripDetection,
                    onCheckedChange = { state.toggleAutoTripDetection() }
                )
            }
        }


        item {
            SettingsCard("Background tracking") {
                val unrestricted = context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
                ConnectivityItem("Screen-off operation", if (state.trackingActive) "Foreground service running" else "Tracking stopped", "Tracking continues with its visible Android notification while enabled", if (state.trackingActive) p.olive else p.textDim)
                ConnectivityItem("Battery restrictions", if (unrestricted) "Unrestricted" else "May be optimized", "Android and Samsung may delay or stop background work when restricted", if (unrestricted) p.olive else p.warning)
                if (!unrestricted) {
                    SecondaryAction("Allow background tracking", icon = Icons.Outlined.BatteryChargingFull, modifier = Modifier.fillMaxWidth()) {
                        runCatching {
                            context.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")))
                        }.onFailure { state.feedback = "Open Android battery settings and allow unrestricted use for ROVYN" }
                    }
                }
            }
        }

        item {
            SettingsCard("Connectivity") {
                val pairing = state.pairingDisplay
                ConnectivityItem("Internet", if (state.internetAvailable) "Connected · ${state.networkTransport}" else "Unavailable", "Phone network status", if (state.internetAvailable) p.olive else p.textDim)
                ConnectivityItem("Owner App", state.ownerConnectionStatus, if (state.ownerConnectionStatus == "Connected") "Recently active or connected through relay" else "Connects when the Owner App is online", if (state.ownerConnectionStatus == "Connected") p.olive else p.textDim)
                ConnectivityItem("Local pairing", if (state.apiAvailable) "Ready" else "Not running", if (state.apiAvailable) "Both phones must be on the same reachable Wi-Fi" else "Start tracking while connected to Wi-Fi")
                ConnectivityItem("Remote access", state.relayStatus, when {
                    state.relayServerUrl.isBlank() -> "Register a public relay for access beyond local Wi-Fi"
                    state.relayStatus.startsWith("Connected") -> "Encrypted traffic is being forwarded; vehicle history stays on this phone"
                    else -> "Relay configured · start tracking and check the phone's internet connection"
                })
                OutlinedTextField(
                    value = state.relayServerUrl,
                    onValueChange = { state.relayServerUrl = it.take(200) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Public relay HTTPS address") },
                    placeholder = { Text("https://relay.your-domain.com") }
                )
                SecondaryAction(
                    if (state.relayRegistering) "Registering…" else if (state.relayStatus.startsWith("Registered") || state.relayStatus.startsWith("Connected")) "Reconnect relay" else "Register this Car App",
                    icon = Icons.Outlined.Sync,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { if (!state.relayRegistering) scope.launch { state.registerRelay() } }
                )
                if (state.relayDeviceId != null) ConnectivityItem("Car App relay device ID", state.relayDeviceId!!, "Enter this value in the Owner App for pairing", p.sand)
                if (state.apiAvailable && state.relayStatus.startsWith("Registered")) {
                    Text("The relay keeps an outbound connection while tracking is active.", style = CarType.bodySmall, color = p.textDim)
                }
                ConnectivityItem("Car App address", pairing?.address ?: "Unavailable", "Local HTTPS address · Wi-Fi only", p.sand)
                ConnectivityItem("One-time pairing code", pairing?.takeIf { System.currentTimeMillis() < it.expiresAtMillis }?.code ?: "Expired", "Expires after 3 minutes", p.olive)
                Text("TLS SHA-256 fingerprint", style = CarType.label, color = p.textDim)
                Text(pairing?.certificateFingerprint?.chunked(4)?.joinToString(":") ?: "Unavailable", style = CarType.monoSmall, color = p.text, softWrap = true)
                val hasPairingRoute = pairing?.address != null ||
                    (state.relayDeviceId != null && state.relayServerUrl.startsWith("https://"))
                if (pairing != null && hasPairingRoute && System.currentTimeMillis() < pairing.expiresAtMillis) {
                    val qrBitmap = remember(pairing, state.relayServerUrl, state.relayDeviceId) {
                        createPairingQrBitmap(carPairingQr(state, pairing))
                    }
                    if (qrBitmap != null) {
                        Spacer(Modifier.height(8.dp))
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "ROVYN secure pairing QR code",
                            modifier = Modifier.size(220.dp).align(Alignment.CenterHorizontally)
                        )
                        Text("Scan with Owner App · valid for 3 minutes", style = CarType.bodySmall, color = p.textDim, modifier = Modifier.align(Alignment.CenterHorizontally))
                    } else {
                        Text("Pairing QR could not be generated", style = CarType.bodySmall, color = p.warning)
                    }
                } else if (pairing != null && !hasPairingRoute) {
                    Text("Connect to Wi-Fi or register the public relay to create a pairing QR.", style = CarType.bodySmall, color = p.textDim)
                }
                SecondaryAction("Copy full fingerprint", icon = Icons.Outlined.ContentCopy, modifier = Modifier.fillMaxWidth()) {
                    val fingerprint = pairing?.certificateFingerprint
                    if (fingerprint.isNullOrBlank()) state.feedback = "Fingerprint is unavailable"
                    else {
                        clipboard.setText(AnnotatedString(fingerprint))
                        state.feedback = "Full fingerprint copied"
                    }
                }
                Spacer(Modifier.height(8.dp))
                SecondaryAction("Generate new code", icon = Icons.Outlined.Refresh, modifier = Modifier.fillMaxWidth(), onClick = state::regeneratePairingCode)
            }
        }

        item {
            SettingsCard("Privacy") {
                DetailRow("Local data retention", "30 days", "App-private Room database")
                Text("Live audio is never recorded. Consent is saved per Owner device; every active session stays visible and can be stopped here.", style = CarType.bodySmall, color = p.textDim)
                Spacer(Modifier.height(10.dp))
                Text("Always-allow audio", style = CarType.label, color = p.text)
                if (state.audioAllowedOwners.isEmpty()) {
                    Text("Off · choose Always allow during an in-car request", style = CarType.bodySmall, color = p.textDim)
                } else {
                    state.audioAllowedOwners.forEach { (ownerId, ownerName) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(ownerName, style = CarType.body, color = p.text)
                                Text("Saved consent · Android microphone permission required", style = CarType.bodySmall, color = p.textDim)
                            }
                            TextButton(onClick = { state.revokeAudioConsent(ownerId) }) { Text("Revoke") }
                        }
                    }
                }
            }
        }

        item {
            SettingsCard("Appearance") {
                ToggleRow(
                    title = "Dark theme",
                    description = "Warm charcoal surfaces for low-glare cabin viewing.",
                    checked = state.darkTheme,
                    onCheckedChange = { state.toggleTheme() },
                    icon = if (state.darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode
                )
            }
        }

        item {
            SettingsCard("About") {
                DetailRow("ROVYN Car App", "v1.4.2", "Local-first build")
                DetailRow("Car name", state.vehicleName, "Shown in both ROVYN apps")
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusBadge("No pairing", tone = p.textDim)
                    StatusBadge("Local-first", tone = p.textDim)
                }
            }
        }
    }
}

@Composable
private fun ProfileOption(
    name: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = carPalette
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) p.elevated else p.surface)
            .border(1.dp, if (selected) p.sand else p.divider, RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = CarType.bodySmall, color = if (selected) p.sand else p.text, modifier = Modifier.weight(1f))
            if (selected) {
                Icon(Icons.Outlined.Check, contentDescription = null, tint = p.sand, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(description, style = CarType.bodySmall.copy(fontSize = 11.sp), color = p.textDim)
    }
}

@Composable
private fun TripRow(trip: CarTrip, onClick: () -> Unit) {
    val p = carPalette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(p.surface)
            .border(1.dp, p.divider, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(trip.timeRange, style = CarType.monoSmall, color = p.sand)
                Text("  ·  ${trip.durationMinutes} min", style = CarType.bodySmall.copy(fontSize = 11.5.sp), color = p.textDim)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "${trip.from} → ${trip.to}",
                style = CarType.bodySmall,
                color = p.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text("${km(trip.distanceKm)} · Avg ${speed(trip.avgSpeed)}", style = CarType.bodySmall.copy(fontSize = 11.5.sp), color = p.textDim)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = p.sand, modifier = Modifier.size(20.dp))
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
    val p = carPalette
    Row {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (highlight) p.sand else p.olive)
            )
            if (!isLast) {
                Box(Modifier.width(2.dp).height(34.dp).background(p.divider))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(bottom = if (isLast) 0.dp else 10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(title, style = CarType.bodySmall, color = p.text, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(time, style = CarType.label, color = if (highlight) p.sand else p.textDim)
            }
            Text(detail, style = CarType.bodySmall.copy(fontSize = 11.5.sp), color = p.textDim)
        }
    }
}

@Composable
private fun MapControl(icon: ImageVector, description: String, onClick: () -> Unit) {
    val p = carPalette
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(p.surface.copy(alpha = 0.94f))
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
    CarCard {
        SectionLabel(title)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun ConnectivityItem(label: String, value: String, note: String, valueColor: Color = carPalette.text) {
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(label, style = CarType.label, color = carPalette.textDim)
        Spacer(Modifier.height(2.dp))
        Text(value, style = CarType.bodySmall, color = valueColor, softWrap = true)
        Text(note, style = CarType.bodySmall.copy(fontSize = 11.5.sp), color = carPalette.textDim, softWrap = true)
    }
}

private fun km(value: Double): String = String.format(Locale.US, "%.1f km", value)

private fun speed(value: Int): String = "$value km/h"

private fun openMaps(context: Context, coordinates: String, onError: (String) -> Unit) {
    val uri = Uri.parse("geo:$coordinates?q=$coordinates(ROVYN%20Car)")
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }.onFailure {
        onError("No map app available")
    }
}

private fun shareTrip(context: Context, trip: CarTrip, state: CarAppState) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "ROVYN trip ${trip.id}")
        putExtra(
            Intent.EXTRA_TEXT,
            "${trip.dayGroup} · ${trip.timeRange} · ${trip.from} to ${trip.to} · ${km(trip.distanceKm)} · ${trip.durationMinutes} min"
        )
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share journey"))
    }.onFailure {
        state.feedback = "No share target available"
    }
}
