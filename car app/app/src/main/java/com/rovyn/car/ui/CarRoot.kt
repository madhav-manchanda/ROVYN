package com.rovyn.car.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import com.rovyn.car.data.CarTab
import com.rovyn.car.ui.theme.carPalette
import com.rovyn.car.RovynServiceLocator
import com.rovyn.car.platform.LocationTrackingService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

@Composable
fun CarRoot(state: CarAppState, modifier: Modifier = Modifier) {
    val p = carPalette
    val context = LocalContext.current
    var startAfterPermission by remember { mutableStateOf(false) }
    var startAfterLaunchPrompt by remember { mutableStateOf(false) }
    var approveAudioAfterPermission by remember { mutableStateOf<String?>(null) }
    var rememberAudioConsentAfterPermission by remember { mutableStateOf(false) }
    val services = remember(context) { RovynServiceLocator.get(context) }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val session = approveAudioAfterPermission
        approveAudioAfterPermission = null
        val request = state.audioConsent?.takeIf { it.sessionId == session }
        if (granted && session != null && request != null) {
            if (rememberAudioConsentAfterPermission) state.rememberAudioConsent(request.ownerId, request.ownerName)
            if (services.api.approveAudio(session)) {
                context.startService(android.content.Intent(context, LocationTrackingService::class.java).setAction(LocationTrackingService.ACTION_AUDIO_START).putExtra(LocationTrackingService.EXTRA_AUDIO_SESSION, session))
                state.audioConsent = services.api.audioRequest.value
            }
        } else if (session != null) {
            services.api.declineAudio(session)
            state.audioConsent = services.api.audioRequest.value
            state.feedback = "Microphone permission was not granted; live audio was not started"
        }
        rememberAudioConsentAfterPermission = false
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted && (startAfterPermission || startAfterLaunchPrompt)) {
            state.startTracking(context)
        } else if (!granted) {
            state.feedback = "Location permission is required to record vehicle location and trips"
        } else if (Build.VERSION.SDK_INT < 33 || result[Manifest.permission.POST_NOTIFICATIONS] == true) {
            state.feedback = "Location and notification permissions enabled. Tap Start tracking when ready."
        } else {
            state.feedback = "Location permission enabled. Android may limit tracking notification visibility."
        }
        startAfterPermission = false
        startAfterLaunchPrompt = false
    }
    DisposableEffect(state, locationPermissionLauncher) {
        state.requestLocationPermission = {
            startAfterPermission = true
            val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
            locationPermissionLauncher.launch(permissions.toTypedArray())
        }
        onDispose { state.requestLocationPermission = null }
    }
    LaunchedEffect(Unit) {
        val hasLocation = LocationTrackingService.hasLocationPermission(context)
        val trackingPrefs = context.getSharedPreferences(LocationTrackingService.PREFERENCES, android.content.Context.MODE_PRIVATE)
        // Enable persistent tracking once on first use. An explicit Stop action is remembered on later launches.
        if (!trackingPrefs.contains(LocationTrackingService.TRACKING_ENABLED)) {
            trackingPrefs.edit().putBoolean(LocationTrackingService.TRACKING_ENABLED, true).apply()
        }
        val trackingWanted = trackingPrefs.getBoolean(LocationTrackingService.TRACKING_ENABLED, false)
        val notificationMissing = Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasLocation || notificationMissing) {
            delay(350)
            startAfterLaunchPrompt = !hasLocation || trackingWanted
            val requested = mutableListOf<String>()
            if (!hasLocation) {
                requested += Manifest.permission.ACCESS_FINE_LOCATION
                requested += Manifest.permission.ACCESS_COARSE_LOCATION
            }
            if (notificationMissing) requested += Manifest.permission.POST_NOTIFICATIONS
            locationPermissionLauncher.launch(requested.toTypedArray())
        } else if (trackingWanted && !LocationTrackingService.isRunning) {
            state.startTracking(context)
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val selectedTrip = state.selectedTrip

    LaunchedEffect(state.feedback) {
        val message = state.feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        state.feedback = null
    }

    LaunchedEffect(Unit) {
        state.attach(context)
        launch { services.locations.observeLatest { LocationTrackingService.hasLocationPermission(context) }.collect(state::updateLocation) }
        launch { services.trips.observeTrips().collect(state::updateTrips) }
        launch { services.security.observeEvents().collect { state.securityEvents = it } }
        launch { services.security.observeFences().collect { state.geofences = it } }
        launch { services.api.pairingDisplay.collect { state.pairingDisplay = it } }
        launch { services.api.audioRequest.collect { state.audioConsent = it } }
        launch { services.trustedOwners.observeActive().collect { owners ->
            state.trustedOwnerCount = owners.size
            val allowed = services.api.audioAllowedOwnerIds()
            state.audioAllowedOwners = owners.filter { it.ownerId in allowed }.map { it.ownerId to it.displayName }
        } }
        while (true) {
            delay(1000)
            if (state.latestLocation != null && state.lastSyncSeconds < 86400) {
                state.lastSyncSeconds += 1
            }
            state.health = services.health.snapshot()
            state.trackingActive = LocationTrackingService.isRunning
            state.apiAvailable = services.api.isRunning()
            state.relayStatus = services.relay.state
            state.relayDeviceId = services.relay.deviceId
            state.ownerConnectionStatus = when {
                services.relay.ownerConnected || services.api.ownerRecentlyActive -> "Connected"
                state.trustedOwnerCount > 0 -> "Paired · offline"
                else -> "No Owner paired"
            }
            state.permissionMissing = !LocationTrackingService.hasLocationPermission(context)
            state.updateNetwork(context)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = p.canvas,
        topBar = {
            when {
                state.showSettings -> CarTopBar(
                    title = "Settings",
                    subtitle = state.vehicleName,
                    status = null,
                    onBack = state::closeSettings
                )
                selectedTrip != null -> CarTopBar(
                    title = "${selectedTrip.dayGroup.substringAfter(" · ", selectedTrip.dayGroup)} · ${selectedTrip.timeRange.substringBefore(" – ")}",
                    subtitle = "Trip #${selectedTrip.id}",
                    status = null,
                    onBack = state::closeTrip
                )
                else -> CarTopBar(
                    title = state.selectedTab.label,
                    subtitle = state.vehicleName,
                    status = if (state.trackingActive) "Tracking" else "Stopped",
                    onSettings = state::openSettings
                )
            }
        },
        bottomBar = {
            if (!state.showSettings && selectedTrip == null) {
                CarBottomNav(
                    items = CarTab.values().map { CarNavItem(it.label, it.icon) },
                    selectedIndex = state.selectedTab.ordinal,
                    onSelect = { index -> state.selectTab(CarTab.values()[index]) }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.showSettings -> CarSettingsScreen(state)
                selectedTrip != null -> CarTripDetailScreen(state, selectedTrip)
                else -> when (state.selectedTab) {
                    CarTab.Overview -> CarOverviewScreen(state = state)
                    CarTab.Location -> CarLocationScreen(state)
                    CarTab.Trips -> CarTripsScreen(state)
                    CarTab.Security -> CarSecurityScreen(state)
                    CarTab.System -> CarSystemScreen(state)
                }
            }
        }
        val request = state.audioConsent?.takeIf { it.status in setOf("pending_approval", "active") }
        if (request != null) {
            val activeAudio = request.status == "active"
            val savedConsent = state.audioAllowedOwners.any { it.first == request.ownerId } || request.ownerId in services.api.audioAllowedOwnerIds()
            fun startAudioWithConsent(alwaysAllow: Boolean) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    if (alwaysAllow) state.rememberAudioConsent(request.ownerId, request.ownerName)
                    if (services.api.approveAudio(request.sessionId)) {
                        context.startService(android.content.Intent(context, LocationTrackingService::class.java).setAction(LocationTrackingService.ACTION_AUDIO_START).putExtra(LocationTrackingService.EXTRA_AUDIO_SESSION, request.sessionId))
                        state.audioConsent = services.api.audioRequest.value
                    }
                } else {
                    approveAudioAfterPermission = request.sessionId
                    rememberAudioConsentAfterPermission = alwaysAllow
                    microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            val stopLocalAudio = {
                if (activeAudio) {
                    services.api.stopAudio(request.sessionId)
                    context.startService(android.content.Intent(context, LocationTrackingService::class.java).setAction(LocationTrackingService.ACTION_AUDIO_STOP))
                } else services.api.declineAudio(request.sessionId)
                state.audioConsent = services.api.audioRequest.value
            }
            AlertDialog(
                onDismissRequest = stopLocalAudio,
                title = { Text(if (activeAudio) "Live audio is active" else "Live audio request") },
                text = { Text(if (activeAudio) "The microphone is streaming to ${request.ownerName}. Nothing is recorded. Stop the stream now or use the persistent notification control." else if (savedConsent) "${request.ownerName} already has your saved consent. Open ROVYN to start live sound; Android requires the Car App to be visible before microphone access begins. Streaming is visible and never recorded." else "${request.ownerName} wants live sound from this vehicle. The microphone will be active and visible while streaming. Nothing is recorded. You can stop it at any time.") },
                confirmButton = {
                    if (activeAudio) TextButton(onClick = stopLocalAudio) { Text("Stop live audio") } else {
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(onClick = { startAudioWithConsent(alwaysAllow = false) }) { Text(if (savedConsent) "Start audio" else "Approve once") }
                            if (!savedConsent) TextButton(onClick = { startAudioWithConsent(alwaysAllow = true) }) { Text("Always allow this Owner") }
                        }
                    }
                },
                dismissButton = { if (!activeAudio) TextButton(onClick = stopLocalAudio) { Text("Decline") } }
            )
        }
    }
}
