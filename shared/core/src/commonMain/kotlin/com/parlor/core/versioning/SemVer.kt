package com.parlor.core.versioning

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Semver-like dotted integer version: `"1.2.3"`. Used for content versions,
 * minimum app version, snapshot versions.
 *
 * Comparison is component-wise. Extra trailing components default to zero.
 */
@Serializable(with = SemVer.Serializer::class)
data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {

    init {
        require(major >= 0) { "Negative major in SemVer: $major" }
        require(minor >= 0) { "Negative minor in SemVer: $minor" }
        require(patch >= 0) { "Negative patch in SemVer: $patch" }
    }

    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private const val MAX_COMPONENTS = 3
        private const val DECIMAL_BASE = 10

        /**
         * Strict single-pass parse. Every present component must be an unsigned
         * ASCII decimal integer; absent trailing components default to 0 (so
         * "1" → 1.0.0, "1.2" → 1.2.0). Malformed ("1.x", "1.2.beta", "1.",
         * "1..3"), signed ("-1.0.0", "+1.0.0"), or over-long inputs throw
         * [IllegalArgumentException].
         */
        fun parse(s: String): SemVer {
            var start = 0
            var end = s.length
            while (start < end && s[start].isWhitespace()) start++
            while (end > start && s[end - 1].isWhitespace()) end--
            require(start < end) { "Invalid SemVer: '$s'" }

            var major = 0
            var minor = 0
            var patch = 0
            var component = 0
            var index = start

            while (true) {
                require(component < MAX_COMPONENTS) { "Invalid SemVer: '$s'" }
                val componentStart = index
                var value = 0
                while (index < end && s[index] != '.') {
                    val ch = s[index]
                    require(ch in '0'..'9') { "Invalid component in SemVer '$s'" }
                    val digit = ch - '0'
                    require(value <= (Int.MAX_VALUE - digit) / DECIMAL_BASE) {
                        "Overflow in SemVer '$s'"
                    }
                    value = value * DECIMAL_BASE + digit
                    index++
                }
                require(index > componentStart) { "Invalid SemVer: '$s'" }
                when (component) {
                    0 -> major = value
                    1 -> minor = value
                    2 -> patch = value
                }
                if (index == end) break
                index++ // skip '.'
                component++
            }
            return SemVer(major = major, minor = minor, patch = patch)
        }

        val ZERO = SemVer(0, 0, 0)
    }

    object Serializer : KSerializer<SemVer> {
        override val descriptor: SerialDescriptor =
            PrimitiveSerialDescriptor("SemVer", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: SemVer) {
            encoder.encodeString(value.toString())
        }

        override fun deserialize(decoder: Decoder): SemVer {
            val raw = decoder.decodeString()
            return try {
                parse(raw)
            } catch (failure: IllegalArgumentException) {
                throw SerializationException(failure.message ?: "Invalid SemVer", failure)
            }
        }
    }
}
