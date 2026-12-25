package com.parlor.games.wordimpostor.protocol

import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.engine.state.Player
import com.parlor.games.wordimpostor.content.WordImpostorPacks
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorReducer
import com.parlor.games.wordimpostor.domain.WordImpostorRoster
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.domain.WordImpostorValidation
import com.parlor.games.wordimpostor.protocol.WordImpostorWireFormat.Companion.SCHEMA_VERSION
import com.parlor.sdk.codec.ReplaySnapshotCodec
import com.parlor.sdk.codec.SdkWireBounds
import kotlinx.serialization.Serializable

/** Authority-only persistence. A complete deterministic replay refuses reducer-impossible states. */
class WordImpostorSnapshotCodec : SnapshotCodec<WordImpostorState> {
    private val reducer = WordImpostorReducer()

    private val delegate = ReplaySnapshotCodec(
        schemaVersion = SCHEMA_VERSION,
        configSerializer = SnapshotConfig.serializer(),
        actionSerializer = WordImpostorAction.serializer(),
        extractConfig = { state ->
            require(WordImpostorValidation.publicState(state)) { "Invalid authority state" }
            SnapshotConfig(
                players = state.players,
                settings = state.public.settings,
                seed = requireNotNull(state.hostOnly.seed) { "Missing authority seed" },
                firstToken = state.hostOnly.firstToken,
                startingCycle = state.hostOnly.startingCycle,
            )
        },
        extractHistory = { state -> state.hostOnly.history },
        createInitialState = { config ->
            reducer.initial(
                players = config.players,
                settings = config.settings,
                seed = config.seed,
                token = config.firstToken,
                used = config.startingCycle,
            )
        },
        applyAction = reducer::apply,
        validateConfig = { config ->
            WordImpostorRoster.isValidRoster(config.players) &&
                config.settings.supports(config.players.size) &&
                config.firstToken in MIN_TOKEN..WordImpostorReducer.MAX_TOKEN &&
                WordImpostorPacks.isValidCycle(config.settings.topic, config.startingCycle)
        },
        validateState = WordImpostorValidation::publicState,
        maxHistory = WordImpostorReducer.MAX_HISTORY,
        maxBytes = MAX_BYTES,
    )

    override fun encode(state: WordImpostorState): ByteArray = delegate.encode(state)

    override fun decode(payload: ByteArray): WordImpostorState = delegate.decode(payload)

    @Serializable
    private data class SnapshotConfig(
        val players: List<Player>,
        val settings: WordImpostorSettings,
        val seed: Long,
        val firstToken: Long,
        val startingCycle: Set<Int>,
    )

    companion object {
        private const val MIN_TOKEN = 1L
        private const val MAX_BYTES = SdkWireBounds.DEFAULT_AUTHORITY_SNAPSHOT_BYTES
    }
}
