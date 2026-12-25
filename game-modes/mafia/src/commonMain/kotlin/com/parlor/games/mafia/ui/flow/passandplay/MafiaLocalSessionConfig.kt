package com.parlor.games.mafia.ui.flow.passandplay

import com.parlor.core.ids.SessionId
import com.parlor.core.security.ParlorRandomIds
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.mafia.MafiaIds

/** Builds a local config without exposing the hidden gameplay seed through its persistent id. */
internal fun createLocalMafiaSessionConfig(
    players: List<Player>,
    randomSeed: Long,
    restoredSessionId: SessionId?,
    sessionIdGenerator: () -> String = ParlorRandomIds::id128,
): SessionConfig = SessionConfig(
    sessionId = restoredSessionId ?: SessionId(sessionIdGenerator()),
    caseId = MafiaIds.DefaultCaseId,
    modeId = MafiaIds.ClassicModeId,
    players = players,
    randomSeed = randomSeed,
)
