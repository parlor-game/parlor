package com.parlor.core.security

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEqualTo
import assertk.assertions.isTrue
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ParlorSecurityTest {
    @Test
    fun sha256_matches_known_standard_vectors() {
        val abcExpected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val emptyExpected = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

        assertThat(ParlorHashes.sha256Utf8Hex("abc")).isEqualTo(abcExpected)
        assertThat(ParlorHashes.sha256Utf8("abc").toLowerHex()).isEqualTo(abcExpected)
        assertThat(ParlorHashes.sha256Hex(ByteArray(0))).isEqualTo(emptyExpected)
        assertThat(ParlorHashes.sha256(ByteArray(0)).toLowerHex()).isEqualTo(emptyExpected)
    }

    @Test
    fun constant_time_equals_handles_equal_unequal_and_different_lengths() {
        assertThat(ParlorHashes.constantTimeEquals(byteArrayOf(1, 2), byteArrayOf(1, 2)))
            .isEqualTo(true)
        assertThat(ParlorHashes.constantTimeEquals(byteArrayOf(1, 2), byteArrayOf(1, 3)))
            .isEqualTo(false)
        assertThat(ParlorHashes.constantTimeEquals(byteArrayOf(1), byteArrayOf(1, 0)))
            .isEqualTo(false)
    }

    @Test
    fun id128_produces_32_lowercase_hex_characters() {
        val first = ParlorRandomIds.id128()
        val second = ParlorRandomIds.id128()

        assertThat(first.length).isEqualTo(32)
        assertThat(first.all { it in '0'..'9' || it in 'a'..'f' }).isTrue()
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun rejoin_token_256_produces_64_lowercase_hex_characters() {
        val first = ParlorRandomIds.rejoinToken256()
        val second = ParlorRandomIds.rejoinToken256()

        assertThat(first.length).isEqualTo(64)
        assertThat(first.all { it in '0'..'9' || it in 'a'..'f' }).isTrue()
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun random_long_and_big_endian_conversion_preserve_all_64_bits() {
        assertThat(
            byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7).toLongBigEndian(),
        ).isEqualTo(0x0001_0203_0405_0607L)
        assertThat(ByteArray(Long.SIZE_BYTES) { 0xff.toByte() }.toLongBigEndian())
            .isEqualTo(-1L)
        assertThat(
            byteArrayOf(0x80.toByte(), 0, 0, 0, 0, 0, 0, 0).toLongBigEndian(),
        ).isEqualTo(Long.MIN_VALUE)
        assertFailsWith<IllegalArgumentException> {
            ByteArray(Long.SIZE_BYTES - 1).toLongBigEndian()
        }

        val samples = List(8) { ParlorRandomIds.randomLong() }.toSet()
        assertThat(samples.size > 1).isTrue()
    }

    @Test
    fun random_characters_draws_requested_length_from_alphabet_and_validates_inputs() {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val code = ParlorRandomIds.randomCharacters(length = 12, alphabet = alphabet)

        assertThat(code.length).isEqualTo(12)
        assertThat(code.all { it in alphabet }).isTrue()
        assertFailsWith<IllegalArgumentException> {
            ParlorRandomIds.randomCharacters(length = 0, alphabet = alphabet)
        }
        assertFailsWith<IllegalArgumentException> {
            ParlorRandomIds.randomCharacters(length = 4, alphabet = "A")
        }
        assertFailsWith<IllegalArgumentException> {
            ParlorRandomIds.randomCharacters(length = 4, alphabet = "ABCA")
        }
    }

    @Test
    fun repeated_sha256_calls_reset_digest_state_cleanly() {
        val abcExpected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val emptyExpected = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

        repeat(4) {
            assertThat(ParlorHashes.sha256Utf8Hex("abc")).isEqualTo(abcExpected)
            assertThat(ParlorHashes.sha256Utf8Hex("")).isEqualTo(emptyExpected)
        }
    }
}
