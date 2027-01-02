package com.parlor.sdk.codec

import com.parlor.core.ids.PlayerId
import com.parlor.engine.action.GameAction
import com.parlor.engine.state.GameState
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Wire envelope for game commands. */
@Serializable
data class ActionEnvelope<A>(
    val schemaVersion: Int,
    val action: A,
) {
    override fun toString(): String = "ActionEnvelope(schemaVersion=$schemaVersion, action=<redacted>)"
}

/** Wire envelope for public state projections. */
@Serializable
data class PublicEnvelope<PublicPayload>(
    val schemaVersion: Int,
    val state: PublicPayload,
)

/** Wire envelope for recipient-scoped private state projections. */
@Serializable
data class PrivateEnvelope<PrivatePayload>(
    val schemaVersion: Int,
    val recipient: PlayerId,
    val state: PrivatePayload,
) {
    override fun toString(): String = "PrivateEnvelope(schemaVersion=$schemaVersion, recipient=$recipient, state=<redacted>)"
}

/**
 * Reusable canonical JSON wire codec with separate DTO envelopes for commands,
 * public projections, and recipient-scoped private projections.
 *
 * Separating [PublicPayload] and [PrivatePayload] prevents host-only buckets
 * from entering peer wire payloads, while strict canonical decoding rejects
 * unknown keys, mismatched schema versions, mismatched recipients, excessive
 * JSON nesting, and oversized payloads.
 */
@OptIn(ExperimentalAtomicApi::class)
class VersionedEnvelopeWireCodec<S : GameState, A : GameAction, PublicPayload, PrivatePayload>(
    private val schemaVersion: Int,
    actionSerializer: KSerializer<A>,
    publicSerializer: KSerializer<PublicPayload>,
    privateSerializer: KSerializer<PrivatePayload>,
    private val toPublicPayload: (S) -> PublicPayload,
    private val fromPublicPayload: (PublicPayload) -> S,
    private val toPrivatePayload: (S, PlayerId) -> PrivatePayload,
    private val mergePrivatePayload: (S, PlayerId, PrivatePayload) -> S,
    private val validateAction: (A) -> Boolean = { true },
    private val validatePublicState: (S) -> Boolean = { true },
    private val validatePlayerState: (S, PlayerId) -> Boolean = { _, _ -> true },
    private val maxCommandBytes: Int = SdkWireBounds.DEFAULT_GAME_COMMAND_BYTES,
    private val maxProjectionBytes: Int = SdkWireBounds.DEFAULT_GAME_PROJECTION_BYTES,
    json: Json = CanonicalJsonWireFormat.json,
) : GameWireCodec<S, A> {
    private class PreparedPublic<S>(
        val sourceState: S,
        val publicState: S,
        val encodedBytes: ByteArray?,
    )

    private val strictFormat: Json = CanonicalJsonWireFormat.resolveStrictFormat(json)
    private val actionEnvelopeSerializer = ActionEnvelope.serializer(actionSerializer)
    private val publicEnvelopeSerializer = PublicEnvelope.serializer(publicSerializer)
    private val privateEnvelopeSerializer = PrivateEnvelope.serializer(privateSerializer)
    private val lastEncodedPublic = AtomicReference<PreparedPublic<S>?>(null)
    private val lastDecodedPublic = AtomicReference<S?>(null)

    init {
        require(schemaVersion > 0) { "Schema version must be positive" }
        require(maxCommandBytes in 1..SdkWireBounds.MAX_PROTOCOL_COMMAND_BYTES) {
            "Command payload limit must be within protocol bounds"
        }
        require(maxProjectionBytes in 1..SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES) {
            "Projection payload limit must be within protocol bounds"
        }
    }

    override fun encodeAction(action: A): ByteArray {
        require(validateAction(action)) { "Invalid game action" }
        return CanonicalJsonWireFormat.encodeStrict(
            serializer = actionEnvelopeSerializer,
            value = ActionEnvelope(schemaVersion = schemaVersion, action = action),
            maxBytes = maxCommandBytes,
            strictFormat = strictFormat,
        )
    }

    override fun decodeAction(bytes: ByteArray): A {
        val envelope = CanonicalJsonWireFormat.decodeStrict(
            serializer = actionEnvelopeSerializer,
            bytes = bytes,
            maxBytes = maxCommandBytes,
            strictFormat = strictFormat,
        )
        require(envelope.schemaVersion == schemaVersion) { "Unsupported action schema version" }
        require(validateAction(envelope.action)) { "Invalid game action" }
        return envelope.action
    }

    override fun encodePublic(state: S): ByteArray {
        val cached = lastEncodedPublic.load()
        if (cached != null && cached.sourceState === state && cached.encodedBytes != null) {
            return cached.encodedBytes.copyOf()
        }
        val payload = toPublicPayload(state)
        val sanitized = fromPublicPayload(payload)
        require(validatePublicState(sanitized)) { "Invalid public game state" }
        val encoded = CanonicalJsonWireFormat.encodeStrict(
            serializer = publicEnvelopeSerializer,
            value = PublicEnvelope(schemaVersion = schemaVersion, state = payload),
            maxBytes = maxProjectionBytes,
            strictFormat = strictFormat,
        )
        lastEncodedPublic.store(
            PreparedPublic(sourceState = state, publicState = sanitized, encodedBytes = encoded),
        )
        return encoded.copyOf()
    }

    override fun decodePublic(bytes: ByteArray): S {
        val envelope = CanonicalJsonWireFormat.decodeStrict(
            serializer = publicEnvelopeSerializer,
            bytes = bytes,
            maxBytes = maxProjectionBytes,
            strictFormat = strictFormat,
        )
        require(envelope.schemaVersion == schemaVersion) { "Unsupported public projection schema version" }
        val state = fromPublicPayload(envelope.state)
        require(validatePublicState(state)) { "Invalid public game state" }
        lastDecodedPublic.store(state)
        return state
    }

    override fun encodePrivate(state: S, playerId: PlayerId): ByteArray {
        val cached = lastEncodedPublic.load()
        val publicState = if (cached != null && cached.sourceState === state) {
            cached.publicState
        } else {
            val sanitized = fromPublicPayload(toPublicPayload(state))
            require(validatePublicState(sanitized)) { "Invalid public game state" }
            lastEncodedPublic.store(
                PreparedPublic(sourceState = state, publicState = sanitized, encodedBytes = null),
            )
            sanitized
        }
        val payload = toPrivatePayload(state, playerId)
        val playerState = mergePrivatePayload(publicState, playerId, payload)
        require(validatePlayerState(playerState, playerId)) { "Invalid private game state" }
        return CanonicalJsonWireFormat.encodeStrict(
            serializer = privateEnvelopeSerializer,
            value = PrivateEnvelope(
                schemaVersion = schemaVersion,
                recipient = playerId,
                state = payload,
            ),
            maxBytes = maxProjectionBytes,
            strictFormat = strictFormat,
        )
    }

    override fun decodePlayer(publicState: S, privateBytes: ByteArray, playerId: PlayerId): S {
        if (lastDecodedPublic.load() !== publicState) {
            require(validatePublicState(publicState)) { "Invalid public projection" }
            val canonicalPublic = fromPublicPayload(toPublicPayload(publicState))
            require(publicState == canonicalPublic) { "Public projection required" }
        }
        val envelope = CanonicalJsonWireFormat.decodeStrict(
            serializer = privateEnvelopeSerializer,
            bytes = privateBytes,
            maxBytes = maxProjectionBytes,
            strictFormat = strictFormat,
        )
        require(envelope.schemaVersion == schemaVersion) { "Unsupported private projection schema version" }
        require(envelope.recipient == playerId) { "Private snapshot recipient mismatch" }
        val merged = mergePrivatePayload(publicState, playerId, envelope.state)
        require(validatePlayerState(merged, playerId)) { "Invalid private game state" }
        return merged
    }
}
