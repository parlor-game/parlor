package com.parlor.sdk.codec

import com.parlor.core.ids.PlayerId
import com.parlor.engine.action.GameAction
import com.parlor.engine.phase.GamePhase
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VersionedEnvelopeWireCodecTest {
    @Serializable
    private enum class TestPhase(override val id: String) : GamePhase {
        Active("active"),
        Finished("finished"),
    }

    @Serializable
    private sealed interface TestAction : GameAction {
        @Serializable
        data class SubmitMove(val by: PlayerId, val value: Int) : TestAction

        @Serializable
        data object HostOnlyTick : TestAction
    }

    @Serializable
    private data class TestPublicPayload(
        val round: Int,
        val phase: TestPhase,
        val players: List<Player>,
    )

    @Serializable
    private data class TestPrivatePayload(
        val secretCard: String,
    )

    private data class TestState(
        val round: Int,
        override val phase: TestPhase,
        override val players: List<Player>,
        val privateByPlayer: Map<PlayerId, TestPrivatePayload> = emptyMap(),
        val hostSecretSeed: Long? = null,
    ) : GameState

    private val p1 = PlayerId("seat-0")
    private val p2 = PlayerId("seat-1")
    private val players = listOf(
        Player(p1, "Alice", 0),
        Player(p2, "Bob", 1),
    )

    private val codec = VersionedEnvelopeWireCodec<TestState, TestAction, TestPublicPayload, TestPrivatePayload>(
        schemaVersion = 2,
        actionSerializer = TestAction.serializer(),
        publicSerializer = TestPublicPayload.serializer(),
        privateSerializer = TestPrivatePayload.serializer(),
        toPublicPayload = { state -> TestPublicPayload(state.round, state.phase, state.players) },
        fromPublicPayload = { payload ->
            TestState(
                round = payload.round,
                phase = payload.phase,
                players = payload.players,
            )
        },
        toPrivatePayload = { state, playerId ->
            requireNotNull(state.privateByPlayer[playerId]) { "Missing private state for $playerId" }
        },
        mergePrivatePayload = { publicState, playerId, payload ->
            publicState.copy(privateByPlayer = mapOf(playerId to payload))
        },
        validateAction = { it is TestAction.SubmitMove && it.value in 1..10 },
        validatePublicState = { it.round >= 1 && it.players.size == 2 },
        validatePlayerState = { state, playerId ->
            state.privateByPlayer.keys == setOf(playerId) &&
                state.privateByPlayer.getValue(playerId).secretCard.isNotBlank()
        },
        maxCommandBytes = 256,
        maxProjectionBytes = 1024,
    )

    private fun canonicalHostState(): TestState = TestState(
        round = 3,
        phase = TestPhase.Active,
        players = players,
        privateByPlayer = mapOf(
            p1 to TestPrivatePayload("ACE-SECRET-P1"),
            p2 to TestPrivatePayload("KING-SECRET-P2"),
        ),
        hostSecretSeed = 987_654_321L,
    )

    @Test
    fun roundTripsActionPublicAndPrivateEnvelopesAndRedactsHostState() {
        val action = TestAction.SubmitMove(p1, 5)
        val encodedAction = codec.encodeAction(action)
        assertEquals(action, codec.decodeAction(encodedAction))

        val hostState = canonicalHostState()
        val publicBytes = codec.encodePublic(hostState)
        val publicWire = publicBytes.decodeToString()
        assertFalse("ACE-SECRET-P1" in publicWire)
        assertFalse("KING-SECRET-P2" in publicWire)
        assertFalse("987654321" in publicWire)

        val decodedPublic = codec.decodePublic(publicBytes)
        assertEquals(emptyMap(), decodedPublic.privateByPlayer)
        assertEquals(null, decodedPublic.hostSecretSeed)

        val p1PrivateBytes = codec.encodePrivate(hostState, p1)
        val p1PrivateWire = p1PrivateBytes.decodeToString()
        assertFalse("KING-SECRET-P2" in p1PrivateWire)
        assertFalse("987654321" in p1PrivateWire)

        val p1State = codec.decodePlayer(decodedPublic, p1PrivateBytes, p1)
        assertEquals("ACE-SECRET-P1", p1State.privateByPlayer[p1]?.secretCard)
        assertEquals(setOf(p1), p1State.privateByPlayer.keys)
    }

    @Test
    fun rejectsInvalidActionsWrongSchemaVersionWrongRecipientAndNonPublicBase() {
        assertFailsWith<IllegalArgumentException> {
            codec.encodeAction(TestAction.HostOnlyTick)
        }
        assertFailsWith<IllegalArgumentException> {
            codec.encodeAction(TestAction.SubmitMove(p1, 99))
        }

        val actionBytes = codec.encodeAction(TestAction.SubmitMove(p1, 4))
        val wrongVersionAction = actionBytes.decodeToString()
            .replace(""""schemaVersion":2""", """"schemaVersion":1""")
            .encodeToByteArray()
        assertFailsWith<IllegalArgumentException> {
            codec.decodeAction(wrongVersionAction)
        }

        val hostState = canonicalHostState()
        val publicState = codec.decodePublic(codec.encodePublic(hostState))
        val p1PrivateBytes = codec.encodePrivate(hostState, p1)

        assertFailsWith<IllegalArgumentException> {
            codec.decodePlayer(publicState, p1PrivateBytes, p2)
        }
        assertFailsWith<IllegalArgumentException> {
            codec.decodePlayer(hostState, p1PrivateBytes, p1)
        }

        val wrongVersionPrivate = p1PrivateBytes.decodeToString()
            .replace(""""schemaVersion":2""", """"schemaVersion":3""")
            .encodeToByteArray()
        assertFailsWith<IllegalArgumentException> {
            codec.decodePlayer(publicState, wrongVersionPrivate, p1)
        }

        val unknownFieldPublic = codec.encodePublic(hostState).decodeToString()
            .dropLast(1)
            .plus(""","injected":true}""")
            .encodeToByteArray()
        assertFailsWith<SerializationException> {
            codec.decodePublic(unknownFieldPublic)
        }
    }

    @Test
    fun actionEnvelopeRedactsActionInToString() {
        val envelope = ActionEnvelope(schemaVersion = 2, action = TestAction.SubmitMove(p1, 7))
        val diagnostic = envelope.toString()
        assertFalse("SubmitMove" in diagnostic)
        assertFalse("seat-0" in diagnostic)
        assertTrue("action=<redacted>" in diagnostic)
    }

    @Test
    fun reusesPreparedPublicProjectionAcrossHostFanOutAndPeerDecode() {
        var publicProjections = 0
        var publicValidations = 0
        val countingCodec = VersionedEnvelopeWireCodec<TestState, TestAction, TestPublicPayload, TestPrivatePayload>(
            schemaVersion = 2,
            actionSerializer = TestAction.serializer(),
            publicSerializer = TestPublicPayload.serializer(),
            privateSerializer = TestPrivatePayload.serializer(),
            toPublicPayload = { state ->
                publicProjections += 1
                TestPublicPayload(state.round, state.phase, state.players)
            },
            fromPublicPayload = { payload ->
                TestState(
                    round = payload.round,
                    phase = payload.phase,
                    players = payload.players,
                )
            },
            toPrivatePayload = { state, playerId ->
                requireNotNull(state.privateByPlayer[playerId]) { "Missing private state for $playerId" }
            },
            mergePrivatePayload = { publicState, playerId, payload ->
                publicState.copy(privateByPlayer = mapOf(playerId to payload))
            },
            validatePublicState = {
                publicValidations += 1
                it.round >= 1 && it.players.size == 2
            },
            validatePlayerState = { state, playerId ->
                state.privateByPlayer.keys == setOf(playerId) &&
                    state.privateByPlayer.getValue(playerId).secretCard.isNotBlank()
            },
            maxCommandBytes = 256,
            maxProjectionBytes = 1024,
        )

        val hostState = canonicalHostState()
        val publicBytes1 = countingCodec.encodePublic(hostState)
        val p1Bytes = countingCodec.encodePrivate(hostState, p1)
        val publicBytes2 = countingCodec.encodePublic(hostState)
        val p2Bytes = countingCodec.encodePrivate(hostState, p2)

        assertEquals(1, publicProjections)
        assertEquals(1, publicValidations)
        assertEquals(publicBytes1.decodeToString(), publicBytes2.decodeToString())

        // Mutating caller-owned copy must not corrupt cached wire bytes.
        publicBytes1.fill(0)
        assertEquals(publicBytes2.decodeToString(), countingCodec.encodePublic(hostState).decodeToString())

        val decodedPublic = countingCodec.decodePublic(publicBytes2)
        val validationsBeforeDecodePlayer = publicValidations
        val projectionsBeforeDecodePlayer = publicProjections
        val p1State = countingCodec.decodePlayer(decodedPublic, p1Bytes, p1)
        assertEquals("ACE-SECRET-P1", p1State.privateByPlayer[p1]?.secretCard)
        assertEquals("KING-SECRET-P2", countingCodec.decodePlayer(decodedPublic, p2Bytes, p2).privateByPlayer[p2]?.secretCard)
        assertEquals(validationsBeforeDecodePlayer, publicValidations)
        assertEquals(projectionsBeforeDecodePlayer, publicProjections)

        // Passing hostState directly to decodePlayer must still fail closed.
        assertFailsWith<IllegalArgumentException> {
            countingCodec.decodePlayer(hostState, p1Bytes, p1)
        }
    }
}
