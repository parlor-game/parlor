package com.parlor.sdk.codec

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CanonicalJsonWireFormatTest {
    @Serializable
    private data class SampleRecord(
        val id: Int,
        val label: String,
        val note: String? = null,
    )

    @Test
    fun roundTripsCanonicalPayloadWithExplicitNullsAndDefaults() {
        val record = SampleRecord(id = 7, label = "parlor")
        val encoded = CanonicalJsonWireFormat.encode(SampleRecord.serializer(), record, maxBytes = 256)
        assertEquals("""{"id":7,"label":"parlor","note":null}""", encoded.decodeToString())

        val decoded = CanonicalJsonWireFormat.decode(SampleRecord.serializer(), encoded, maxBytes = 256)
        assertEquals(record, decoded)
    }

    @Test
    fun rejectsEmptyAndOversizedPayloads() {
        val record = SampleRecord(id = 1, label = "hello")
        val encoded = CanonicalJsonWireFormat.encode(SampleRecord.serializer(), record, maxBytes = 128)

        assertFailsWith<IllegalArgumentException> {
            CanonicalJsonWireFormat.encode(SampleRecord.serializer(), record, maxBytes = encoded.size - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            CanonicalJsonWireFormat.decode(SampleRecord.serializer(), ByteArray(0), maxBytes = 128)
        }
        assertFailsWith<IllegalArgumentException> {
            CanonicalJsonWireFormat.decode(SampleRecord.serializer(), encoded, maxBytes = encoded.size - 1)
        }
    }

    @Test
    fun rejectsUnknownKeysNonCanonicalWhitespaceAndDuplicateKeys() {
        assertFailsWith<SerializationException> {
            CanonicalJsonWireFormat.decode(
                SampleRecord.serializer(),
                """{"id":1,"label":"ok","note":null,"extra":true}""".encodeToByteArray(),
                maxBytes = 256,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            CanonicalJsonWireFormat.decode(
                SampleRecord.serializer(),
                """{"id": 1,"label":"ok","note":null}""".encodeToByteArray(),
                maxBytes = 256,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            CanonicalJsonWireFormat.decode(
                SampleRecord.serializer(),
                """{"id":1,"id":2,"label":"ok","note":null}""".encodeToByteArray(),
                maxBytes = 256,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            CanonicalJsonWireFormat.decode(
                SampleRecord.serializer(),
                """{"label":"ok","id":1,"note":null}""".encodeToByteArray(),
                maxBytes = 256,
            )
        }
    }

    @Test
    fun rejectsDeepJsonNestingAndInvalidUtf8() {
        val deep = ("{".repeat(70) + "}".repeat(70)).encodeToByteArray()
        assertFailsWith<IllegalArgumentException> {
            CanonicalJsonWireFormat.decode(SampleRecord.serializer(), deep, maxBytes = 512)
        }

        val invalidUtf8 = byteArrayOf(0x7B, 0xFF.toByte(), 0x7D)
        assertFailsWith<CharacterCodingException> {
            CanonicalJsonWireFormat.decode(SampleRecord.serializer(), invalidUtf8, maxBytes = 64)
        }
    }

    @Test
    fun enforcesStrictSettingsEvenWithLenientCallerJson() {
        val lenient = kotlinx.serialization.json.Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = false
            explicitNulls = false
        }
        val encoded = CanonicalJsonWireFormat.encode(
            SampleRecord.serializer(),
            SampleRecord(id = 3, label = "strict"),
            maxBytes = 256,
            format = lenient,
        )
        assertTrue(encoded.decodeToString().contains(""""note":null"""))
        assertFailsWith<SerializationException> {
            CanonicalJsonWireFormat.decode(
                SampleRecord.serializer(),
                """{"id":3,"label":"strict","note":null,"extra":1}""".encodeToByteArray(),
                maxBytes = 256,
                format = lenient,
            )
        }
    }
}
