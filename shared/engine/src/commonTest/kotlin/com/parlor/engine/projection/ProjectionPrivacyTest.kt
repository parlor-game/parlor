package com.parlor.engine.projection

import com.parlor.core.ids.PlayerId
import com.parlor.engine.phase.GamePhase
import com.parlor.engine.state.GameStateContainer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ProjectionPrivacyTest {
    @Test
    fun diagnostics_omit_private_state_from_containers_and_projections() {
        val player = PlayerId("fixture-player")
        val state = GameStateContainer(
            public = "public-state",
            privatePerPlayer = mapOf(player to "player-private-state"),
            hostOnly = "host-private-state",
            phase = object : GamePhase { override val id = "test" },
            players = emptyList(),
        )
        val stateDiagnostic = state.toString()
        assertFalse("player-private-state" in stateDiagnostic)
        assertFalse("host-private-state" in stateDiagnostic)
        assertEquals("PrivateProjection(redacted)", PrivateProjection(state, player).toString())
        assertEquals("HostProjection(redacted)", HostProjection(state).toString())
    }
}
