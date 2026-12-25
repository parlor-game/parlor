package com.parlor.games.mafia

import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId

object MafiaIds {
    val GameId = GameId("mafia")
    val ClassicModeId = ModeId("classic")
    val DefaultCaseId = CaseId("default")

    // v2 removes two serialized actions that never represented a legal
    // state transition (AcknowledgePostGame and ReadmitPlayer).
    const val VERSION: Int = 2
}
