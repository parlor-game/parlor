package com.parlor.games.wordimpostor.protocol

import com.parlor.core.ids.PlayerId
import com.parlor.engine.state.Player
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorActionValidation
import com.parlor.games.wordimpostor.domain.WordImpostorAuthority
import com.parlor.games.wordimpostor.domain.WordImpostorHostOnly
import com.parlor.games.wordimpostor.domain.WordImpostorPhase
import com.parlor.games.wordimpostor.domain.WordImpostorPrivate
import com.parlor.games.wordimpostor.domain.WordImpostorProjection
import com.parlor.games.wordimpostor.domain.WordImpostorPublic
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.domain.WordImpostorValidation
import com.parlor.games.wordimpostor.protocol.WordImpostorWireFormat.Companion.SCHEMA_VERSION
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.codec.SdkWireBounds
import com.parlor.sdk.codec.VersionedEnvelopeWireCodec
import kotlinx.serialization.Serializable

/** Separate DTOs cannot accidentally serialize host buckets. Every payload is bounded and canonical. */
object WordImpostorCodec {
    const val MAX_COMMAND_BYTES: Int = SdkWireBounds.DEFAULT_GAME_COMMAND_BYTES
    const val MAX_PROJECTION_BYTES: Int = SdkWireBounds.DEFAULT_GAME_PROJECTION_BYTES

    val wireCodec: GameWireCodec<WordImpostorState, WordImpostorAction> =
        VersionedEnvelopeWireCodec(
            schemaVersion = SCHEMA_VERSION,
            actionSerializer = WordImpostorAction.serializer(),
            publicSerializer = PublicPayload.serializer(),
            privateSerializer = WordImpostorPrivate.serializer(),
            toPublicPayload = { state ->
                val safe = WordImpostorProjection.toPublic(state).state
                PublicPayload(public = safe.public, phase = safe.phase, players = safe.players)
            },
            fromPublicPayload = { payload ->
                WordImpostorState(
                    public = payload.public,
                    privatePerPlayer = emptyMap(),
                    hostOnly = WordImpostorHostOnly(),
                    phase = payload.phase,
                    players = payload.players,
                )
            },
            toPrivatePayload = { state, playerId ->
                val own = WordImpostorProjection.toPlayer(state, playerId).state
                requireNotNull(own.privatePerPlayer[playerId]) { "Invalid private game state" }
            },
            mergePrivatePayload = { publicState, playerId, payload ->
                publicState.copy(privatePerPlayer = mapOf(playerId to payload))
            },
            validateAction = { action ->
                WordImpostorAuthority.isPlayerAction(action) && WordImpostorActionValidation.valid(action)
            },
            validatePublicState = WordImpostorValidation::publicState,
            validatePlayerState = WordImpostorValidation::playerState,
            maxCommandBytes = MAX_COMMAND_BYTES,
            maxProjectionBytes = MAX_PROJECTION_BYTES,
        )

    fun encodeAction(action: WordImpostorAction): ByteArray = wireCodec.encodeAction(action)

    fun decodeAction(bytes: ByteArray): WordImpostorAction = wireCodec.decodeAction(bytes)

    fun encodePublic(state: WordImpostorState): ByteArray = wireCodec.encodePublic(state)

    fun decodePublic(bytes: ByteArray): WordImpostorState = wireCodec.decodePublic(bytes)

    fun encodePrivate(state: WordImpostorState, id: PlayerId): ByteArray = wireCodec.encodePrivate(state, id)

    fun decodePlayer(public: WordImpostorState, bytes: ByteArray, id: PlayerId): WordImpostorState =
        wireCodec.decodePlayer(public, bytes, id)

    @Serializable
    private data class PublicPayload(
        val public: WordImpostorPublic,
        val phase: WordImpostorPhase,
        val players: List<Player>,
    )
}
