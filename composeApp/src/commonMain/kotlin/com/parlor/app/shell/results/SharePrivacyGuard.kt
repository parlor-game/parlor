package com.parlor.app.shell.results

import com.parlor.networking.room.RoomInputPolicy

/**
 * Only the formatter supplies lines, using bundled resources and typed outcome numbers.
 * This final check rejects unexpected syntax (including URL/IP/credential delimiters and
 * control characters) and bare room codes before any text reaches the card or OS.
 */
internal class PublicSharePayload private constructor(val text: String) {
    companion object {
        fun fromLocalizedLines(lines: List<String>): PublicSharePayload? {
            val text = lines.joinToString("\n")
            return text.takeIf { SharePrivacyGuard.accepts(lines, it.length) }?.let(::PublicSharePayload)
        }
    }
}

private object SharePrivacyGuard {
    private const val MAX_TEXT_LENGTH = 32_768
    private const val MAX_WORD_LENGTH = 32
    private const val SEPARATORS = " ,،"

    fun accepts(lines: List<String>, length: Int): Boolean =
        length in 1..MAX_TEXT_LENGTH && lines.all { line ->
            line.isNotBlank() &&
                line.all { it.isLetterOrDigit() || it in SEPARATORS } &&
                line.splitToSequence(' ', ',', '،').none { word ->
                    word.length > MAX_WORD_LENGTH || RoomInputPolicy.isValidRoomCode(word)
                }
        }
}
