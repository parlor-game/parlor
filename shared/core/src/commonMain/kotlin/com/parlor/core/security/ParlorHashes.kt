package com.parlor.core.security

/** Platform SHA-256 primitive. */
internal expect fun platformSha256(input: ByteArray): ByteArray

/** Cryptographic digest helpers shared across protocol, storage, and game modules. */
object ParlorHashes {
    fun sha256(input: ByteArray): ByteArray = platformSha256(input)

    fun sha256Utf8(input: String): ByteArray {
        val bytes = input.encodeToByteArray()
        return try {
            sha256(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    fun sha256Hex(input: ByteArray): String = sha256(input).toLowerHex()

    fun sha256Utf8Hex(input: String): String = sha256Utf8(input).toLowerHex()

    /** Constant-work comparison for equal-length secret digests. */
    fun constantTimeEquals(left: ByteArray, right: ByteArray): Boolean {
        var difference = left.size xor right.size
        val maximum = maxOf(left.size, right.size)
        for (index in 0 until maximum) {
            val leftValue = if (index < left.size) left[index].toInt() else 0
            val rightValue = if (index < right.size) right[index].toInt() else 0
            difference = difference or (leftValue xor rightValue)
        }
        return difference == 0
    }
}

private val HEX_DIGITS = "0123456789abcdef".toCharArray()

internal fun ByteArray.toLowerHex(): String = buildString(size * HEX_CHARACTERS_PER_BYTE) {
    for (value in this@toLowerHex) {
        val unsigned = value.toInt() and UNSIGNED_BYTE_MASK
        append(HEX_DIGITS[unsigned ushr HALF_BYTE_BITS])
        append(HEX_DIGITS[unsigned and HALF_BYTE_MASK])
    }
}

private const val UNSIGNED_BYTE_MASK = 0xff
private const val HEX_CHARACTERS_PER_BYTE = 2
private const val HALF_BYTE_BITS = 4
private const val HALF_BYTE_MASK = 0x0f
