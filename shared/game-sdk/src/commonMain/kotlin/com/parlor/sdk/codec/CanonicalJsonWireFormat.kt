package com.parlor.sdk.codec

import com.parlor.core.serialization.requireBoundedJsonNesting
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * Strict canonical JSON wire format shared by Parlor game codecs.
 *
 * Refuses unknown fields, lenient inputs, non-UTF-8 byte sequences, excessive
 * container nesting, out-of-range payload sizes, and non-canonical encodings
 * (including duplicate keys, reordered keys, or extraneous whitespace).
 */
object CanonicalJsonWireFormat {
    val json: Json = strictJson(Json)

    fun strictJson(base: Json = Json): Json = Json(base) {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
        explicitNulls = true
        coerceInputValues = false
        allowSpecialFloatingPointValues = false
    }

    fun <T> encode(
        serializer: KSerializer<T>,
        value: T,
        maxBytes: Int,
        format: Json = json,
    ): ByteArray {
        require(maxBytes > 0) { "Maximum payload size must be positive" }
        val strict = if (format === json) json else strictJson(format)
        val encoded = strict.encodeToString(serializer, value).encodeToByteArray()
        requireBounded(encoded, maxBytes)
        return encoded
    }

    fun <T> decode(
        serializer: KSerializer<T>,
        bytes: ByteArray,
        maxBytes: Int,
        format: Json = json,
    ): T {
        require(maxBytes > 0) { "Maximum payload size must be positive" }
        requireBounded(bytes, maxBytes)
        requireBoundedJsonNesting(bytes)
        val strict = if (format === json) json else strictJson(format)
        val decoded = strict.decodeFromString(
            serializer,
            bytes.decodeToString(throwOnInvalidSequence = true),
        )
        val canonical = strict.encodeToString(serializer, decoded).encodeToByteArray()
        require(bytes.contentEquals(canonical)) { "Payload is not canonical JSON" }
        return decoded
    }

    private fun requireBounded(payload: ByteArray, maxBytes: Int) {
        require(payload.isNotEmpty() && payload.size <= maxBytes) {
            "Payload size is invalid"
        }
    }
}
