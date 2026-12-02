package com.parlor.app.shell.profile

import com.parlor.session.profile.MatchCompletion
import com.parlor.session.profile.MatchCompletionObserver
import com.parlor.storage.profile.MatchHistoryRecord
import com.parlor.storage.profile.MatchParticipant
import com.parlor.storage.profile.MatchStanding
import com.parlor.storage.profile.ProfileStatsStore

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
        store.recordMatch(record)
    }

    override suspend fun recordPartyNight(finalMatchId: String) {
        store.recordPartyNight("night:${finalMatchId.removePrefix("match:")}", finalMatchId)
    }
}
