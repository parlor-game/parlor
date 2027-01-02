package com.parlor.storage.content

import com.parlor.content.pack.ContentPackMetadata
import com.parlor.core.serialization.requireBoundedJsonNesting
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal const val MAX_PACK_HISTORIES = 24

internal object ContentHistoryJson {
    // A maximally populated payload fits the Desktop backing's 8192-character preference limit.
    internal const val MAX_LENGTH = 8192
    private const val CURRENT_SCHEMA = 2
    private const val LEGACY_SCHEMA = 1
    private const val MAX_KEY_LENGTH = 92
    private val keyPattern = Regex("[a-z0-9]+(?:-[a-z0-9]+)*/[a-z0-9]+(?:-[a-z0-9]+)*/[1-9][0-9]*")

    @Serializable
    private data class Envelope(val version: Int, val packs: Map<String, List<Int>>)

    fun encode(packs: Map<String, Set<Int>>): String = encodeBounded(packs).second

    internal fun encodeBounded(
        packs: Map<String, Set<Int>>,
        maxLength: Int = MAX_LENGTH,
    ): Pair<Map<String, Set<Int>>, String> {
        val retained = LinkedHashMap<String, Set<Int>>(packs.size)
        for ((key, ordinals) in packs) {
            retained[key] = ordinals
        }
        while (retained.size > MAX_PACK_HISTORIES) {
            retained.remove(retained.keys.first())
        }
        while (true) {
            val encoded = Json.encodeToString(
                Envelope(CURRENT_SCHEMA, retained.mapValues { it.value.toList() }),
            )
            if (encoded.length <= maxLength || retained.isEmpty()) {
                return retained to encoded
            }
            val oldestKey = retained.keys.first()
            retained.remove(oldestKey)
        }
    }

    fun decode(raw: String?): Map<String, Set<Int>> {
        if (raw.isNullOrEmpty() || raw.length > MAX_LENGTH) return emptyMap()
        val envelope = try {
            requireBoundedJsonNesting(raw)
            Json.decodeFromString<Envelope>(raw)
        } catch (_: SerializationException) {
            return emptyMap()
        } catch (_: IllegalArgumentException) {
            return emptyMap()
        }
        if (envelope.version !in LEGACY_SCHEMA..CURRENT_SCHEMA || envelope.packs.size > MAX_PACK_HISTORIES) {
            return emptyMap()
        }
        return envelope.packs.mapNotNull { (key, entries) ->
            if (key.length > MAX_KEY_LENGTH || !keyPattern.matches(key) || entries.size > ContentPackMetadata.MAX_ITEMS) {
                return@mapNotNull null
            }
            // Schema 1 represents one-based positions. Reject any invalid row after migration.
            val base = if (envelope.version == LEGACY_SCHEMA) 1 else 0
            val valid = entries.all { it in base until base + ContentPackMetadata.MAX_ITEMS }
            if (valid && entries.isNotEmpty() && entries.distinct().size == entries.size) {
                key to entries.mapTo(mutableSetOf()) { it - base }
            } else {
                null
            }
        }.toMap()
    }
}
