package com.parlor.content.schema

import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class IntRangePairSerializerTest {
    @Test
    fun descriptorMatchesTheJsonArrayWireShape() {
        assertEquals(StructureKind.LIST, IntRangePair.Serializer.descriptor.kind)
    }

    @Test
    fun correctedDescriptorPreservesTheExistingWireFormat() {
        val json = Json
        val value = IntRangePair(4, 8)

        assertEquals("[4,8]", json.encodeToString(IntRangePair.Serializer, value))
        assertEquals(value, json.decodeFromString(IntRangePair.Serializer, "[4,8]"))
    }

    @Test
    fun rejectsQuotedStringsInvertedRangesWrongArityAndNonArraysWithSerializationException() {
        val json = Json
        listOf(
            """["4","6"]""",
            """[4,"6"]""",
            """[6,4]""",
            """[4]""",
            """[4,5,6]""",
            """{"min":4,"max":6}""",
        ).forEach { invalid ->
            assertFailsWith<SerializationException>("Expected $invalid to fail with SerializationException") {
                json.decodeFromString(IntRangePair.Serializer, invalid)
            }
        }
    }
}
