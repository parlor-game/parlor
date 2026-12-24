package com.parlor.games.dominoes.protocol

import com.parlor.core.ids.PlayerId
import com.parlor.engine.state.Player
import com.parlor.games.dominoes.domain.DominoAction
import com.parlor.games.dominoes.domain.DominoActionValidation
import com.parlor.games.dominoes.domain.DominoAuthority
import com.parlor.games.dominoes.domain.DominoHostOnly
import com.parlor.games.dominoes.domain.DominoPhase
import com.parlor.games.dominoes.domain.DominoPrivate
import com.parlor.games.dominoes.domain.DominoProjection
import com.parlor.games.dominoes.domain.DominoPublic
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.domain.DominoValidation
import com.parlor.games.dominoes.protocol.DominoWireFormat.Companion.SCHEMA_VERSION
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.codec.VersionedEnvelopeWireCodec
import kotlinx.serialization.Serializable

/** Separate DTOs cannot accidentally serialize host buckets. Every payload is bounded and canonical. */
object DominoCodec {
    const val MAX_COMMAND_BYTES: Int = 2_048
    const val MAX_PROJECTION_BYTES: Int = 32_768

    val wireCodec: GameWireCodec<DominoState, DominoAction> = VersionedEnvelopeWireCodec(
        schemaVersion = SCHEMA_VERSION,
        actionSerializer = DominoAction.serializer(),
        publicSerializer = PublicPayload.serializer(),
        privateSerializer = DominoPrivate.serializer(),
        toPublicPayload = { state ->
            val safe = DominoProjection.toPublic(state).state
            PublicPayload(public = safe.public, phase = safe.phase, players = safe.players)
        },
        fromPublicPayload = { payload ->
            DominoState(
                public = payload.public,
                privatePerPlayer = emptyMap(),
                hostOnly = DominoHostOnly(),
                phase = payload.phase,
                players = payload.players,
            )
        },
        toPrivatePayload = { state, playerId ->
            val own = DominoProjection.toPlayer(state, playerId).state
            requireNotNull(own.privatePerPlayer[playerId]) { "Invalid private game state" }
        },
        mergePrivatePayload = { publicState, playerId, payload ->
            publicState.copy(privatePerPlayer = mapOf(playerId to payload))
        },
        validateAction = { action ->
            DominoAuthority.isPlayerAction(action) && DominoActionValidation.valid(action)
        },
        validatePublicState = DominoValidation::publicState,
        validatePlayerState = DominoValidation::playerState,
        maxCommandBytes = MAX_COMMAND_BYTES,
        maxProjectionBytes = MAX_PROJECTION_BYTES,
    )

    fun encodeAction(action: DominoAction): ByteArray = wireCodec.encodeAction(action)

    fun decodeAction(bytes: ByteArray): DominoAction = wireCodec.decodeAction(bytes)

    fun encodePublic(state: DominoState): ByteArray = wireCodec.encodePublic(state)

    fun decodePublic(bytes: ByteArray): DominoState = wireCodec.decodePublic(bytes)

    fun encodePrivate(state: DominoState, id: PlayerId): ByteArray = wireCodec.encodePrivate(state, id)

    fun decodePlayer(public: DominoState, bytes: ByteArray, id: PlayerId): DominoState =
        wireCodec.decodePlayer(public, bytes, id)

    @Serializable
    private data class PublicPayload(
        val public: DominoPublic,
        val phase: DominoPhase,
        val players: List<Player>,
    )
}
