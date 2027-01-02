package com.parlor.games.whodunit.protocol

import com.parlor.content.validation.ValidatedCase
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.CharacterId
import com.parlor.core.ids.PlayerId
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.projection.WhodunitProjectionPolicy
import com.parlor.games.whodunit.domain.rules.WhodunitRules
import com.parlor.games.whodunit.domain.state.VoteState
import com.parlor.games.whodunit.domain.state.WhodunitHostOnly
import com.parlor.games.whodunit.domain.state.WhodunitPrivate
import com.parlor.games.whodunit.domain.state.WhodunitPublic
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.domain.state.WhodunitStateValidator
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.codec.SdkWireBounds
import com.parlor.sdk.codec.VersionedEnvelopeWireCodec
import kotlinx.serialization.Serializable

/**
 * Canonical wire codec for Whodunit commands and viewer-scoped projections.
 *
 * Separate public and private wire DTOs guarantee host-only buckets cannot be
 * serialized onto the wire. Decoding enforces strict canonical JSON, schema
 * version matching, recipient binding, projection fixed-point validation, and
 * case-bound peer projection invariants whenever the validated case is loaded.
 */
class WhodunitWireCodec(
    private val caseLookup: (CaseId) -> ValidatedCase<WhodunitCase>? = { null },
) : GameWireCodec<WhodunitState, WhodunitAction> {

    private val delegate: GameWireCodec<WhodunitState, WhodunitAction> =
        VersionedEnvelopeWireCodec(
            schemaVersion = WhodunitIds.VERSION,
            actionSerializer = WhodunitAction.serializer(),
            publicSerializer = PublicPayload.serializer(),
            privateSerializer = PrivatePayload.serializer(),
            toPublicPayload = { state ->
                val safe = WhodunitProjectionPolicy.toPublic(state).state
                PublicPayload(public = safe.public, phase = safe.phase, players = safe.players)
            },
            fromPublicPayload = { payload ->
                WhodunitState(
                    public = payload.public,
                    privatePerPlayer = emptyMap(),
                    hostOnly = REDACTED_HOST_ONLY,
                    phase = payload.phase,
                    players = payload.players,
                )
            },
            toPrivatePayload = { state, playerId ->
                PrivatePayload(slice = state.privatePerPlayer[playerId])
            },
            mergePrivatePayload = { publicState, playerId, payload ->
                publicState.copy(
                    privatePerPlayer = payload.slice?.let { mapOf(playerId to it) } ?: emptyMap(),
                )
            },
            validateAction = WhodunitActionCodec::isValidAction,
            validatePublicState = ::isValidPublicState,
            validatePlayerState = ::isValidPlayerState,
            maxCommandBytes = SdkWireBounds.MAX_PROTOCOL_COMMAND_BYTES,
            maxProjectionBytes = SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES,
        )

    override fun encodeAction(action: WhodunitAction): ByteArray = delegate.encodeAction(action)

    override fun decodeAction(bytes: ByteArray): WhodunitAction = delegate.decodeAction(bytes)

    override fun encodePublic(state: WhodunitState): ByteArray = delegate.encodePublic(state)

    override fun encodePrivate(state: WhodunitState, playerId: PlayerId): ByteArray =
        delegate.encodePrivate(state, playerId)

    override fun decodePublic(bytes: ByteArray): WhodunitState = delegate.decodePublic(bytes)

    override fun decodePlayer(
        publicState: WhodunitState,
        privateBytes: ByteArray,
        playerId: PlayerId,
    ): WhodunitState = delegate.decodePlayer(publicState, privateBytes, playerId)

    private fun isValidPublicState(state: WhodunitState): Boolean =
        state.privatePerPlayer.isEmpty() &&
            state.hostOnly == REDACTED_HOST_ONLY &&
            hasRedactedVoteTargets(state.public.voteState) &&
            WhodunitRules.isValidRoster(state.public.modeId, state.players) &&
            state.public.playersAtTable == state.players

    private fun isValidPlayerState(state: WhodunitState, playerId: PlayerId): Boolean {
        if (state.privatePerPlayer.keys.any { it != playerId }) return false
        val publicState = if (state.privatePerPlayer.isEmpty()) {
            state
        } else {
            state.copy(privatePerPlayer = emptyMap())
        }
        val ownPrivate = state.privatePerPlayer[playerId]
        val loadedCase = caseLookup(publicState.public.caseId)
        return if (loadedCase != null) {
            WhodunitStateValidator.isValidPeerProjectionForCase(
                publicState = publicState,
                ownPrivate = ownPrivate,
                selfPlayerId = playerId,
                case = loadedCase,
            )
        } else {
            WhodunitStateValidator.isValidPeerProjection(
                publicState = publicState,
                ownPrivate = ownPrivate,
                selfPlayerId = playerId,
            )
        }
    }

    private fun hasRedactedVoteTargets(vote: VoteState): Boolean = when (vote) {
        is VoteState.Collecting ->
            vote.castSoFar.values.all { it == WhodunitProjectionPolicy.redactedVoteTarget }
        else -> true
    }

    @Serializable
    private data class PublicPayload(
        val public: WhodunitPublic,
        val phase: WhodunitPhase,
        val players: List<Player>,
    )

    @Serializable
    private data class PrivatePayload(
        val slice: WhodunitPrivate? = null,
    )

    companion object : GameWireCodec<WhodunitState, WhodunitAction> by WhodunitWireCodec() {
        private const val REDACTED_ID: String = "redacted"
        private val REDACTED_HOST_ONLY: WhodunitHostOnly = WhodunitHostOnly(
            killerId = PlayerId(REDACTED_ID),
            killerCharacterId = CharacterId(REDACTED_ID),
            randomSeed = 0L,
            seatToCharacter = emptyMap(),
            redHerringTargets = emptyList(),
        )
    }
}
