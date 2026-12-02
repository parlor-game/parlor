package com.parlor.games.whodunit.ui

import com.parlor.designsystem.results.PublicMatchFinish
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.games.whodunit.domain.event.Verdict
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.domain.state.completedPartyMatch
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.summary_game_title
import com.parlor.games.whodunit.resources.summary_killer_victory
import com.parlor.games.whodunit.resources.summary_table_victory

fun WhodunitState.completedMatchOutcome(): PublicMatchOutcome? {
    if (!completedPartyMatch) return null
    val side = when (public.verdict) {
        is Verdict.PlayersWin -> Res.string.summary_table_victory
        is Verdict.KillerWins -> Res.string.summary_killer_victory
        null -> return null
    }
    return PublicMatchOutcome(Res.string.summary_game_title, PublicMatchFinish.Side(side))
}
