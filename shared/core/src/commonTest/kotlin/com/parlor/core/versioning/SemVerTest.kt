package com.parlor.core.versioning

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SemVerTest {

    @Test
    fun parse_accepts_one_to_three_non_negative_integer_components() {
        assertEquals(SemVer(1, 0, 0), SemVer.parse("1"))
        assertEquals(SemVer(1, 2, 0), SemVer.parse("1.2"))
        assertEquals(SemVer(1, 2, 3), SemVer.parse("1.2.3"))
        assertEquals(SemVer.ZERO, SemVer.parse(" 0.0.0 "))
    }

    @Test
    fun parse_rejects_missing_extra_negative_signed_overflow_and_non_numeric_components() {
        listOf(
            "",
            ".",
            "1.",
            ".1",
            "1..2",
            "1.2.3.4",
            "-1.0.0",
            "1.-2.0",
            "1.2.-3",
            "+1.0.0",
            "+1.+2.+3",
            "1. 2.3",
            "1.x.0",
            "999999999999999.0.0",
        ).forEach { malformed ->
            assertFailsWith<IllegalArgumentException>("Expected '$malformed' to be rejected") {
                SemVer.parse(malformed)
            }
        }
    }

    @Test
    fun constructor_rejects_negative_components() {
        assertFailsWith<IllegalArgumentException> { SemVer(-1, 0, 0) }
        assertFailsWith<IllegalArgumentException> { SemVer(0, -1, 0) }
        assertFailsWith<IllegalArgumentException> { SemVer(0, 0, -1) }
    }

    @Test
    fun serializer_round_trips_and_throws_serialization_exception_on_invalid_input() {
        val encoded = Json.encodeToString(SemVer.Serializer, SemVer(2, 5, 11))
        assertEquals("\"2.5.11\"", encoded)
        assertEquals(SemVer(2, 5, 11), Json.decodeFromString(SemVer.Serializer, encoded))

        listOf("\"+1.+2.+3\"", "\"-1.0.0\"", "\"1.x\"", "\"\"").forEach { invalid ->
            assertFailsWith<SerializationException>("Expected $invalid to fail with SerializationException") {
                Json.decodeFromString(SemVer.Serializer, invalid)
            }
        }
    }

    @Test
    fun compare_to_orders_component_wise() {
        assertTrue(SemVer(1, 0, 0) < SemVer(2, 0, 0))
        assertTrue(SemVer(1, 2, 0) < SemVer(1, 3, 0))
        assertTrue(SemVer(1, 2, 3) < SemVer(1, 2, 4))
        assertEquals(0, SemVer(1, 2, 3).compareTo(SemVer(1, 2, 3)))
    }
}
