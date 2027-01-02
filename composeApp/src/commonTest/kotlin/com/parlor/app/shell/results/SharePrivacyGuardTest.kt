package com.parlor.app.shell.results

import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.games.ghamza.GhamzaIds
import com.parlor.games.wordimpostor.WordImpostorIds
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.PublicPartyMatchScore
import com.parlor.networking.protocol.PublicPartyPlaylist
import com.parlor.networking.protocol.PublicPartyScoredSeat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SharePrivacyGuardTest {
    @Test
    fun rejects_unsafe_syntax_in_either_heading_or_detail() {
        val validHeading = "Ghamza match highlights"
        val validDetail = "Final round winner, seat 1"
        val unsafe = listOf(
            "اسم\u061C", "اسم\u200F", "اسم\u202E", "اسم\u2067", "اس\u200Dم", "اس\u200Cم",
            "192.0.2.1", "2001:db8::1", "https://example.test", "parlor://join/ABCDEF",
            "ABCDEF", "Winner، ABCDEF", "Seat 1\nWinker",
        )
        for (input in unsafe) {
            assertNull(PublicSharePayload.fromLocalizedLines(listOf(input, validDetail)), input)
            assertNull(PublicSharePayload.fromLocalizedLines(listOf(validHeading, input)), input)
        }
        assertNull(PublicSharePayload.fromLocalizedLines(emptyList()))
        assertNull(PublicSharePayload.fromLocalizedLines(List(8_193) { "Seat" }))
    }

    @Test
    fun accepts_public_bilingual_titles_and_numeric_seat_labels() {
        val examples = listOf(
            listOf("Ghamza match highlights", "Final round winner, seat 1", "No overall match winner"),
            listOf("Word Impostor match highlights", "Winning seats 1, 3", "Winning score 7"),
            listOf("ملخص مباراة غمزة", "الفائز بالجولة الأخيرة، المقعد 1", "لا يوجد فائز إجمالي في المباراة"),
            listOf("ملخص الليلة الجماعية", "اللاعب ١، مرات الفوز ٢، المشاركات المحتسبة ٣"),
        )
        for (lines in examples) {
            assertEquals(lines.joinToString("\n"), assertNotNull(PublicSharePayload.fromLocalizedLines(lines)).text)
        }
    }

    @Test
    fun allows_arabic_diacritics_and_safe_punctuation_while_rejecting_codes_and_control_chars() {
        val allowed = listOf(
            listOf("Pass-and-play highlights", "Winner's table — seat 1!"),
            listOf("Parlor’s match highlights", "Final score, seat 2"),
            listOf(
                "مل\u064Eخ\u0651\u064Eص المباراة",
                "الفائز ب\u0650الج\u064Eولة — المقعد 1",
            ),
        )
        for (lines in allowed) {
            assertEquals(
                lines.joinToString("\n"),
                assertNotNull(PublicSharePayload.fromLocalizedLines(lines), lines.joinToString(" | ")).text,
            )
        }

        val rejected = listOf(
            "Room - ABCDEF",
            "Winner - WX2Y3Z",
            "234567",
            "192.0.2.1",
            "2001:db8::1",
            "Match\u0000highlights",
            "Match\rhighlights",
            "Match\thighlights",
            "Match\u202Ehighlights",
        )
        for (bad in rejected) {
            assertNull(PublicSharePayload.fromLocalizedLines(listOf(bad, "Final score, seat 1")), bad)
        }
    }

    @Test
    fun party_highlights_exclude_participation_only_receipts_and_ignore_display_names() {
        val first = SessionId("first")
        val second = SessionId("second")
        val ghamza = GameProtocolRef(GhamzaIds.Game, GhamzaIds.VERSION)
        val wordImpostor = GameProtocolRef(WordImpostorIds.Game, WordImpostorIds.VERSION)
        val seats = listOf(
            PublicPartyScoredSeat(PlayerId("p0"), "Winker", false),
            PublicPartyScoredSeat(PlayerId("p1"), "1", false),
            PublicPartyScoredSeat(PlayerId("p2"), "Word Impostor", false),
            PublicPartyScoredSeat(PlayerId("p3"), "Pizza", false),
        )
        val participation = PublicPartyMatchScore(first, seats)
        val scored = PublicPartyMatchScore(second, listOf(seats[3].copy(won = true), seats[1]))
        assertFalse(participation.hasWinner)
        val playlist = PublicPartyPlaylist(listOf(ghamza, wordImpostor), listOf(first, second), listOf(participation, scored))
        val expected = PartyHighlights(2, 1, listOf(PartyStanding(1, 1, 1), PartyStanding(2, 0, 1)))
        assertEquals(expected, playlist.completedHighlights())

        val renamed = playlist.copy(scores = playlist.scores.map { score ->
            score.copy(seats = score.seats.mapIndexed { index, seat -> seat.copy(displayName = "Player ${index + 1}") })
        })
        assertEquals(expected, renamed.completedHighlights())
    }
}
