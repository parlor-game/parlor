package com.parlor.app.shell.results

import com.parlor.networking.protocol.PublicPartyMatchScore
import com.parlor.networking.protocol.PublicPartyPlaylist
import com.parlor.networking.protocol.PublicPartyScoredSeat

internal data class PartyStanding(val number: Int, val wins: Int, val played: Int)

internal data class PartyHighlights(
    val completedMatches: Int,
    val scoredMatches: Int,
    val standings: List<PartyStanding>,
)

internal fun PublicPartyPlaylist.scoredAppearances(): Collection<List<PublicPartyScoredSeat>> =
    scores.filter(PublicPartyMatchScore::hasWinner)
        .flatMap { it.seats }
        .groupBy(PublicPartyScoredSeat::playerId)
        .values

internal fun PublicPartyPlaylist.completedHighlights(): PartyHighlights? {
    if (nextGame != null) return null
    val scored = scores.filter(PublicPartyMatchScore::hasWinner)
    val standings = scoredAppearances().mapIndexed { index, appearances ->
        PartyStanding(index + 1, appearances.count(PublicPartyScoredSeat::won), appearances.size)
    }.sortedByDescending(PartyStanding::wins)
    return PartyHighlights(completedMatchIds.size, scored.size, standings)
}
