package com.parlor.games.dominoes.protocol

import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.engine.state.Player
import com.parlor.games.dominoes.domain.DominoAction
import com.parlor.games.dominoes.domain.DominoReducer
import com.parlor.games.dominoes.domain.DominoRoster
import com.parlor.games.dominoes.domain.DominoRules
import com.parlor.games.dominoes.domain.DominoSettings
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.domain.DominoValidation
import com.parlor.games.dominoes.protocol.DominoWireFormat.Companion.SCHEMA_VERSION
import com.parlor.sdk.codec.ReplaySnapshotCodec
import kotlinx.serialization.Serializable

/** Authority-only persistence. A complete deterministic replay refuses reducer-impossible states. */
class DominoSnapshotCodec : SnapshotCodec<DominoState> {
    private val reducer = DominoReducer()
    private val delegate = ReplaySnapshotCodec(
        schemaVersion = SCHEMA_VERSION,
        configSerializer = SnapshotConfig.serializer(),
        actionSerializer = DominoAction.serializer(),
        extractConfig = { state ->
            require(DominoValidation.publicState(state)) { "Invalid authority state" }
            SnapshotConfig(
                players = state.players,
                settings = state.public.settings,
                seed = requireNotNull(state.hostOnly.seed) { "Invalid authority state" },
                firstToken = state.hostOnly.firstToken,
            )
        },
        extractHistory = { state -> state.hostOnly.history },
        createInitialState = { config ->
            reducer.initial(config.players, config.settings, config.seed, config.firstToken)
        },
        applyAction = reducer::apply,
        validateConfig = { config ->
            DominoRoster.isValidRoster(config.players) &&
                config.settings.supports(config.players.size) &&
                config.firstToken in 1..DominoRules.MAX_TOKEN
        },
        validateState = DominoValidation::publicState,
        maxHistory = DominoRules.MAX_HISTORY,
        maxBytes = MAX_BYTES,
    )

    override fun encode(state: DominoState): ByteArray = delegate.encode(state)

    override fun decode(payload: ByteArray): DominoState = delegate.decode(payload)

    @Serializable
    private data class SnapshotConfig(
        val players: List<Player>,
        val settings: DominoSettings,
        val seed: Long,
        val firstToken: Long,
    )

    companion object {
        // 8,192 bounded replay entries may contain 64-character multibyte IDs.
        // This authority-only ceiling is separate from the 32 KiB peer projection limit.
        private const val MAX_BYTES = 3_145_728
    }
}
