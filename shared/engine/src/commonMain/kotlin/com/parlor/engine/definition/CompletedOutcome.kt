package com.parlor.engine.definition

import com.parlor.core.ids.PlayerId

/** Terminal standings only. Null [winsBySeat] denotes a game without a cumulative winner. */
data class CompletedOutcome(
    val generation: Long = 0L,
    val winsBySeat: Map<PlayerId, Boolean>? = null,
)

fun Set<PlayerId>.standingsFor(players: Iterable<PlayerId>): Map<PlayerId, Boolean> =
    players.associateWith { it in this }
