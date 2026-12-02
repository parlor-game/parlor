package com.parlor.games.mafia.ui

import com.parlor.designsystem.results.PublicMatchFinish
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.mafia.domain.state.Team
import com.parlor.games.mafia.domain.state.completedPartyMatch
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.postgame_mafia_wins
import com.parlor.games.mafia.resources.postgame_town_wins
import com.parlor.games.mafia.resources.settings_title

fun MafiaState.completedMatchOutcome(): PublicMatchOutcome? {
    if (!completedPartyMatch) return null
    val side = when (public.winner) {
        Team.Mafia -> Res.string.postgame_mafia_wins
        Team.Town -> Res.string.postgame_town_wins
        null -> return null
    }
    return PublicMatchOutcome(Res.string.settings_title, PublicMatchFinish.Side(side))
}
