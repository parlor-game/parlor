package com.parlor.games.whodunit.protocol

import com.parlor.core.serialization.requireBoundedJsonNesting
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.rules.WhodunitRules
import com.parlor.sdk.codec.SdkWireBounds
import com.parlor.sdk.rules.RosterPolicy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Codec for sending [WhodunitAction] payloads over the wire as `ByteArray`.
 *
 * The action schema intentionally remains strict JSON inside the bounded wire
 * envelope. Stable serial names provide explicit compatibility while malformed,
 * unknown, or oversized commands fail closed.
 */
object WhodunitActionCodec {

    private val json: Json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }

    /** Encode an action to strict JSON bytes within protocol payload bounds. */
    fun encode(action: WhodunitAction): ByteArray =
        json.encodeToString(WhodunitAction.serializer(), action.requireValidAction())
            .encodeToByteArray()
            .also(::requireBounded)

    /** Decode wire action bytes back to a typed [WhodunitAction]. */
    fun decode(bytes: ByteArray): WhodunitAction {
        requireBounded(bytes)
        requireBoundedJsonNesting(bytes)
        val encoded = bytes.decodeToString(throwOnInvalidSequence = true)
        val action = try {
            json.decodeFromString(WhodunitAction.serializer(), encoded)
        } catch (error: SerializationException) {
            rejectRetiredAction(encoded)
            throw error
        }
        return action.requireValidAction()
    }

    internal fun isValidAction(action: WhodunitAction): Boolean = when (action) {
        is WhodunitAction.StartCharacterReveal ->
            RosterPolicy.isValidPlayerId(action.playerId) && action.roleAssignmentGeneration > 0L
        is WhodunitAction.CompleteCharacterReveal ->
            RosterPolicy.isValidPlayerId(action.playerId) && action.roleAssignmentGeneration > 0L
        is WhodunitAction.AcknowledgeIntro -> RosterPolicy.isValidPlayerId(action.playerId)
        is WhodunitAction.AcknowledgeBriefing -> RosterPolicy.isValidPlayerId(action.playerId)
        is WhodunitAction.MarkPlayerDisconnected -> RosterPolicy.isValidPlayerId(action.playerId)
        is WhodunitAction.MarkPlayerReconnected -> RosterPolicy.isValidPlayerId(action.playerId)
        is WhodunitAction.ContinueWithoutPlayer -> RosterPolicy.isValidPlayerId(action.playerId)
        is WhodunitAction.CastVote ->
            RosterPolicy.isValidPlayerId(action.voter) && RosterPolicy.isValidPlayerId(action.target)
        is WhodunitAction.AbstainVote -> RosterPolicy.isValidPlayerId(action.voter)
        is WhodunitAction.RefuseToVote -> RosterPolicy.isValidPlayerId(action.voter)
        is WhodunitAction.BeginReplayInMode -> WhodunitRules.supportedPlayerCounts(action.modeId) != null
        else -> true
    }

    /**
     * The pre-v4 game-action contract advertised structured actions even though
     * its reducer silently ignored them. They are deliberately absent from the
     * shipping action model. Recognising the retired discriminator here turns an
     * old payload into an explicit, auditable error instead of relying on an
     * incidental unknown-subclass serialization error.
     */
    private fun rejectRetiredAction(encoded: String) {
        val root = try {
            json.parseToJsonElement(encoded) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return
        val actionType = root[TYPE_DISCRIMINATOR]?.jsonPrimitive?.contentOrNull
        if (actionType in RETIRED_ACTION_TYPES) {
            throw UnsupportedLegacyWhodunitActionException(actionType)
        }
    }

    private fun requireBounded(bytes: ByteArray) {
        require(bytes.size <= SdkWireBounds.MAX_PROTOCOL_COMMAND_BYTES) {
            "Whodunit action exceeds ${SdkWireBounds.MAX_PROTOCOL_COMMAND_BYTES} bytes"
        }
    }

    private fun WhodunitAction.requireValidAction(): WhodunitAction = also {
        require(isValidAction(this)) { "Whodunit action contains invalid fields" }
    }

    private const val TYPE_DISCRIMINATOR = "type"
    private val RETIRED_ACTION_TYPES = setOf(
        "com.parlor.games.whodunit.domain.action.WhodunitAction.SubmitStructuredAction",
        "com.parlor.games.whodunit.domain.action.WhodunitAction.ReadmitPlayer",
        "com.parlor.games.whodunit.domain.action.WhodunitAction.OpenPrivateReview",
        "com.parlor.games.whodunit.domain.action.WhodunitAction.CloseHide",
        "com.parlor.games.whodunit.domain.action.WhodunitAction.ConfirmRoleViewed",
    )
}

internal class UnsupportedLegacyWhodunitActionException(
    actionType: String?,
) : IllegalArgumentException(
    if (actionType?.endsWith("SubmitStructuredAction") == true) {
        "Structured actions are not supported by the shipping Whodunit rules"
    } else {
        "Retired Whodunit actions are not supported by the shipping game rules"
    },
)
