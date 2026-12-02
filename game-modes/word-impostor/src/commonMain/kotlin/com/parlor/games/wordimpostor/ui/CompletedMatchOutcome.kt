package com.parlor.games.wordimpostor.ui

import com.parlor.designsystem.results.PublicMatchFinish
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_title

fun WordImpostorState.completedMatchOutcome(): PublicMatchOutcome? {
    val winners = matchWinners() ?: return null
    val seats = players.filter { it.id in winners }.map { it.seat + 1 }
    val winningScore = public.scores.values.maxOrNull()
    return PublicMatchOutcome(Res.string.wi_title, PublicMatchFinish.WinningSeats(seats, winningScore), public.round)
}
