package com.parlor.games.lastlight.domain

import com.parlor.core.random.RandomSource
import com.parlor.core.result.Result
import com.parlor.core.time.FakeClock
import com.parlor.engine.reducer.DefaultReducerContext
import com.parlor.games.lastlight.LastLightTestFixture
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.projection.LastLightProjectionPolicy
import com.parlor.games.lastlight.domain.rules.LastLightRules
import com.parlor.games.lastlight.ui.flow.multidevice.LastLightBridgeFixture
import com.parlor.games.lastlight.ui.flow.multidevice.lastLightTestConfig
import com.parlor.session.SubmissionReceipt
import com.parlor.session.passandplay.PassAndPlaySessionController
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class LastLightSessionParityTest {
    @Test
    fun the_same_play_and_challenge_trace_reaches_the_same_winner_in_both_topologies() = runTest {
        val seed = 71L
        val lan = LastLightBridgeFixture(this, seed = seed)
        val local = PassAndPlaySessionController(
            definition = lan.definition,
            config = lastLightTestConfig(seed, lan.players),
            reducerContext = DefaultReducerContext(FakeClock(Instant.fromEpochSeconds(0)), RandomSource.seeded(seed)),
            scope = backgroundScope,
        )
        try {
            lan.attachPeers()
            assertEquals(local.currentState(), lan.session.currentState())
            val actions = LastLightTestFixture()
            var transitions = 0
            while (local.currentState().phase != GamePhase.FINISHED) {
                assertTrue(++transitions <= LastLightRules.MAX_HISTORY_ENTRIES)
                val action = actions.legalAction(local.currentState())
                assertTrue(assertIs<Result.Success<SubmissionReceipt>>(local.submit(action)).data.stateChanged)
                lan.perform(action)
                val canonical = local.currentState()
                assertEquals(canonical, lan.session.currentState())
                for ((id, peer) in lan.peers) {
                    assertEquals(
                        LastLightProjectionPolicy.toPlayer(canonical, id).state,
                        peer.controller.privateStateFor(id).value.state,
                    )
                }
            }
            assertNotNull(local.currentState().public.winnerId)
        } finally {
            lan.close()
            local.close()
        }
    }
}
