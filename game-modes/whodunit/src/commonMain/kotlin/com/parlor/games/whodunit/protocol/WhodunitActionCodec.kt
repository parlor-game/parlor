package com.parlor.games.whodunit.protocol

import com.parlor.core.serialization.requireBoundedJsonNesting
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.sdk.codec.SdkWireBounds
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
        json.encodeToString(WhodunitAction.serializer(), action.requireValidRevealGeneration())
            .encodeToByteArray()
            .also(::requireBounded)

    /** Decode wire action bytes back to a typed [WhodunitAction]. */
    fun decode(bytes: ByteArray): WhodunitAction {
        requireBounded(bytes)
        requireBoundedJsonNesting(bytes)
        val encoded = bytes.decodeToString(throwOnInvalidSequence = true)
        rejectRetiredAction(encoded)
        return json.decodeFromString(WhodunitAction.serializer(), encoded)
            .requireValidRevealGeneration()
    }

    internal fun isValidAction(action: WhodunitAction): Boolean {
        val generation = when (action) {
            is WhodunitAction.StartCharacterReveal -> action.roleAssignmentGeneration
            is WhodunitAction.CompleteCharacterReveal -> action.roleAssignmentGeneration
            else -> return true
        }
        return generation > 0L
    }

    /**
     * The pre-v4 game-action contract advertised structured actions even though
     * its reducer silently ignored them. They are deliberately absent from the
     * shipping action model. Recognising the retired discriminator here turns an
     * old payload into an explicit, auditable error instead of relying on an
     * incidental unknown-subclass serialization error.
     */
    private fun rejectRetiredAction(encoded: String) {
        val root = json.parseToJsonElement(encoded) as? JsonObject ?: return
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

    private fun WhodunitAction.requireValidRevealGeneration(): WhodunitAction = also {
        require(isValidAction(this)) { "Reveal action has an invalid assignment generation" }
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
