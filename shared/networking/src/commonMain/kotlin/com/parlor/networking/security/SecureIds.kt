package com.parlor.networking.security

import com.parlor.core.security.ParlorRandomIds

object SecureIds {
    /** 128-bit identifier suitable for sessions, commands, and messages. */
    fun id128(): String = ParlorRandomIds.id128()

    /**
     * Uniform 64-bit value from the platform CSPRNG.
     *
     * Multiplayer hosts use this for hidden-role gameplay seeds. The seed is
     * retained only in host state and must never be substituted with a public
     * room code, start nonce, or other peer-observable value.
     */
    fun randomLong(): Long = ParlorRandomIds.randomLong()

    /** 256-bit bearer capability used only for same-host rejoin. */
    fun rejoinToken256(): String = ParlorRandomIds.rejoinToken256()

    /** Uniform CSPRNG-backed characters, without modulo bias. */
    fun randomCharacters(length: Int, alphabet: String): String =
        ParlorRandomIds.randomCharacters(length, alphabet)
}

internal fun ByteArray.toLongBigEndian(): Long {
    require(size == Long.SIZE_BYTES) { "A Long requires exactly ${Long.SIZE_BYTES} bytes" }
    return fold(0L) { value, byte ->
        (value shl Byte.SIZE_BITS) or (byte.toLong() and UNSIGNED_BYTE_MASK_LONG)
    }
}

private const val UNSIGNED_BYTE_MASK_LONG = 0xffL
