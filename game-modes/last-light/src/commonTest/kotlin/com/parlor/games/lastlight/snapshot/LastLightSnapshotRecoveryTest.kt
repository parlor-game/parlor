package com.parlor.games.lastlight.snapshot

import com.parlor.core.ids.GameId
import com.parlor.core.ids.SessionId
import com.parlor.core.versioning.SemVer
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.games.lastlight.LastLightGamePlugin
import com.parlor.games.lastlight.LastLightIds
import com.parlor.games.lastlight.LastLightTestFixture
import com.parlor.games.lastlight.domain.action.LastLightAction
import com.parlor.games.lastlight.domain.state.LastLightState
import com.parlor.sdk.local.RestoredSnapshotEnvelope
import com.parlor.sdk.local.SnapshotRecoveryValidation
import com.parlor.sdk.testing.FakeSdkHostServices
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

class LastLightSnapshotRecoveryTest {
    private val fixture = LastLightTestFixture()
    private val plugin = LastLightGamePlugin(fixture.definition)
    private val host = FakeSdkHostServices()

    @Test
    fun aVerifiedLocalSnapshotRestoresExactlyItsSessionAndCanonicalState() = runTest {
        val state = fixture.initial()
        val snapshot = snapshot(state)
        val result = plugin.local.validateRestoredSnapshot(
            envelope = RestoredSnapshotEnvelope(snapshot = snapshot, state = state),
            host = host,
        )
        val restored = assertIs<SnapshotRecoveryValidation.Valid<LastLightState>>(result)
        assertEquals(snapshot.sessionId, restored.config.sessionId)
        assertEquals(state.players, restored.config.players)
        assertEquals(state.hostOnly.randomSeed, restored.config.randomSeed)
        assertEquals(state, restored.state)
    }

    @Test
    fun aSnapshotCannotChangeIdentityModeVersionOrClaimADifferentPhase() = runTest {
        val state = fixture.initial()
        val original = snapshot(state)
        val invalid = listOf(
            original.copy(sessionId = SessionId("s".repeat(65))),
            original.copy(sessionId = SessionId("bad\u202Eid")),
            original.copy(gameId = GameId("mafia")),
            original.copy(engineVersion = SemVer(0, 9, 0)),
            original.copy(engineVersion = SemVer(1, 0, 1)),
            original.copy(engineVersion = SemVer(2, 0, 0)),
            original.copy(metadata = emptyMap()),
            original.copy(metadata = mapOf("playMode" to "LocalP2P")),
            original.copy(metadata = original.metadata + ("unexpected" to "value")),
            original.copy(phaseId = "round-ended"),
        )
        for (snapshot in invalid) {
            assertIs<SnapshotRecoveryValidation.Incompatible<LastLightState>>(
                plugin.local.validateRestoredSnapshot(
                    envelope = RestoredSnapshotEnvelope(snapshot = snapshot, state = state),
                    host = host,
                ),
            )
        }
    }

    @Test
    fun localRecoveryRefusesPausedMultiplayerAndAlreadyCompletedMatches() = runTest {
        val initial = fixture.initial()
        val paused = fixture.accepted(initial, LastLightAction.MarkPlayerDisconnected(initial.players[0].id))
        val completed = fixture.accepted(initial, LastLightAction.EndGame)
        val abandoned = fixture.accepted(paused, LastLightAction.ContinueWithoutPlayer(initial.players[0].id))
        for (state in listOf(paused, completed, abandoned)) {
            val snapshot = snapshot(state)
            assertIs<SnapshotRecoveryValidation.Incompatible<LastLightState>>(
                plugin.local.validateRestoredSnapshot(
                    envelope = RestoredSnapshotEnvelope(snapshot = snapshot, state = state),
                    host = host,
                ),
            )
        }
    }

    @Test
    fun localRecoveryRefusesTamperedCanonicalStateDirectly() = runTest {
        val initial = fixture.initial()
        val tampered = initial.copy(hostOnly = initial.hostOnly.copy(randomSeed = initial.hostOnly.randomSeed + 1L))
        val snapshot = snapshot(initial)
        assertIs<SnapshotRecoveryValidation.Incompatible<LastLightState>>(
            plugin.local.validateRestoredSnapshot(
                envelope = RestoredSnapshotEnvelope(snapshot = snapshot, state = tampered),
                host = host,
            ),
        )
    }

    private fun snapshot(state: LastLightState) = GameSnapshot(
        sessionId = fixture.config().sessionId,
        gameId = LastLightIds.GameId,
        engineVersion = LastLightSnapshotRecovery.VERSION,
        createdAt = Instant.fromEpochSeconds(1),
        phaseId = state.phase.id,
        payload = fixture.definition.snapshotCodec().encode(state),
        metadata = LastLightSnapshotRecovery.metadata(),
    )
}
