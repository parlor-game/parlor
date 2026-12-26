package com.parlor.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.parlor.app.lifecycle.AppVisibility
import com.parlor.app.shell.game.GameShellRouter
import com.parlor.app.shell.home.HomeRecoveryAvailability
import com.parlor.app.shell.home.loadHomeRecoveryAvailability
import com.parlor.networking.transport.RoomTransport
import com.parlor.storage.snapshot.SnapshotStore

/**
 * Do not probe protected recovery storage during startup inactivity or background residency.
 * Preserve an already-loaded Home inventory across transient [AppVisibility.Inactive] focus
 * changes (such as an in-app confirmation dialog taking window focus) so Home does not flash
 * loading behind the dialog, while still re-probing after [AppVisibility.Background], route
 * changes, or [refreshKey] invalidations.
 */
@Composable
internal fun rememberAppHomeRecovery(
    currentRoute: AppRoute,
    refreshKey: Int,
    visibility: AppVisibility,
    store: SnapshotStore,
    transport: RoomTransport,
    router: GameShellRouter,
): State<HomeRecoveryAvailability> {
    val state = remember { mutableStateOf<HomeRecoveryAvailability>(HomeRecoveryAvailability.Loading) }
    var loadedRefreshKey by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(currentRoute, refreshKey, visibility) {
        if (currentRoute != AppRoute.Home || visibility == AppVisibility.Background) {
            loadedRefreshKey = null
            state.value = HomeRecoveryAvailability.Loading
            return@LaunchedEffect
        }
        if (visibility == AppVisibility.Inactive) {
            if (loadedRefreshKey != refreshKey) {
                state.value = HomeRecoveryAvailability.Loading
            }
            return@LaunchedEffect
        }
        if (loadedRefreshKey == refreshKey && state.value is HomeRecoveryAvailability.Ready) {
            return@LaunchedEffect
        }
        loadedRefreshKey = null
        state.value = HomeRecoveryAvailability.Loading
        val ready = loadHomeRecoveryAvailability(
            store = store,
            loadMultiplayer = transport::resumableSession,
            supportsLocalResume = { entry ->
                entry.gameId?.let { gameId -> router.resumeLocal(gameId, entry.sessionId) } != null
            },
            supportsMultiplayerResume = { info ->
                router.resumeMultiplayer(
                    gameId = info.gameId,
                    gameVersion = info.gameVersion,
                    displayName = info.displayName,
                    selection = info.deletionSelection,
                ) != null
            },
        )
        loadedRefreshKey = refreshKey
        state.value = ready
    }

    return state
}
