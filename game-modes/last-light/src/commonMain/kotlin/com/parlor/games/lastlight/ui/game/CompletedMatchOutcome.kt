package com.parlor.games.lastlight.ui.game

import com.parlor.designsystem.results.PublicMatchFinish
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.model.GameView
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.summary_game_title

fun GameView.completedMatchOutcome(): PublicMatchOutcome? {
    if (phase != GamePhase.FINISHED || winnerId == null) return null
    val winner = players.indexOfFirst { it.id == winnerId }
    if (winner < 0) return null
    return PublicMatchOutcome(Res.string.summary_game_title, PublicMatchFinish.WinningSeats(listOf(winner + 1)), roundNumber)
}
