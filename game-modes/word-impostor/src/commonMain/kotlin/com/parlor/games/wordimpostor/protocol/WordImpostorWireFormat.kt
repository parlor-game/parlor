package com.parlor.games.wordimpostor.protocol

import com.parlor.games.wordimpostor.WordImpostorIds
import com.parlor.sdk.codec.CanonicalJsonWireFormat
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** Strict canonical JSON refuses unknown fields, duplicate keys, and lenient caller settings. */
internal class WordImpostorWireFormat(json: Json = CanonicalJsonWireFormat.json) {
    private val strictJson: Json =
        if (json === CanonicalJsonWireFormat.json) {
            CanonicalJsonWireFormat.json
        } else {
            CanonicalJsonWireFormat.strictJson(json)
        }

    fun <T> encode(serializer: KSerializer<T>, value: T, maximumBytes: Int): ByteArray =
        CanonicalJsonWireFormat.encode(serializer, value, maximumBytes, strictJson)

    fun <T> decode(serializer: KSerializer<T>, payload: ByteArray, maximumBytes: Int): T =
        CanonicalJsonWireFormat.decode(serializer, payload, maximumBytes, strictJson)

    companion object {
        const val SCHEMA_VERSION = WordImpostorIds.VERSION
    }
}
