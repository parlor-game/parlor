package com.parlor.engine.projection

import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.engine.phase.GamePhase
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.GameStateContainer
import com.parlor.engine.state.Player
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun session_config_to_string_redacts_random_seed() {
        val secretSeed = 9_182_736_455L
        val config = SessionConfig(
            sessionId = SessionId("sess-1"),
            caseId = CaseId("case-1"),
            modeId = ModeId("classic"),
            players = listOf(Player(PlayerId("p1"), "Alice", 0)),
            randomSeed = secretSeed,
        )

        val diagnostic = config.toString()
        assertFalse(secretSeed.toString() in diagnostic)
        assertTrue("randomSeed=<redacted>" in diagnostic)
    }
}
