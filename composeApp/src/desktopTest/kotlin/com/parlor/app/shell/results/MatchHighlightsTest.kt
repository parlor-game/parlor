package com.parlor.app.shell.results

import com.parlor.designsystem.results.PublicMatchFinish
import com.parlor.games.dominoes.domain.DominoPhase
import com.parlor.games.dominoes.ui.completedMatchOutcome
import com.parlor.games.ghamza.domain.GhamzaPhase
import com.parlor.games.ghamza.ui.completedMatchOutcome
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.ui.game.completedMatchOutcome
import com.parlor.games.mafia.ui.completedMatchOutcome
import com.parlor.games.whodunit.domain.event.KillerWinCause
import com.parlor.games.whodunit.domain.event.Verdict
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.ui.completedMatchOutcome
import com.parlor.games.wordimpostor.domain.WordImpostorPhase
import com.parlor.games.wordimpostor.ui.completedMatchOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MatchHighlightsTest {
    @Test
    fun whodunit_summarizes_the_public_verdict_without_the_solution() {
        val solved = MatchResultFixtures.whodunit()
        val outcome = assertNotNull(solved.completedMatchOutcome())
        val escaped = solved.copy(public = solved.public.copy(
            verdict = Verdict.KillerWins("another solution", KillerWinCause.TieUnresolved),
        ))
        assertNotEquals(assertIs<PublicMatchFinish.Side>(outcome.finish), escaped.completedMatchOutcome()?.finish)
        assertEquals(outcome, solved.copy(
            public = solved.public.copy(verdict = Verdict.PlayersWin("another solution"), revealedClues = emptyList()),
            privatePerPlayer = emptyMap(),
        ).completedMatchOutcome())
        assertNull(solved.copy(phase = WhodunitPhase.FinalVote).completedMatchOutcome())
        assertNull(escaped.copy(public = escaped.public.copy(
            verdict = Verdict.KillerWins("another solution", KillerWinCause.GameEndedEarly),
        )).completedMatchOutcome())
    }

    @Test
    fun mafia_summarizes_the_winning_team_without_roles() {
        val state = MatchResultFixtures.mafia()
        val outcome = assertNotNull(state.completedMatchOutcome())
        assertIs<PublicMatchFinish.Side>(outcome.finish)
        assertEquals(outcome, state.copy(privatePerPlayer = emptyMap()).completedMatchOutcome())
        assertNull(state.copy(public = state.public.copy(winner = null)).completedMatchOutcome())
        assertNull(state.copy(public = state.public.copy(droppedPlayers = setOf(MatchResultFixtures.first))).completedMatchOutcome())
    }

    @Test
    fun last_light_shares_the_last_survivor_seat_and_round_count() {
        val view = MatchResultFixtures.lastLight()
        val outcome = assertNotNull(view.completedMatchOutcome())
        assertEquals(PublicMatchFinish.WinningSeats(listOf(3)), outcome.finish)
        assertEquals(4, outcome.rounds)
        assertEquals(outcome, view.copy(yourHand = emptyList()).completedMatchOutcome())
        assertNull(view.copy(phase = GamePhase.ROUND_ENDED).completedMatchOutcome())
        assertNull(view.copy(winnerId = null).completedMatchOutcome())
    }

    @Test
    fun word_impostor_includes_all_top_scoring_seats_and_omits_secret_words() {
        val state = MatchResultFixtures.wordImpostor()
        val outcome = assertNotNull(state.completedMatchOutcome())
        assertEquals(PublicMatchFinish.WinningSeats(listOf(1, 3), 7), outcome.finish)
        assertEquals(3, outcome.rounds)
        assertEquals(outcome, state.copy(public = state.public.copy(result = null), privatePerPlayer = emptyMap()).completedMatchOutcome())
        assertNull(state.copy(phase = WordImpostorPhase.RoundResult).completedMatchOutcome())
    }

    @Test
    fun ghamza_identifies_the_final_round_winner_only() {
        val state = MatchResultFixtures.ghamza()
        val outcome = assertNotNull(state.completedMatchOutcome())
        assertEquals(PublicMatchFinish.FinalRoundWinner(1), outcome.finish)
        assertEquals(3, outcome.rounds)
        assertNull(state.copy(phase = GhamzaPhase.RoundResult).completedMatchOutcome())
        assertNull(state.copy(phase = GhamzaPhase.Aborted).completedMatchOutcome())
    }

    @Test
    fun dominoes_uses_both_seats_from_the_authoritative_winning_side() {
        val state = MatchResultFixtures.dominoes()
        val outcome = assertNotNull(state.completedMatchOutcome())
        assertEquals(PublicMatchFinish.WinningSeats(listOf(1, 3), 101), outcome.finish)
        assertEquals(4, outcome.rounds)
        assertEquals(outcome, state.copy(privatePerPlayer = emptyMap()).completedMatchOutcome())
        assertNull(state.copy(phase = DominoPhase.RoundResult).completedMatchOutcome())
    }

    @Test
    fun party_counts_ties_and_excludes_unscored_matches_from_standings() {
        val playlist = MatchResultFixtures.party()
        assertEquals(
            PartyHighlights(3, 2, listOf(PartyStanding(1, 1, 1), PartyStanding(2, 1, 2), PartyStanding(3, 1, 1))),
            playlist.completedHighlights(),
        )
        assertEquals(PartyHighlights(3, 0, emptyList()), playlist.copy(scores = emptyList()).completedHighlights())
        val unscoredReceipt = playlist.scores.first().copy(
            matchId = playlist.completedMatchIds[1],
            seats = playlist.scores.first().seats.map { it.copy(won = false) },
        )
        assertEquals(
            PartyHighlights(3, 2, listOf(PartyStanding(1, 1, 1), PartyStanding(2, 1, 2), PartyStanding(3, 1, 1))),
            playlist.copy(scores = listOf(playlist.scores[0], unscoredReceipt, playlist.scores[1])).completedHighlights(),
        )
        assertNull(playlist.copy(completedMatchIds = playlist.completedMatchIds.dropLast(1), scores = playlist.scores.take(1))
            .completedHighlights())
    }
}
