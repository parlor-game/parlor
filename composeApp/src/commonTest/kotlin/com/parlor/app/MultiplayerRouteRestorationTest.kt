package com.parlor.app

import com.parlor.app.shell.game.DefaultGameShellRegistry
import com.parlor.app.shell.game.GameShellLaunch
import com.parlor.app.shell.game.GameShellRouter
import com.parlor.app.shell.game.sdk.lastLightTestBinding
import com.parlor.app.shell.game.sdk.mafiaTestBinding
import com.parlor.app.shell.game.sdk.whodunitTestBinding
import com.parlor.core.ids.GameId
import com.parlor.games.lastlight.LastLightDefinition
import com.parlor.games.lastlight.LastLightIds
import com.parlor.games.mafia.MafiaDefinition
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.networking.transport.ResumableSessionSelection
import com.parlor.session.multidevice.MultiplayerSessionRoute
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class MultiplayerRouteRestorationTest {
    private val json = Json { encodeDefaults = true }
    private val router = GameShellRouter(
        DefaultGameShellRegistry(
            listOf(
                whodunitTestBinding(WhodunitDefinition(json)),
                mafiaTestBinding(MafiaDefinition(json)),
                lastLightTestBinding(LastLightDefinition(json)),
            ),
        ),
    )

    @Test
    fun resumableWhodunitRouteRestoresRegisteredBindingAndName() {
        val route = MultiplayerSessionRoute.peer(
            gameId = GameId("whodunit"),
            displayName = "Detective",
            roomCode = "",
            resumeExistingSession = true,
        )

        val launch = assertIs<GameShellLaunch.RestoreOwnedMultiplayer>(
            router.restoreOwned(route),
        )

        assertEquals("Detective", launch.route.displayName)
        assertEquals(GameId("whodunit"), router.bindingFor(launch)?.definition?.id)
    }

    @Test
    fun resumableMafiaRouteRestoresRegisteredBindingAndName() {
        val route = MultiplayerSessionRoute.peer(
            gameId = GameId("mafia"),
            displayName = "Villager",
            roomCode = "",
            resumeExistingSession = true,
        )

        val launch = assertIs<GameShellLaunch.RestoreOwnedMultiplayer>(
            router.restoreOwned(route),
        )

        assertEquals("Villager", launch.route.displayName)
        assertEquals(GameId("mafia"), router.bindingFor(launch)?.definition?.id)
    }

    @Test
    fun lastLightRestoresHostAndResumedPeerWithoutCentralGameDispatch() {
        val routes = listOf(
            MultiplayerSessionRoute.host(LastLightIds.GameId, "Host"),
            MultiplayerSessionRoute.peer(
                gameId = LastLightIds.GameId,
                displayName = "Peer",
                roomCode = "",
                resumeExistingSession = true,
            ),
        )
        routes.forEach { route ->
            val launch = assertIs<GameShellLaunch.RestoreOwnedMultiplayer>(router.restoreOwned(route))
            assertEquals(route, launch.route)
            assertEquals(LastLightIds.GameId, router.bindingFor(launch)?.definition?.id)
        }
        assertIs<GameShellLaunch.ResumeMultiplayer>(router.resumeMultiplayer(LastLightIds.GameId, 1, "Peer", object : ResumableSessionSelection {}))
        assertNull(router.resumeMultiplayer(LastLightIds.GameId, 2, "Peer", object : ResumableSessionSelection {}))
    }

    @Test
    fun unknown_or_unsupported_game_route_does_not_fall_through() {
        val route = MultiplayerSessionRoute.peer(
            gameId = GameId("modified-client-game"),
            displayName = "Peer",
            roomCode = "A23456",
        )

        assertNull(router.restoreOwned(route))
    }
}
