package com.parlor.games.dominoes.protocol

import com.parlor.games.dominoes.DominoIds
import com.parlor.sdk.codec.CanonicalJsonWireFormat
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** Strict canonical JSON refuses unknown fields, duplicate keys, and lenient caller settings. */
internal class DominoWireFormat(json: Json = CanonicalJsonWireFormat.json) {
    private val format = if (json === CanonicalJsonWireFormat.json) {
        CanonicalJsonWireFormat.json
    } else {
        CanonicalJsonWireFormat.strictJson(json)
    }

    fun <T> encode(serializer: KSerializer<T>, value: T, maximumBytes: Int): ByteArray =
        CanonicalJsonWireFormat.encode(serializer, value, maximumBytes, format)

    fun <T> decode(serializer: KSerializer<T>, payload: ByteArray, maximumBytes: Int): T =
        CanonicalJsonWireFormat.decode(serializer, payload, maximumBytes, format)

    companion object {
        const val SCHEMA_VERSION = DominoIds.VERSION
    }
}
