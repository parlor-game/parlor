package com.parlor.games.dominoes.domain

import com.parlor.engine.state.Player
import com.parlor.sdk.rules.RosterPolicy

/** Matches the shared admission contract without importing transport into the rules. */
object DominoRoster {
    const val MIN_PLAYERS = 2
    const val MAX_PLAYERS = 4

    fun isValidRoster(players: List<Player>): Boolean =
        RosterPolicy.isValidRoster(players, MIN_PLAYERS..MAX_PLAYERS)

    fun isValidPlayerId(value: String): Boolean =
        RosterPolicy.isValidPlayerId(value)

    fun isValidDisplayName(value: String): Boolean =
        RosterPolicy.isValidDisplayName(value)
}
