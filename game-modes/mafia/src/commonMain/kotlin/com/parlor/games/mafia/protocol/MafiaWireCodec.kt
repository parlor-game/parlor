package com.parlor.games.mafia.protocol

import com.parlor.core.ids.PlayerId
import com.parlor.core.serialization.requireBoundedJsonNesting
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.projection.MafiaProjectionPolicy
import com.parlor.games.mafia.domain.state.MafiaObservableStateValidator
import com.parlor.games.mafia.domain.state.MafiaPeerSnapshotValidator
import com.parlor.games.mafia.domain.state.MafiaPrivate
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.codec.SdkWireBounds
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Game-owned wire codec for Mafia multiplayer commands and viewer-scoped projections.
 *
 * Preserves Mafia's strict canonical wire JSON format:
 *  - Actions serialize via [MafiaActionCodec].
 *  - Public snapshots serialize `MafiaProjectionPolicy.toPublic(state).state`.
 *  - Private snapshots serialize a recipient-bound [PrivateEnvelope] wrapping
 *    `state.privatePerPlayer[playerId]` (or empty bytes before role assignment).
 */
object MafiaWireCodec : GameWireCodec<MafiaState, MafiaAction> {

    private val json: Json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }

    override fun encodeAction(action: MafiaAction): ByteArray = MafiaActionCodec.encode(action)

    override fun decodeAction(bytes: ByteArray): MafiaAction = MafiaActionCodec.decode(bytes)

    override fun encodePublic(state: MafiaState): ByteArray {
        val publicState = MafiaProjectionPolicy.toPublic(state).state
        return json
            .encodeToString(MafiaState.serializer(), publicState)
            .encodeToByteArray()
            .also(::requireBoundedSnapshot)
    }

    override fun encodePrivate(state: MafiaState, playerId: PlayerId): ByteArray {
        val slice = state.privatePerPlayer[playerId] ?: return ByteArray(0)
        return json
            .encodeToString(PrivateEnvelope.serializer(), PrivateEnvelope(recipient = playerId, slice = slice))
            .encodeToByteArray()
            .also(::requireBoundedSnapshot)
    }

    override fun decodePublic(bytes: ByteArray): MafiaState {
        require(bytes.isNotEmpty()) { "Mafia public snapshot payload is empty" }
        requireBoundedSnapshot(bytes)
        requireBoundedJsonNesting(bytes)
        val publicState = json.decodeFromString(
            MafiaState.serializer(),
            bytes.decodeToString(throwOnInvalidSequence = true),
        )
        val canonical = json
            .encodeToString(MafiaState.serializer(), publicState)
            .encodeToByteArray()
        require(bytes.contentEquals(canonical)) { "Mafia public snapshot payload is not canonical" }
        require(isRedactedPublicState(publicState)) {
            "Mafia public snapshot contains non-public or host-only state"
        }
        MafiaObservableStateValidator.requireValid(publicState)
        return publicState
    }

    override fun decodePlayer(
        publicState: MafiaState,
        privateBytes: ByteArray,
        playerId: PlayerId,
    ): MafiaState {
        // The public half of an atomic snapshot is a trust boundary. Reject a
        // canonical/host projection instead of installing host-only secrets.
        require(isRedactedPublicState(publicState)) {
            "Mafia public snapshot contains non-public or host-only state"
        }
        val ownPrivate = if (privateBytes.isEmpty()) {
            null
        } else {
            requireBoundedSnapshot(privateBytes)
            requireBoundedJsonNesting(privateBytes)
            val decoded = json.decodeFromString(
                PrivateEnvelope.serializer(),
                privateBytes.decodeToString(throwOnInvalidSequence = true),
            )
            val canonical = json
                .encodeToString(PrivateEnvelope.serializer(), decoded)
                .encodeToByteArray()
            require(privateBytes.contentEquals(canonical)) {
                "Mafia private snapshot payload is not canonical"
            }
            require(decoded.recipient == playerId) {
                "Mafia private snapshot recipient mismatch"
            }
            decoded.slice
        }
        require(MafiaPeerSnapshotValidator.isValid(publicState, ownPrivate, playerId)) {
            "Mafia peer snapshot failed invariant validation"
        }
        return publicState.copy(
            privatePerPlayer = ownPrivate?.let { mapOf(playerId to it) } ?: emptyMap(),
        )
    }

    private fun isRedactedPublicState(state: MafiaState): Boolean =
        state.privatePerPlayer.isEmpty() &&
            state.hostOnly.fullRoleMap.isEmpty() &&
            state.hostOnly.randomSeed == 0L &&
            state.hostOnly.nightLog.isEmpty() &&
            state.hostOnly.voteLog.isEmpty()

    private fun requireBoundedSnapshot(bytes: ByteArray) {
        require(bytes.size <= SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES) {
            "Mafia snapshot exceeds ${SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES} bytes"
        }
    }

    @Serializable
    private data class PrivateEnvelope(
        val recipient: PlayerId,
        val slice: MafiaPrivate,
    )
}
