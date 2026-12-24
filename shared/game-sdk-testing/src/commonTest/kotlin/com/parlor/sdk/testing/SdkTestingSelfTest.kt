package com.parlor.sdk.testing

import com.parlor.content.pack.ContentPack
import com.parlor.content.pack.ContentPackMetadata
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.PlayerId
import com.parlor.core.result.DataError
import com.parlor.core.result.Result
import com.parlor.engine.action.GameAction
import com.parlor.engine.phase.GamePhase
import com.parlor.engine.projection.HostProjection
import com.parlor.engine.projection.PrivateProjection
import com.parlor.engine.projection.ProjectionPolicy
import com.parlor.engine.projection.PublicProjection
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.sdk.codec.VersionedEnvelopeWireCodec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SdkTestingSelfTest {
    @Serializable
    private enum class DemoPhase(override val id: String) : GamePhase {
        Turn("turn"),
    }

    @Serializable
    private sealed interface DemoAction : GameAction {
        @Serializable
        data class Play(val by: PlayerId, val card: Int) : DemoAction
    }

    @Serializable
    private data class DemoPublic(val round: Int, val phase: DemoPhase, val players: List<Player>)

    @Serializable
    private data class DemoPrivate(val handToken: String)

    private data class DemoState(
        val round: Int,
        override val phase: DemoPhase,
        override val players: List<Player>,
        val privateByPlayer: Map<PlayerId, DemoPrivate> = emptyMap(),
        val hostSecret: String? = null,
    ) : GameState

    private val projectionPolicy = object : ProjectionPolicy<DemoState> {
        override fun toPublic(state: DemoState) = PublicProjection(
            state.copy(privateByPlayer = emptyMap(), hostSecret = null),
        )

        override fun toPlayer(state: DemoState, playerId: PlayerId) = PrivateProjection(
            state.copy(
                privateByPlayer = state.privateByPlayer[playerId]?.let { mapOf(playerId to it) }.orEmpty(),
                hostSecret = null,
            ),
            playerId,
        )

        override fun toHost(state: DemoState) = HostProjection(state)
    }

    private val codec = VersionedEnvelopeWireCodec<DemoState, DemoAction, DemoPublic, DemoPrivate>(
        schemaVersion = 1,
        actionSerializer = DemoAction.serializer(),
        publicSerializer = DemoPublic.serializer(),
        privateSerializer = DemoPrivate.serializer(),
        toPublicPayload = { state -> DemoPublic(state.round, state.phase, state.players) },
        fromPublicPayload = { payload -> DemoState(payload.round, payload.phase, payload.players) },
        toPrivatePayload = { state, playerId -> state.privateByPlayer.getValue(playerId) },
        mergePrivatePayload = { publicState, playerId, payload ->
            publicState.copy(privateByPlayer = mapOf(playerId to payload))
        },
        maxCommandBytes = 256,
        maxProjectionBytes = 1024,
    )

    @Test
    fun contractVerifierValidatesWireCodecRedactionScalarsAndRosterBounds() {
        val p0 = PlayerId("seat-0")
        val p1 = PlayerId("seat-1")
        val state = DemoState(
            round = 1,
            phase = DemoPhase.Turn,
            players = listOf(Player(p0, "Alice", 0), Player(p1, "Bob", 1)),
            privateByPlayer = mapOf(
                p0 to DemoPrivate("SECRET-ALICE-TOKEN"),
                p1 to DemoPrivate("SECRET-BOB-TOKEN"),
            ),
            hostSecret = "HOST-ONLY-DECK-SEED",
        )

        GameSdkContractVerifier.assertWireCodecRoundTripAndFailClosed(
            codec = codec,
            sampleAction = DemoAction.Play(p0, 3),
            canonicalState = state,
            playerId = p0,
            otherPlayerId = p1,
            maxCommandBytes = 256,
            maxProjectionBytes = 1024,
        )
        GameSdkContractVerifier.assertProjectionRedaction(
            projectionPolicy = projectionPolicy,
            codec = codec,
            canonicalState = state,
            secretOwner = p0,
            otherPlayer = p1,
            secretSentinels = listOf("SECRET-ALICE-TOKEN", "HOST-ONLY-DECK-SEED"),
        )
        GameSdkContractVerifier.assertDisplayScalarBoundaries()
        GameSdkContractVerifier.assertRosterBounds(supportedCounts = 2..6)
    }

    @Test
    fun fakeSdkHostServicesTracksClockRandomVisibilityContentPacksAndCases() = runTest {
        val host = FakeSdkHostServices(initialSeed = 1234L)
        val start = host.clock.now()
        host.clock.advance(5_000L)
        assertEquals(start.toEpochMilliseconds() + 5_000L, host.clock.now().toEpochMilliseconds())

        val id1 = host.randomId128()
        val id2 = host.randomId128()
        assertEquals(32, id1.length)
        assertTrue(id1.all { it in '0'..'9' || it in 'a'..'f' })
        assertTrue(id1 != id2)

        assertTrue(host.currentVisibility().isForeground)
        host.setForeground(false)
        assertFalse(host.currentVisibility().isForeground)
        assertTrue(host.currentVisibility().privateContentCovered)
        assertEquals(1L, host.currentVisibility().privacyEpoch)

        val pack = ContentPack(
            metadata = ContentPackMetadata(
                id = "starter",
                version = 1,
                gameId = GameId("demo-game"),
                gameVersions = 1..1,
                locales = setOf("en"),
                itemCount = 2,
            ),
            itemIds = listOf("item-a", "item-b"),
        )
        assertEquals(emptySet(), host.contentPacks.used(pack))
        assertTrue(host.contentPacks.record(pack, "item-a"))
        assertEquals(setOf("item-a"), host.contentPacks.used(pack))
        assertEquals(setOf(0), host.contentPacks.usedOrdinals(pack))
        assertFalse(host.contentPacks.record(pack, "unknown-item"))

        host.contentPacks.failNextRecord = true
        assertFalse(host.contentPacks.record(pack, "item-b"))
        assertTrue(host.contentPacks.reset(pack))
        assertEquals(emptySet(), host.contentPacks.used(pack))

        val cases = host.caseCatalog.listCases(GameId("demo-game"))
        assertEquals(Result.Success(emptyList()), cases)
        val missing = host.caseCatalog.loadCase(
            caseId = CaseId("missing"),
            payloadValidator = object : com.parlor.content.validation.PayloadValidator<Unit> {
                override val gameId: String = "demo-game"
                override fun validate(envelope: com.parlor.content.schema.CaseEnvelope) = Result.Success(Unit)
            },
        )
        assertEquals(Result.Failure(DataError.NotFound), missing)
    }
}
