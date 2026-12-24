package com.parlor.games.ghamza.domain

import com.parlor.engine.state.Player
import com.parlor.sdk.rules.RosterPolicy

/** Matches the shared admission contract without importing transport into the rules. */
object GhamzaRoster {
    const val MIN_PLAYERS = 3
    const val MAX_PLAYERS = 12
    val PLAYER_COUNTS: IntRange = MIN_PLAYERS..MAX_PLAYERS

    fun isValidRoster(players: List<Player>): Boolean =
        RosterPolicy.isValidRoster(players, PLAYER_COUNTS)

    fun isValidPlayerId(value: String): Boolean = RosterPolicy.isValidPlayerId(value)

    fun isValidDisplayName(value: String): Boolean = RosterPolicy.isValidDisplayName(value)
}
