package com.rovyn.owner.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.rovyn.owner.data.OwnerTab
import com.rovyn.owner.ui.theme.rovynPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

@Composable
fun OwnerRoot(state: OwnerAppState, modifier: Modifier = Modifier) {
    val p = rovynPalette
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val selectedTrip = state.selectedTrip
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pullThreshold = with(density) { 76.dp.toPx() }
    var pullDistance by remember { mutableFloatStateOf(0f) }
    val refreshConnection = remember(state, pullThreshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && pullDistance > 0f) {
                    val consumed = minOf(pullDistance, -available.y)
                    pullDistance -= consumed
                    return Offset(0f, -consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && !state.refreshing && state.paired && !state.showSettings && state.selectedTrip == null) {
                    pullDistance = (pullDistance + available.y).coerceAtMost(pullThreshold * 1.5f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val shouldRefresh = pullDistance >= pullThreshold
                pullDistance = 0f
                if (shouldRefresh && !state.refreshing) scope.launch { state.refreshTelemetry() }
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(state.feedback) {
        val message = state.feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        state.feedback = null
    }

    LaunchedEffect(Unit) {
        state.attach(context)
        launch { state.collectLiveLocation() }
        launch {
            while (isActive) {
                delay(1_000L)
                val fixTime = state.locationTimeMillis ?: continue
                state.lastSyncSeconds = ((System.currentTimeMillis() - fixTime).coerceAtLeast(0L) / 1000L).toInt()
            }
        }
        var retryMillis = 5_000L
        var nextSnapshotSyncAt = System.currentTimeMillis() + retryMillis
        var streamWasConnected = false
        while (true) {
            delay(1_000L)
            if (state.liveConnected) {
                if (!streamWasConnected) {
                    streamWasConnected = true
                    nextSnapshotSyncAt = System.currentTimeMillis() + 60_000L
                }
                continue
            }
            if (streamWasConnected) {
                streamWasConnected = false
                retryMillis = 5_000L
                nextSnapshotSyncAt = System.currentTimeMillis() + retryMillis
            }
            if (state.paired && System.currentTimeMillis() >= nextSnapshotSyncAt) {
                val jitter = (retryMillis * 0.1).toLong().coerceAtLeast(250L)
                nextSnapshotSyncAt = System.currentTimeMillis() + retryMillis + kotlin.random.Random.nextLong(-jitter, jitter + 1)
                launch { state.refreshTelemetry(silent = true) }
                retryMillis = when {
                    state.snapshotSyncFailed || state.connectionError != null -> (retryMillis * 2).coerceAtMost(60_000L)
                    state.connected -> 15_000L
                    else -> (retryMillis * 2).coerceAtMost(60_000L)
                }
            } else if (!state.paired) nextSnapshotSyncAt = System.currentTimeMillis() + 5_000L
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
        Box(Modifier.fillMaxSize().padding(padding).nestedScroll(refreshConnection)) {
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
            if (state.refreshing || pullDistance > 0f) {
                Row(
                    modifier = Modifier.align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(p.cardHigh.copy(alpha = 0.96f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.refreshing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        if (state.refreshing) "Refreshing" else if (pullDistance >= pullThreshold) "Release to refresh" else "Pull to refresh",
                        style = com.rovyn.owner.ui.theme.RovynType.bodySmall,
                        color = p.textDim
                    )
                }
            }
        }
    }
}
