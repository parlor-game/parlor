package com.parlor.sdk.codec

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.versioning.SemVer
import com.parlor.engine.action.GameAction
import com.parlor.engine.phase.GamePhase
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReplaySnapshotCodecTest {
    private enum class CounterPhase(override val id: String) : GamePhase {
        Playing("playing"),
        Done("done"),
    }

    @Serializable
    private data class CounterConfig(
        val seed: Long,
        val players: List<Player>,
        val target: Int,
    )

    @Serializable
    private sealed interface CounterAction : GameAction {
        @Serializable
        data class Add(val amount: Int) : CounterAction
    }

    private data class CounterState(
        val config: CounterConfig,
        val total: Int,
        val history: List<CounterAction>,
        override val phase: CounterPhase,
    ) : GameState {
        override val players: List<Player> get() = config.players
    }

    private fun initial(config: CounterConfig): CounterState = CounterState(
        config = config,
        total = 0,
        history = emptyList(),
        phase = CounterPhase.Playing,
    )

    private fun reduce(state: CounterState, action: CounterAction): CounterState {
        if (state.phase == CounterPhase.Done) return state
        val add = action as CounterAction.Add
        if (add.amount <= 0) return state
        val nextTotal = state.total + add.amount
        val nextPhase = if (nextTotal >= state.config.target) CounterPhase.Done else CounterPhase.Playing
        return state.copy(
            total = nextTotal,
            history = state.history + action,
            phase = nextPhase,
        )
    }

    private val codec = ReplaySnapshotCodec(
        schemaVersion = 1,
        configSerializer = CounterConfig.serializer(),
        actionSerializer = CounterAction.serializer(),
        extractConfig = { it.config },
        extractHistory = { it.history },
        createInitialState = ::initial,
        applyAction = ::reduce,
        validateConfig = { it.target > 0 && it.players.isNotEmpty() },
        validateState = { it.total >= 0 },
        maxHistory = 16,
    )

    private val sampleConfig = CounterConfig(
        seed = 42L,
        players = listOf(Player(PlayerId("p1"), "Alice", 0)),
        target = 10,
    )

    @Test
    fun roundTripsDeterministicallyReplayedStateAndBuildsGameSnapshotEnvelope() {
        var state = initial(sampleConfig)
        state = reduce(state, CounterAction.Add(4))
        state = reduce(state, CounterAction.Add(6))

        val payload = codec.encode(state)
        assertEquals(state, codec.decode(payload))

        val snapshot = codec.encodeGameSnapshot(
            sessionId = SessionId("sess-1"),
            gameId = GameId("counter-game"),
            engineVersion = SemVer(1, 0, 0),
            createdAt = Instant.fromEpochMilliseconds(1_000L),
            state = state,
            metadata = mapOf("playMode" to "pass_and_play"),
        )
        assertEquals("done", snapshot.phaseId)
        assertEquals(mapOf("playMode" to "pass_and_play"), snapshot.metadata)
        assertEquals(state, codec.decode(snapshot.payload))
    }

    @Test
    fun rejectsTamperedStateNoOpHistorySchemaMismatchAndExcessiveHistory() {
        val valid = reduce(initial(sampleConfig), CounterAction.Add(3))
        val tampered = valid.copy(total = 999)
        assertFailsWith<IllegalArgumentException> {
            codec.encode(tampered)
        }

        val payload = codec.encode(valid)
        val wrongVersion = payload.decodeToString()
            .replace(""""schemaVersion":1""", """"schemaVersion":2""")
            .encodeToByteArray()
        assertFailsWith<IllegalArgumentException> {
            codec.decode(wrongVersion)
        }

        val noOpPayload = CanonicalJsonWireFormat.encode(
            ReplaySnapshotPayload.serializer(CounterConfig.serializer(), CounterAction.serializer()),
            ReplaySnapshotPayload(
                schemaVersion = 1,
                config = sampleConfig,
                history = listOf(CounterAction.Add(0)),
            ),
            maxBytes = 4096,
        )
        assertFailsWith<IllegalArgumentException> {
            codec.decode(noOpPayload)
        }

        val tooLongHistory = CanonicalJsonWireFormat.encode(
            ReplaySnapshotPayload.serializer(CounterConfig.serializer(), CounterAction.serializer()),
            ReplaySnapshotPayload(
                schemaVersion = 1,
                config = sampleConfig.copy(target = 100),
                history = List(17) { CounterAction.Add(1) },
            ),
            maxBytes = 8192,
        )
        assertFailsWith<IllegalArgumentException> {
            codec.decode(tooLongHistory)
        }
    }

    @Test
    fun incrementalReplayMemoReplaysOnlyTailActionsAndFallsBackOnMismatch() {
        var applyCalls = 0
        val countingCodec = ReplaySnapshotCodec(
            schemaVersion = 1,
            configSerializer = CounterConfig.serializer(),
            actionSerializer = CounterAction.serializer(),
            extractConfig = { it.config },
            extractHistory = { it.history },
            createInitialState = ::initial,
            applyAction = { state, action ->
                applyCalls += 1
                reduce(state, action)
            },
            validateConfig = { it.target > 0 && it.players.isNotEmpty() },
            validateState = { it.total >= 0 },
            maxHistory = 32,
        )
        val config = sampleConfig.copy(target = 100)
        var state = initial(config)
        repeat(10) {
            state = reduce(state, CounterAction.Add(1))
            val encoded = countingCodec.encode(state)
            assertEquals(state, codec.decode(encoded))
        }
        // Without incremental memo, 10 saves would invoke applyAction 1+2+...+10 = 55 times.
        assertEquals(10, applyCalls)

        // Encoding the exact same state again requires zero reducer invocations.
        countingCodec.encode(state)
        assertEquals(10, applyCalls)

        // Tampered state after a warm memo still fails closed.
        assertFailsWith<IllegalArgumentException> {
            countingCodec.encode(state.copy(total = 999))
        }

        // Diverged history falls back cleanly to full replay and updates the memo.
        var diverged = initial(config)
        diverged = reduce(diverged, CounterAction.Add(5))
        diverged = reduce(diverged, CounterAction.Add(2))
        val divergedBytes = countingCodec.encode(diverged)
        assertEquals(diverged, codec.decode(divergedBytes))

        val beforeNext = applyCalls
        val extended = reduce(diverged, CounterAction.Add(3))
        val extendedBytes = countingCodec.encode(extended)
        assertEquals(extended, codec.decode(extendedBytes))
        assertEquals(beforeNext + 1, applyCalls)
    }
}
