package com.parlor.games.ghamza.ui

import com.parlor.designsystem.results.PublicMatchFinish
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.games.ghamza.domain.GhamzaPhase
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.ghamza.resources.Res
import com.parlor.games.ghamza.resources.gh_title

fun GhamzaState.completedMatchOutcome(): PublicMatchOutcome? {
    if (phase != GhamzaPhase.MatchResult) return null
    val winner = players.firstOrNull { it.id == public.result?.winner } ?: return null
    return PublicMatchOutcome(Res.string.gh_title, PublicMatchFinish.FinalRoundWinner(winner.seat + 1), public.round)
}
