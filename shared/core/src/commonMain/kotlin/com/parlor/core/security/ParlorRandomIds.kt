package com.parlor.core.security

/** Platform CSPRNG used for session IDs, gameplay seeds, and security-sensitive entropy. */
internal expect fun secureRandomBytes(size: Int): ByteArray

object ParlorRandomIds {
    /** 128-bit identifier suitable for sessions, commands, and messages. */
    fun id128(): String = secureRandomBytes(ID_128_BYTES).toLowerHex()

    /**
     * Uniform 64-bit value from the platform CSPRNG.
     *
     * Multiplayer hosts use this for hidden-role gameplay seeds. The seed is
     * retained only in host state and must never be substituted with a public
     * room code, start nonce, or other peer-observable value.
     */
    fun randomLong(): Long = secureRandomBytes(Long.SIZE_BYTES).toLongBigEndian()

    /** 256-bit bearer capability used only for same-host rejoin. */
    fun rejoinToken256(): String = secureRandomBytes(TOKEN_256_BYTES).toLowerHex()

    /** Uniform CSPRNG-backed characters, without modulo bias. */
    fun randomCharacters(length: Int, alphabet: String): String {
        require(length > 0) { "length must be positive" }
        require(alphabet.length in MIN_ALPHABET_SIZE..MAX_ALPHABET_SIZE) {
            "alphabet must contain $MIN_ALPHABET_SIZE..$MAX_ALPHABET_SIZE characters"
        }
        require(alphabet.toSet().size == alphabet.length) {
            "alphabet must not contain duplicate characters"
        }
        val acceptedRange = BYTE_VALUE_COUNT - (BYTE_VALUE_COUNT % alphabet.length)
        return buildString(length) {
            while (this.length < length) {
                secureRandomBytes(length).forEach { byte ->
                    val value = byte.toInt() and UNSIGNED_BYTE_MASK
                    if (value < acceptedRange && this.length < length) {
                        append(alphabet[value % alphabet.length])
                    }
                }
            }
        }
    }

    private const val ID_128_BYTES = 16
    private const val TOKEN_256_BYTES = 32
    private const val MIN_ALPHABET_SIZE = 2
    private const val MAX_ALPHABET_SIZE = 128
    private const val BYTE_VALUE_COUNT = 256
    private const val UNSIGNED_BYTE_MASK = 0xff
}

internal fun ByteArray.toLongBigEndian(): Long {
    require(size == Long.SIZE_BYTES) { "A Long requires exactly ${Long.SIZE_BYTES} bytes" }
    return fold(0L) { value, byte ->
        (value shl Byte.SIZE_BITS) or (byte.toLong() and UNSIGNED_BYTE_MASK_LONG)
    }
}

private const val UNSIGNED_BYTE_MASK_LONG = 0xffL
