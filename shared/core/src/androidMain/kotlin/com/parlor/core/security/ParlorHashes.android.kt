package com.parlor.core.security

import java.security.MessageDigest

private val sha256Digest = object : ThreadLocal<MessageDigest>() {
    override fun initialValue(): MessageDigest = MessageDigest.getInstance("SHA-256")
}

internal actual fun platformSha256(input: ByteArray): ByteArray {
    val digest = checkNotNull(sha256Digest.get())
    digest.reset()
    return digest.digest(input)
}
