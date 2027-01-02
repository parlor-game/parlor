package com.parlor.games.mafia.protocol

import com.parlor.core.serialization.requireBoundedJsonNesting
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.sdk.codec.SdkWireBounds
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Codec for sending [MafiaAction] payloads over the wire as `ByteArray`.
 *
 * A peer submits a `MafiaAction` to the host over the transport-independent
 * command wire; the shared coordinator authenticates, orders, and acknowledges
 * the command before the host decodes it to a typed action and feeds it to
 * the same reducer that pass-and-play uses.
 */
object MafiaActionCodec {

    private val json: Json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }

    fun encode(action: MafiaAction): ByteArray =
        json.encodeToString(MafiaAction.serializer(), action)
            .encodeToByteArray()
            .also(::requireBounded)

    fun decode(bytes: ByteArray): MafiaAction {
        requireBounded(bytes)
        requireBoundedJsonNesting(bytes)
        val encoded = bytes.decodeToString(throwOnInvalidSequence = true)
        val decoded = try {
            json.decodeFromString(MafiaAction.serializer(), encoded)
        } catch (error: SerializationException) {
            rejectRetiredAction(encoded)
            throw error
        }
        val canonical = json.encodeToString(MafiaAction.serializer(), decoded).encodeToByteArray()
        require(bytes.contentEquals(canonical)) { "Mafia action payload is not canonical" }
        return decoded
    }

    private fun rejectRetiredAction(encoded: String) {
        val root = try {
            json.parseToJsonElement(encoded) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return
        val actionType = root[TYPE_DISCRIMINATOR]?.jsonPrimitive?.contentOrNull
        if (actionType in RETIRED_ACTION_TYPES) {
            throw UnsupportedLegacyMafiaActionException()
        }
    }

    private fun requireBounded(bytes: ByteArray) {
        require(bytes.isNotEmpty() && bytes.size <= SdkWireBounds.MAX_PROTOCOL_COMMAND_BYTES) {
            "Mafia action size is outside 1..${SdkWireBounds.MAX_PROTOCOL_COMMAND_BYTES} bytes"
        }
    }

    private const val TYPE_DISCRIMINATOR = "type"
    private val RETIRED_ACTION_TYPES = setOf(
        "com.parlor.games.mafia.domain.action.MafiaAction.AcknowledgePostGame",
        "com.parlor.games.mafia.domain.action.MafiaAction.ReadmitPlayer",
    )
}

internal class UnsupportedLegacyMafiaActionException : IllegalArgumentException(
    "Retired Mafia actions are not supported by the shipping game rules",
)
