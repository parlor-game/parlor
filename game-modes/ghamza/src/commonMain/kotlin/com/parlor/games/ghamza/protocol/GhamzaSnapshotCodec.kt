package com.parlor.games.ghamza.protocol

import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.engine.state.Player
import com.parlor.games.ghamza.domain.GhamzaAction
import com.parlor.games.ghamza.domain.GhamzaReducer
import com.parlor.games.ghamza.domain.GhamzaRoster
import com.parlor.games.ghamza.domain.GhamzaSettings
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.ghamza.domain.GhamzaValidation
import com.parlor.games.ghamza.protocol.GhamzaWireFormat.Companion.SCHEMA_VERSION
import com.parlor.sdk.codec.ReplaySnapshotCodec
import com.parlor.sdk.codec.SdkWireBounds
import kotlinx.serialization.Serializable

/** Authority-only persistence. A complete deterministic replay refuses reducer-impossible states. */
class GhamzaSnapshotCodec : SnapshotCodec<GhamzaState> {
    private val reducer = GhamzaReducer()
    private val delegate = ReplaySnapshotCodec<GhamzaState, GhamzaAction, ReplayConfig>(
        schemaVersion = SCHEMA_VERSION,
        configSerializer = ReplayConfig.serializer(),
        actionSerializer = GhamzaAction.serializer(),
        extractConfig = { state ->
            ReplayConfig(
                players = state.players,
                settings = state.public.settings,
                seed = requireNotNull(state.hostOnly.seed) { "Missing authority seed" },
                firstToken = state.hostOnly.firstToken,
            )
        },
        extractHistory = { state -> state.hostOnly.history },
        createInitialState = { config ->
            reducer.initial(config.players, config.settings, config.seed, config.firstToken)
        },
        applyAction = reducer::apply,
        validateConfig = { config ->
            GhamzaRoster.isValidRoster(config.players) &&
                config.firstToken in MIN_TOKEN..GhamzaReducer.MAX_TOKEN
        },
        validateState = GhamzaValidation::publicState,
        maxHistory = GhamzaReducer.MAX_HISTORY,
        maxBytes = MAX_BYTES,
    )

    override fun encode(state: GhamzaState): ByteArray = delegate.encode(state)

    override fun decode(payload: ByteArray): GhamzaState = delegate.decode(payload)

    @Serializable
    private data class ReplayConfig(
        val players: List<Player>,
        val settings: GhamzaSettings,
        val seed: Long,
        val firstToken: Long,
    )

    companion object {
        private const val MIN_TOKEN: Long = 1L
        private const val MAX_BYTES: Int = SdkWireBounds.DEFAULT_AUTHORITY_SNAPSHOT_BYTES
    }
}
