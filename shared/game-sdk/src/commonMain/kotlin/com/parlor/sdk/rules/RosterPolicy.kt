package com.parlor.sdk.rules

import com.parlor.core.ids.PlayerId
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.core.text.DisplayTextScalars
import com.parlor.engine.state.Player

/** Shared admission and roster invariant policy for all Parlor games. */
object RosterPolicy {
    const val MAX_PLAYER_ID_LENGTH: Int = 64

    fun isValidPlayerId(id: PlayerId): Boolean = isValidPlayerId(id.raw)

    fun isValidPlayerId(raw: String): Boolean =
        raw.isNotBlank() &&
            raw.length <= MAX_PLAYER_ID_LENGTH &&
            DisplayTextScalars.containsOnlySafeScalars(raw)

    fun isValidDisplayName(name: String): Boolean =
        name == DisplayNamePolicy.normalizeDisplayName(name) &&
            DisplayNamePolicy.isValidDisplayName(name)

    fun isValidRoster(players: List<Player>, playerCounts: IntRange): Boolean {
        if (players.size !in playerCounts) return false
        if (players.mapTo(mutableSetOf()) { it.id }.size != players.size) return false
        if (!DisplayNamePolicy.areValidDistinctDisplayNames(players.map { it.displayName })) return false
        return players.withIndex().all { (seat, player) ->
            player.seat == seat && isValidPlayerId(player.id)
        }
    }
}
