package com.parlor.networking.security

import com.parlor.core.security.ParlorHashes

/** Cryptographic digest helpers used for bearer-capability verification. */
object SecureHashes {
    fun sha256(input: ByteArray): ByteArray = ParlorHashes.sha256(input)

    fun sha256Utf8(input: String): ByteArray = ParlorHashes.sha256Utf8(input)

    /** Constant-work comparison for equal-length secret digests. */
    fun constantTimeEquals(left: ByteArray, right: ByteArray): Boolean =
        ParlorHashes.constantTimeEquals(left, right)
}
