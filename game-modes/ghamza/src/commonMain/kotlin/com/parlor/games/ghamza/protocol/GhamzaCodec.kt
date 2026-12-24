package com.parlor.games.ghamza.protocol

import com.parlor.core.ids.PlayerId
import com.parlor.engine.state.Player
import com.parlor.games.ghamza.domain.GhamzaAction
import com.parlor.games.ghamza.domain.GhamzaActionValidation
import com.parlor.games.ghamza.domain.GhamzaAuthority
import com.parlor.games.ghamza.domain.GhamzaHostOnly
import com.parlor.games.ghamza.domain.GhamzaPhase
import com.parlor.games.ghamza.domain.GhamzaPrivate
import com.parlor.games.ghamza.domain.GhamzaProjection
import com.parlor.games.ghamza.domain.GhamzaPublic
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.ghamza.domain.GhamzaValidation
import com.parlor.games.ghamza.protocol.GhamzaWireFormat.Companion.SCHEMA_VERSION
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.codec.SdkWireBounds
import com.parlor.sdk.codec.VersionedEnvelopeWireCodec
import kotlinx.serialization.Serializable

/** Separate DTOs cannot accidentally serialize host buckets. Every payload is bounded and canonical. */
object GhamzaCodec {
    const val MAX_COMMAND_BYTES: Int = SdkWireBounds.DEFAULT_GAME_COMMAND_BYTES
    const val MAX_PROJECTION_BYTES: Int = SdkWireBounds.DEFAULT_GAME_PROJECTION_BYTES

    val wireCodec: GameWireCodec<GhamzaState, GhamzaAction> =
        VersionedEnvelopeWireCodec<GhamzaState, GhamzaAction, PublicPayload, GhamzaPrivate>(
            schemaVersion = SCHEMA_VERSION,
            actionSerializer = GhamzaAction.serializer(),
            publicSerializer = PublicPayload.serializer(),
            privateSerializer = GhamzaPrivate.serializer(),
            toPublicPayload = { state ->
                val safe = GhamzaProjection.toPublic(state).state
                PublicPayload(public = safe.public, phase = safe.phase, players = safe.players)
            },
            fromPublicPayload = { payload ->
                GhamzaState(payload.public, emptyMap(), GhamzaHostOnly(), payload.phase, payload.players)
            },
            toPrivatePayload = { state, playerId ->
                val own = GhamzaProjection.toPlayer(state, playerId).state
                requireNotNull(own.privatePerPlayer[playerId]) { "Invalid private game state" }
            },
            mergePrivatePayload = { publicState, playerId, payload ->
                publicState.copy(privatePerPlayer = mapOf(playerId to payload))
            },
            validateAction = { action ->
                GhamzaAuthority.isPlayerAction(action) && GhamzaActionValidation.valid(action)
            },
            validatePublicState = GhamzaValidation::publicState,
            validatePlayerState = GhamzaValidation::playerState,
            maxCommandBytes = MAX_COMMAND_BYTES,
            maxProjectionBytes = MAX_PROJECTION_BYTES,
        )

    fun encodeAction(action: GhamzaAction): ByteArray = wireCodec.encodeAction(action)

    fun decodeAction(bytes: ByteArray): GhamzaAction = wireCodec.decodeAction(bytes)

    fun encodePublic(state: GhamzaState): ByteArray = wireCodec.encodePublic(state)

    fun decodePublic(bytes: ByteArray): GhamzaState = wireCodec.decodePublic(bytes)

    fun encodePrivate(state: GhamzaState, id: PlayerId): ByteArray = wireCodec.encodePrivate(state, id)

    fun decodePlayer(public: GhamzaState, bytes: ByteArray, id: PlayerId): GhamzaState =
        wireCodec.decodePlayer(public, bytes, id)

    @Serializable
    private data class PublicPayload(
        val public: GhamzaPublic,
        val phase: GhamzaPhase,
        val players: List<Player>,
    )
}
