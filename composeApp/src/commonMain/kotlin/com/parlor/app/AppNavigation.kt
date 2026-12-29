package com.parlor.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.parlor.app.shell.game.GameShellLaunch
import com.parlor.core.ids.GameId
import com.parlor.core.ids.SessionId
import com.parlor.networking.invitation.PartyJoinInvitation
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stable top-level destinations rendered by the application navigation bar. */
internal enum class AppTopLevelDestination {
    Games,
    Party,
    Profile,
    Settings,
}

/**
 * Minimal Navigation 3 keys for the application shell.
 *
 * [Game] intentionally contains only safe identifiers. The launch object may
 * contain a display name or an owned multiplayer route, so it stays in the
 * process-local [AppNavigator] and is never serialized as navigation state.
 */
@Serializable
internal sealed interface AppRoute : NavKey {
    @Serializable
    @SerialName("home")
    data object Home : AppRoute

    @Serializable
    @SerialName("game")
    data class Game(
        val gameId: GameId,
        val entryId: Long,
    ) : AppRoute {
        init {
            require(entryId > 0L) { "Game navigation entry id must be positive" }
        }
    }

    @Serializable
    @SerialName("local-resume-failure")
    data class LocalResumeFailure(val sessionId: SessionId) : AppRoute

    @Serializable
    @SerialName("profile")
    data object Profile : AppRoute

    @Serializable
    @SerialName("party")
    data object Party : AppRoute

    @Serializable
    @SerialName("settings")
    data object Settings : AppRoute
}

internal fun AppRoute.owner(): AppTopLevelDestination = when (this) {
    AppRoute.Home,
    is AppRoute.Game,
    is AppRoute.LocalResumeFailure,
    -> AppTopLevelDestination.Games
    AppRoute.Party -> AppTopLevelDestination.Party
    AppRoute.Profile -> AppTopLevelDestination.Profile
    AppRoute.Settings -> AppTopLevelDestination.Settings
}

internal val AppRoute.isTopLevel: Boolean
    get() = this == AppRoute.Home ||
        this == AppRoute.Party ||
        this == AppRoute.Profile ||
        this == AppRoute.Settings

internal enum class AppNavigationMutation {
    Applied,
    NoChange,
    RejectedActiveFlow,
    RejectedStaleRoute,
}

/**
 * The application's only navigation state owner and mutation boundary.
 *
 * Each navigation-bar destination owns an independent non-empty Nav3 stack.
 * Game-owned flows are deliberately not selectable from the bottom bar: an
 * active game must authorize and complete its own save/leave transaction.
 * These shell stacks are intentionally process-local. Process recovery starts
 * from the catalog and re-enters a game only through authenticated snapshots
 * or the transport's validated rejoin ownership; private launch/session
 * objects are never serialized into Navigation 3 state.
 */
internal class AppNavigator(initialGameLaunch: GameShellLaunch? = null, restoreParty: Boolean = false) {
    private val gamesBackStack = NavBackStack<AppRoute>(AppRoute.Home)
    private val partyBackStack = NavBackStack<AppRoute>(AppRoute.Party)
    private val profileBackStack = NavBackStack<AppRoute>(AppRoute.Profile)
    private val settingsBackStack = NavBackStack<AppRoute>(AppRoute.Settings)
    private var selectedState by mutableStateOf(AppTopLevelDestination.Games)
    private var nextGameEntryId = 0L
    private var startupNavigationInteracted = false
    private var partySessionActiveState by mutableStateOf(restoreParty)

    /** Returning to Games never makes a delayed startup lookup eligible again. */
    val permitsStartupRecovery: Boolean
        get() = !startupNavigationInteracted && currentRoute == AppRoute.Home

    private var activeGameLaunch: Pair<AppRoute.Game, GameShellLaunch>? = null
    var partyInvitation: PartyJoinInvitation? = null
        private set

    val isPartyFlowGuarded: Boolean
        get() = partySessionActiveState || partyInvitation != null

    init {
        if (initialGameLaunch != null) openGame(initialGameLaunch)
        else if (restoreParty) openParty()
    }

    val selectedDestination: AppTopLevelDestination
        get() = selectedState

    val currentRoute: AppRoute
        get() = backStack(selectedState).last()

    fun setPartySessionActive(active: Boolean) {
        partySessionActiveState = active
    }

    fun backStack(destination: AppTopLevelDestination): List<AppRoute> = when (destination) {
        AppTopLevelDestination.Games -> gamesBackStack
        AppTopLevelDestination.Party -> partyBackStack
        AppTopLevelDestination.Profile -> profileBackStack
        AppTopLevelDestination.Settings -> settingsBackStack
    }

    fun selectTopLevel(destination: AppTopLevelDestination): AppNavigationMutation {
        if (!currentRoute.isTopLevel || (currentRoute == AppRoute.Party && isPartyFlowGuarded)) {
            return AppNavigationMutation.RejectedActiveFlow
        }
        startupNavigationInteracted = true
        if (selectedState == destination) return AppNavigationMutation.NoChange
        selectedState = destination
        return AppNavigationMutation.Applied
    }

    fun openGame(launch: GameShellLaunch): AppRoute.Game {
        startupNavigationInteracted = true
        resetGamesStack()
        selectedState = AppTopLevelDestination.Games
        val route = AppRoute.Game(
            gameId = launch.gameId,
            entryId = nextGameEntryId(),
        )
        activeGameLaunch = route to launch
        gamesBackStack += route
        return route
    }

    /** Opens the top-level Party tab. Never replaces an active game or guarded invitation. */
    fun openPartyFromDock() {
        selectTopLevel(AppTopLevelDestination.Party)
    }

    fun openParty(invitation: PartyJoinInvitation? = null) {
        if (currentRoute != AppRoute.Home && (currentRoute != AppRoute.Party || isPartyFlowGuarded)) return
        startupNavigationInteracted = true
        resetGamesStack()
        partyInvitation = invitation
        if (invitation != null) partySessionActiveState = true
        selectedState = AppTopLevelDestination.Party
    }

    fun showLocalResumeFailure(sessionId: SessionId) {
        startupNavigationInteracted = true
        resetGamesStack()
        selectedState = AppTopLevelDestination.Games
        gamesBackStack += AppRoute.LocalResumeFailure(sessionId)
    }

    /** Completes an already-authorized flow exit if its route is still active. */
    fun navigateHome(expectedRoute: AppRoute): AppNavigationMutation {
        if (currentRoute != expectedRoute) return AppNavigationMutation.RejectedStaleRoute
        if (currentRoute == AppRoute.Home) return AppNavigationMutation.NoChange
        resetGamesStack()
        partyInvitation = null
        partySessionActiveState = false
        selectedState = AppTopLevelDestination.Games
        return AppNavigationMutation.Applied
    }

    /** Handles only unguarded shell Back and rejects callbacks from stale entries. */
    fun navigateBack(expectedRoute: AppRoute): AppNavigationMutation {
        if (currentRoute != expectedRoute) return AppNavigationMutation.RejectedStaleRoute
        if (currentRoute is AppRoute.Game || (currentRoute == AppRoute.Party && isPartyFlowGuarded)) {
            return AppNavigationMutation.RejectedActiveFlow
        }
        val active = mutableBackStack(selectedState)
        if (active.size > 1) {
            // removeLast can bind to the API 35 java.util.List member on Android.
            active.removeAt(active.lastIndex)
            return AppNavigationMutation.Applied
        }
        if (selectedState != AppTopLevelDestination.Games) {
            selectedState = AppTopLevelDestination.Games
            return AppNavigationMutation.Applied
        }
        return AppNavigationMutation.NoChange
    }

    fun launchFor(route: AppRoute.Game): GameShellLaunch? =
        activeGameLaunch?.takeIf { (activeRoute, _) -> activeRoute == route }?.second

    private fun resetGamesStack() {
        // Keep indexed removal here too: NavBackStack must work below Android API 35.
        while (gamesBackStack.size > 1) gamesBackStack.removeAt(gamesBackStack.lastIndex)
        activeGameLaunch = null
    }

    private fun mutableBackStack(destination: AppTopLevelDestination): NavBackStack<AppRoute> =
        when (destination) {
            AppTopLevelDestination.Games -> gamesBackStack
            AppTopLevelDestination.Party -> partyBackStack
            AppTopLevelDestination.Profile -> profileBackStack
            AppTopLevelDestination.Settings -> settingsBackStack
        }

    private fun nextGameEntryId(): Long {
        nextGameEntryId = if (nextGameEntryId == Long.MAX_VALUE) 1L else nextGameEntryId + 1L
        return nextGameEntryId
    }
}
