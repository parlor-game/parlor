package com.parlor.games.dominoes.ui

import com.parlor.designsystem.results.PublicMatchFinish
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.games.dominoes.domain.DominoPhase
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_title

fun DominoState.completedMatchOutcome(): PublicMatchOutcome? {
    if (phase != DominoPhase.MatchResult || public.matchWinners.isEmpty()) return null
    val seats = players.filter { it.id in public.matchWinners }.map { it.seat + 1 }
    val winningScore = public.scores.values.maxOrNull()
    return PublicMatchOutcome(Res.string.dom_title, PublicMatchFinish.WinningSeats(seats, winningScore), public.round)
}
