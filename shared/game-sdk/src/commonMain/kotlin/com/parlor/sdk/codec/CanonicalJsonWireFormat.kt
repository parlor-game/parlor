package com.parlor.sdk.codec

import com.parlor.core.serialization.requireBoundedJsonNesting
import kotlinx.serialization.ExperimentalSerializationApi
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

    @OptIn(ExperimentalSerializationApi::class)
    fun strictJson(base: Json = Json): Json = Json(base) {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
        explicitNulls = true
        coerceInputValues = false
        allowSpecialFloatingPointValues = false
        prettyPrint = false
        allowTrailingComma = false
        allowComments = false
        decodeEnumsCaseInsensitive = false
    }

    fun <T> encode(
        serializer: KSerializer<T>,
        value: T,
        maxBytes: Int,
        format: Json = json,
    ): ByteArray {
        val strict = resolveStrictFormat(format)
        return encodeStrict(serializer, value, maxBytes, strict)
    }

    fun <T> decode(
        serializer: KSerializer<T>,
        bytes: ByteArray,
        maxBytes: Int,
        format: Json = json,
    ): T {
        val strict = resolveStrictFormat(format)
        return decodeStrict(serializer, bytes, maxBytes, strict)
    }

    internal fun resolveStrictFormat(format: Json): Json =
        if (format === json || format === Json) json else strictJson(format)

    internal fun <T> encodeStrict(
        serializer: KSerializer<T>,
        value: T,
        maxBytes: Int,
        strictFormat: Json,
    ): ByteArray {
        require(maxBytes > 0) { "Maximum payload size must be positive" }
        val encoded = strictFormat.encodeToString(serializer, value).encodeToByteArray()
        requireBounded(encoded, maxBytes)
        return encoded
    }

    internal fun <T> decodeStrict(
        serializer: KSerializer<T>,
        bytes: ByteArray,
        maxBytes: Int,
        strictFormat: Json,
    ): T {
        require(maxBytes > 0) { "Maximum payload size must be positive" }
        requireBounded(bytes, maxBytes)
        requireBoundedJsonNesting(bytes)
        val raw = bytes.decodeToString(throwOnInvalidSequence = true)
        val decoded = strictFormat.decodeFromString(serializer, raw)
        val canonical = strictFormat.encodeToString(serializer, decoded)
        require(raw == canonical) { "Payload is not canonical JSON" }
        return decoded
    }

    private fun requireBounded(payload: ByteArray, maxBytes: Int) {
        require(payload.isNotEmpty() && payload.size <= maxBytes) {
            "Payload size is invalid"
        }
    }
}
