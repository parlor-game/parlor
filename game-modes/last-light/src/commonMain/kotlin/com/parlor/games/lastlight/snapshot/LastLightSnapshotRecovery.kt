package com.parlor.games.lastlight.snapshot

import com.parlor.core.ids.SessionId
import com.parlor.core.versioning.SemVer
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.games.lastlight.LastLightIds
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.reducer.LastLightReducer
import com.parlor.games.lastlight.domain.rules.LastLightSessionRules
import com.parlor.games.lastlight.domain.state.LastLightState
import com.parlor.games.lastlight.random.LastLightRandom
import com.parlor.sdk.local.RestoredSnapshotEnvelope
import com.parlor.sdk.local.SnapshotRecoveryValidation

data class ResumedLastLightSession(val sessionId: SessionId, val state: LastLightState)

object LastLightSnapshotRecovery {
    val VERSION: SemVer = SemVer(1, 0, 0)
    const val PLAY_MODE_KEY: String = "playMode"
    const val PASS_AND_PLAY_MODE: String = "PassAndPlay"

    private val validator = LastLightCanonicalStateValidator(LastLightReducer(LastLightRandom::forRound))

    fun metadata(): Map<String, String> = mapOf(PLAY_MODE_KEY to PASS_AND_PLAY_MODE)

    fun validate(
        envelope: RestoredSnapshotEnvelope<LastLightState>,
    ): SnapshotRecoveryValidation<LastLightState> = validate(envelope.snapshot, envelope.state)

    fun validate(
        snapshot: GameSnapshot,
        state: LastLightState,
    ): SnapshotRecoveryValidation<LastLightState> {
        val envelopeValid = LastLightSessionRules.isValidPlayerId(snapshot.sessionId.raw) &&
            snapshot.gameId == LastLightIds.GameId &&
            snapshot.engineVersion == VERSION &&
            snapshot.metadata == metadata() &&
            snapshot.phaseId == state.phase.id
        if (!envelopeValid) {
            return SnapshotRecoveryValidation.Incompatible("Snapshot envelope is invalid for Last Light")
        }
        val stateRecoverable = state.phase != GamePhase.FINISHED &&
            !state.public.endedEarly &&
            state.public.disconnectedPlayers.isEmpty() &&
            state.public.droppedPlayers.isEmpty()
        if (!stateRecoverable) {
            return SnapshotRecoveryValidation.Incompatible("Snapshot state is not resumable in local play")
        }
        try {
            validator.requireValid(state)
        } catch (_: IllegalArgumentException) {
            return SnapshotRecoveryValidation.Incompatible("Snapshot state failed canonical validation")
        }
        return SnapshotRecoveryValidation.Valid(
            state = state,
            config = SessionConfig(
                sessionId = snapshot.sessionId,
                caseId = LastLightIds.CaseId,
                modeId = LastLightIds.StandardModeId,
                players = state.players.toList(),
                randomSeed = state.hostOnly.randomSeed,
            ),
        )
    }
}
