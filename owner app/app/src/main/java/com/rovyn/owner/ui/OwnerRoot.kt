package com.rovyn.owner.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.rovyn.owner.data.OwnerTab
import com.rovyn.owner.ui.theme.rovynPalette
import kotlinx.coroutines.delay

@Composable
fun OwnerRoot(state: OwnerAppState, modifier: Modifier = Modifier) {
    val p = rovynPalette
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val selectedTrip = state.selectedTrip

    LaunchedEffect(state.feedback) {
        val message = state.feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        state.feedback = null
    }

    LaunchedEffect(Unit) {
        state.attach(context)
        if (state.paired) state.refreshTelemetry(silent = true)
        var retryMillis = 15_000L
        while (true) {
            val jitter = (retryMillis * 0.1).toLong().coerceAtLeast(250L)
            delay(retryMillis + kotlin.random.Random.nextLong(-jitter, jitter + 1))
            if (state.paired) {
                state.refreshTelemetry(silent = true)
                retryMillis = if (state.connected) 15_000L else (retryMillis * 2).coerceAtMost(5 * 60_000L)
            } else retryMillis = 30_000L
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = p.canvas,
        topBar = {
            when {
                state.showSettings -> TopBar(
                    title = "Settings",
                    onBack = state::closeSettings
                )
                selectedTrip != null -> TopBar(
                    title = "Trip #${selectedTrip.id}",
                    onBack = state::closeTrip
                )
                else -> TopBar(
                    title = state.selectedTab.title,
                    status = state.connectionLabel,
                    showBrand = true,
                    onSettings = state::openSettings
                )
            }
        },
        bottomBar = {
            if (!state.showSettings && selectedTrip == null) {
                BottomNav(
                    items = OwnerTab.values().map { RovynNavItem(it.label, it.icon) },
                    selectedIndex = state.selectedTab.ordinal,
                    onSelect = { index -> state.selectTab(OwnerTab.values()[index]) }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.showSettings -> OwnerSettingsScreen(state)
                selectedTrip != null -> OwnerTripDetailScreen(state, selectedTrip)
                else -> when (state.selectedTab) {
                    OwnerTab.Home -> OwnerHomeScreen(
                        state = state,
                        onOpenTrips = { state.selectTab(OwnerTab.Trips) }
                    )
                    OwnerTab.Map -> OwnerMapScreen(state)
                    OwnerTab.Trips -> OwnerTripsScreen(state)
                    OwnerTab.Security -> OwnerSecurityScreen(state)
                    OwnerTab.Vehicle -> OwnerVehicleScreen(state)
                }
            }
        }
    }
}
