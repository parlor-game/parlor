package com.parlor.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Do not probe protected recovery storage during startup inactivity or background residency.
 * Preserve an already-loaded Home inventory across transient [AppVisibility.Inactive] focus
 * changes and sibling top-level tab switches (`Profile`/`Settings`) so Home does not flash
 * loading behind dialogs or on tab returns, while still refreshing in the background on tab
 * return and re-probing with loading state after [AppVisibility.Background], game/party exits,
 * or explicit [refreshKey] invalidations.
 */
@Composable
internal fun rememberAppHomeRecovery(
    currentRoute: AppRoute,
    refreshKey: Int,
    visibility: AppVisibility,
    store: SnapshotStore,
    transport: RoomTransport,
    router: GameShellRouter,
    state: MutableState<HomeRecoveryAvailability> = remember {
        mutableStateOf(HomeRecoveryAvailability.Loading)
    },
): State<HomeRecoveryAvailability> {
    var loadedRefreshKey by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(currentRoute, refreshKey, visibility) {
        if (visibility == AppVisibility.Background) {
            loadedRefreshKey = null
            state.value = HomeRecoveryAvailability.Loading
            return@LaunchedEffect
        }
        if (currentRoute != AppRoute.Home) {
            loadedRefreshKey = null
            val isSiblingTopLevel = currentRoute == AppRoute.Profile || currentRoute == AppRoute.Settings
            if (!isSiblingTopLevel || state.value !is HomeRecoveryAvailability.Ready) {
                state.value = HomeRecoveryAvailability.Loading
            }
            return@LaunchedEffect
        }
        if (visibility == AppVisibility.Inactive) {
            if (loadedRefreshKey != refreshKey && state.value !is HomeRecoveryAvailability.Ready) {
                state.value = HomeRecoveryAvailability.Loading
            }
            return@LaunchedEffect
        }
        if (loadedRefreshKey == refreshKey && state.value is HomeRecoveryAvailability.Ready) {
            return@LaunchedEffect
        }
        val preserveReadyOnTabReturn = loadedRefreshKey == null &&
            state.value is HomeRecoveryAvailability.Ready
        if (!preserveReadyOnTabReturn) {
            state.value = HomeRecoveryAvailability.Loading
        }
        loadedRefreshKey = null
        val ready = withContext(Dispatchers.Default) {
            loadHomeRecoveryAvailability(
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
        }
        loadedRefreshKey = refreshKey
        state.value = ready
    }

    return state
}
