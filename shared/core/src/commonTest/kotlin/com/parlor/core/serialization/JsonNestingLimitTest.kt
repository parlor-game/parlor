package com.parlor.core.serialization

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertFailsWith

class JsonNestingLimitTest {
    @Test
    fun acceptsTheFullSupportedDepth() {
        requireBoundedJsonNesting(nested(MAX_JSON_NESTING_DEPTH))
        requireBoundedJsonNesting(nestedText(MAX_JSON_NESTING_DEPTH))
        requireBoundedJsonNesting(nestedElement(MAX_JSON_NESTING_DEPTH))
    }

    @Test
    fun rejectsOneLevelBeyondTheSupportedDepth() {
        assertFailsWith<IllegalArgumentException> {
            requireBoundedJsonNesting(nested(MAX_JSON_NESTING_DEPTH + 1))
        }
        assertFailsWith<IllegalArgumentException> {
            requireBoundedJsonNesting(nestedText(MAX_JSON_NESTING_DEPTH + 1))
        }
        assertFailsWith<IllegalArgumentException> {
            requireBoundedJsonNesting(nestedElement(MAX_JSON_NESTING_DEPTH + 1))
        }
    }

    @Test
    fun rejectsStackExhaustionPayloadInsideTheCommandByteLimit() {
        val payload = nested(4_096)
        check(payload.size < 32 * 1024)
        assertFailsWith<IllegalArgumentException> { requireBoundedJsonNesting(payload) }
        assertFailsWith<IllegalArgumentException> { requireBoundedJsonNesting(nestedText(4_096)) }
    }

    @Test
    fun ignoresContainerCharactersInsideStringsAndEscapedQuotes() {
        val encoded = "{\"text\":\"" + "[{}]".repeat(1_000) + "\\\"[\\\\\",\"ok\":[0]}"
        requireBoundedJsonNesting(encoded.encodeToByteArray())
        requireBoundedJsonNesting(encoded)
    }

    @Test
    fun acceptsUnicodeAndEscapedUnicodeWithoutCountingItsTextAsStructure() {
        val encoded = "{\"name\":\"مرحبا 🎉 \\u005b\"}"
        requireBoundedJsonNesting(encoded.encodeToByteArray())
        requireBoundedJsonNesting(encoded)
    }

    @Test
    fun rejectsNegativeDepthRatherThanLettingItOffsetLaterNesting() {
        val malformed = "]" + "[".repeat(65)
        assertFailsWith<IllegalArgumentException> {
            requireBoundedJsonNesting(malformed.encodeToByteArray())
        }
        assertFailsWith<IllegalArgumentException> {
            requireBoundedJsonNesting(malformed)
        }
    }

    @Test
    fun elementDepthCheckRespectsCustomLimitAndAllowsPrimitives() {
        requireBoundedJsonNesting(JsonPrimitive("ok"), maxDepth = 1)
        requireBoundedJsonNesting(nestedElement(4), maxDepth = 4)
        assertFailsWith<IllegalArgumentException> {
            requireBoundedJsonNesting(nestedElement(5), maxDepth = 4)
        }
    }

    private fun nestedText(depth: Int): String =
        "[".repeat(depth) + "0" + "]".repeat(depth)

    private fun nested(depth: Int): ByteArray =
        nestedText(depth).encodeToByteArray()

    private fun nestedElement(depth: Int): JsonElement {
        var current: JsonElement = JsonPrimitive(0)
        repeat(depth) { index ->
            current = if (index % 2 == 0) JsonArray(listOf(current)) else JsonObject(mapOf("k" to current))
        }
        return current
    }
}
