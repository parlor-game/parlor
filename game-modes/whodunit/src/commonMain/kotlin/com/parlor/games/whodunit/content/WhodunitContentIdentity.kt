package com.parlor.games.whodunit.content

import com.parlor.content.schema.CaseEnvelope
import com.parlor.core.security.ParlorHashes
import com.parlor.core.versioning.SemVer
import com.parlor.sdk.multiplayer.GameContentIdentity
import com.parlor.sdk.multiplayer.GameStartOffer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Exact, non-secret identity of the validated content used by one session. */
data class WhodunitContentIdentity(
    val version: String,
    val digest: String,
) {
    init {
        require(version.isValidSemVer()) {
            "Invalid Whodunit content version"
        }
        require(digest.length == SHA_256_HEX_LENGTH && digest.all { it in HEX }) {
            "Invalid Whodunit content digest"
        }
    }

    /** Encodes this content identity for the SDK multiplayer start offer. */
    fun toGameContentIdentity(): GameContentIdentity {
        val semVer = SemVer.parse(version)
        require(
            semVer.major in 0..MAX_PACKED_MAJOR &&
                semVer.minor in 0 until VERSION_MINOR_MULTIPLIER &&
                semVer.patch in 0 until VERSION_MINOR_MULTIPLIER,
        ) {
            "Whodunit content version out of packed range"
        }
        return GameContentIdentity(
            caseVersion = semVer.major * VERSION_MAJOR_MULTIPLIER +
                semVer.minor * VERSION_MINOR_MULTIPLIER +
                semVer.patch,
            caseDigest = digest,
        )
    }
}

private fun String.isValidSemVer(): Boolean = try {
    SemVer.parse(this)
    true
} catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
    false
}

/**
 * Produces a stable SHA-256 identity for gameplay-visible case content.
 * Object keys are recursively sorted so insignificant JSON key ordering does
 * not split a room. The legacy delivery-signature field is excluded because
 * it is not game content. Current validation rejects every non-null signature:
 * this release does not claim signature verification without a versioned,
 * key-pinned verifier.
 */
fun CaseEnvelope.contentIdentity(): WhodunitContentIdentity {
    val unsignedEnvelope = copy(signature = null)
    val encoded = IDENTITY_JSON.encodeToJsonElement(
        CaseEnvelope.serializer(),
        unsignedEnvelope,
    )
    val canonical = IDENTITY_JSON.encodeToString(
        JsonElement.serializer(),
        encoded.canonicalized(),
    ).encodeToByteArray()
    val digest = try {
        ParlorHashes.sha256Hex(canonical)
    } finally {
        canonical.fill(0)
    }
    return WhodunitContentIdentity(
        version = version.toString(),
        digest = digest,
    )
}

/** Requires the peer's independently loaded case to match the host exactly. */
fun GameStartOffer.matches(case: CaseEnvelope): Boolean =
    contentIdentity == case.contentIdentity().toGameContentIdentity()

private fun JsonElement.canonicalized(): JsonElement = when (this) {
    is JsonArray -> JsonArray(map(JsonElement::canonicalized))
    is JsonObject -> JsonObject(
        entries.sortedBy(Map.Entry<String, JsonElement>::key)
            .associate { (key, value) -> key to value.canonicalized() },
    )
    else -> this
}

private val IDENTITY_JSON = Json {
    encodeDefaults = true
    explicitNulls = true
}
private const val HEX = "0123456789abcdef"
private const val SHA_256_HEX_LENGTH = 64
private const val VERSION_MAJOR_MULTIPLIER = 1_000_000
private const val VERSION_MINOR_MULTIPLIER = 1_000
private const val MAX_PACKED_MAJOR = 2_000
