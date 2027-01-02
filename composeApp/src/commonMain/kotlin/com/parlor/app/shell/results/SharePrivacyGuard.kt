package com.parlor.app.shell.results

import com.parlor.networking.room.RoomInputPolicy

/**
 * The formatter supplies trusted lines using bundled resources and typed outcome numbers.
 * This syntax check cannot establish the origin of a line. Keep player and game text
 * out of the formatter inputs even when it consists entirely of letters.
 */
internal class PublicSharePayload private constructor(val text: String) {
    companion object {
        fun fromLocalizedLines(lines: List<String>): PublicSharePayload? {
            if (!SharePrivacyGuard.accepts(lines)) return null
            return PublicSharePayload(lines.joinToString("\n"))
        }
    }
}

private object SharePrivacyGuard {
    private const val MAX_TEXT_LENGTH = 32_768
    private const val MAX_WORD_LENGTH = 32
    // Exclude '.', ':', '/', and '=' so IPv4/IPv6 addresses, hostnames, URLs, and key=value pairs remain rejected.
    private const val ALLOWED_PUNCTUATION = " ,،-'’!?—–"

    fun accepts(lines: List<String>): Boolean =
        lines.isNotEmpty() && lines.sumOf { it.length.toLong() + 1 } - 1 <= MAX_TEXT_LENGTH &&
            lines.all { line ->
                line.isNotBlank() &&
                    line.all(::isAllowedChar) &&
                    line.splitToSequence(' ', ',', '،', '-', '—', '–', '!', '?').none { word ->
                        word.length > MAX_WORD_LENGTH || RoomInputPolicy.isValidRoomCode(word)
                    }
            }

    private fun isAllowedChar(ch: Char): Boolean =
        ch.isLetterOrDigit() || ch.category == CharCategory.NON_SPACING_MARK || ch in ALLOWED_PUNCTUATION
}
