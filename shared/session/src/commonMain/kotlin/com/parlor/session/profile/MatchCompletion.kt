package com.parlor.session.profile

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.PublicPartyPlaylist
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

enum class CompletedStanding { Win, Loss, NoWinner, Unknown }

data class CompletedParticipant(val displayName: String, val standing: CompletedStanding)

/** Public outcome data only. Seat attribution is resolved before leaving the runtime. */
data class MatchCompletion(
    val completionId: String,
    val gameId: GameId,
    val participants: List<CompletedParticipant>,
    val localSeatIndex: Int?,
)

abstract class MatchCompletionObserver : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<MatchCompletionObserver>

    abstract suspend fun record(match: MatchCompletion)
    abstract suspend fun recordPartyNight(finalMatchId: String)
}

fun <S : GameState, A : GameAction, E : GameEvent> CoroutineScope.matchCompletionPublisher(
    definition: GameDefinition<S, A, E>,
    session: SessionId,
    localSeat: PlayerId? = null,
    party: Boolean = false,
): (suspend (S) -> Unit)? =
    coroutineContext[MatchCompletionObserver]?.publisher(definition, session, localSeat, party)

fun <S : GameState, A : GameAction, E : GameEvent> MatchCompletionObserver.publisher(
    definition: GameDefinition<S, A, E>,
    session: SessionId,
    localSeat: PlayerId? = null,
    party: Boolean = false,
): suspend (S) -> Unit = record@{ state ->
    val outcome = definition.completedOutcome(state, localSeat) ?: return@record
    val localIndex = state.players.indexOfFirst { it.id == localSeat }.takeIf { it >= 0 }
    if (localSeat != null && localIndex == null) return@record
    val winsBySeat = outcome.winsBySeat
    val participants = state.players.map { player ->
        val standing = if (winsBySeat == null) CompletedStanding.NoWinner else when (winsBySeat[player.id]) {
            true -> CompletedStanding.Win
            false -> CompletedStanding.Loss
            null -> CompletedStanding.Unknown
        }
        CompletedParticipant(player.displayName, standing)
    }
    val completion = MatchCompletion(
        matchCompletionId(session, if (party) null else outcome.generation),
        definition.id,
        participants,
        localIndex,
    )
    // Finish a committed write even when the underlying session is being closed.
    withContext(NonCancellable) { record(completion) }
}

internal suspend fun MatchCompletionObserver.recordPlaylist(
    playlist: PublicPartyPlaylist,
    self: PlayerId,
    supportedGames: Set<GameProtocolRef> = playlist.games.toSet(),
) {
    val games = playlist.completedMatchIds.zip(playlist.games).toMap()
    for (score in playlist.scores) {
        val game = games.getValue(score.matchId)
        if (game !in supportedGames) continue
        val localIndex = score.seats.indexOfFirst { it.playerId == self }
        if (localIndex < 0) continue
        val hasWinner = score.hasWinner
        val participants = score.seats.map { seat ->
            val standing = when {
                !hasWinner -> CompletedStanding.NoWinner
                seat.won -> CompletedStanding.Win
                else -> CompletedStanding.Loss
            }
            CompletedParticipant(seat.displayName, standing)
        }
        record(MatchCompletion(matchCompletionId(score.matchId), game.gameId, participants, localIndex))
    }
    if (playlist.nextGame == null && playlist.games.last() in supportedGames) {
        playlist.completedMatchIds.lastOrNull()?.let { recordPartyNight(matchCompletionId(it)) }
    }
}

private fun matchCompletionId(session: SessionId, generation: Long? = null): String =
    if (generation == null) "match:${session.raw}" else "match:${session.raw}:$generation"
