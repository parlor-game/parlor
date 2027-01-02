package com.parlor.app.shell.profile

import com.parlor.session.profile.MatchCompletion
import com.parlor.session.profile.MatchCompletionObserver
import com.parlor.storage.profile.MatchHistoryRecord
import com.parlor.storage.profile.MatchParticipant
import com.parlor.storage.profile.MatchStanding
import com.parlor.storage.profile.ProfileStatsStore
import kotlinx.coroutines.CancellationException

internal class ProfileCompletionRecorder(private val store: ProfileStatsStore) : MatchCompletionObserver() {
    override suspend fun record(match: MatchCompletion) {
        val record = try {
            MatchHistoryRecord(
                match.completionId,
                match.gameId,
                match.participants.map { MatchParticipant(it.displayName, MatchStanding.valueOf(it.standing.name)) },
                match.localSeatIndex,
            )
        } catch (_: IllegalArgumentException) {
            // A malformed label or identifier must never interrupt play.
            return
        }
        try {
            store.recordMatch(record)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // Recording history is best-effort and must never interrupt or crash an active session.
            Unit
        }
    }

    override suspend fun recordPartyNight(finalMatchId: String) {
        try {
            store.recordPartyNight("night:${finalMatchId.removePrefix("match:")}", finalMatchId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // Recording Party Night completion is best-effort and must never crash the session scope.
            Unit
        }
    }
}
