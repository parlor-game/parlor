package com.parlor.games.lastlight.ui.flow.multidevice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.parlor.games.lastlight.domain.action.LastLightAction
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.projection.LastLightProjectionPolicy
import com.parlor.games.lastlight.domain.state.LastLightState
import com.parlor.games.lastlight.ui.flow.common.LastLightSessionTable
import com.parlor.sdk.multiplayer.MultiplayerTableSession

/** A seated projection and callbacks are the complete multiplayer rendering contract. */
@Composable
internal fun LastLightMultiplayerTable(
    session: MultiplayerTableSession<LastLightState, LastLightAction>,
    modifier: Modifier = Modifier,
) {
    val state = session.state
    val view = remember(state, session.selfPlayerId) {
        LastLightProjectionPolicy.viewFor(state, session.selfPlayerId)
    }
    val canSendAction = session.enabled && session.isConnected && session.isForeground
    val composedHostEpoch = session.host.currentVisibility().privacyEpoch
    val visibilityStillCurrent: () -> Boolean = {
        val current = session.host.currentVisibility()
        current.isForeground && !current.privateContentCovered && current.privacyEpoch == composedHostEpoch
    }

    LastLightSessionTable(
        sessionId = session.sessionId,
        view = view,
        isHost = session.isHost,
        canSendAction = canSendAction,
        pendingAction = null,
        privateContentVisible = session.isConnected && session.isForeground,
        canAdvanceRound = session.isHost && state.phase == GamePhase.ROUND_ENDED,
        canReturnToLobby = session.isHost && state.phase == GamePhase.FINISHED,
        onPlay = { cardIds ->
            if (canSendAction && visibilityStillCurrent() && view.availableActions.canPlay) {
                session.onAction(LastLightAction.PlayCards(session.selfPlayerId, cardIds))
            }
        },
        onChallenge = {
            if (canSendAction && visibilityStillCurrent() && view.availableActions.canChallenge) {
                session.onAction(LastLightAction.Challenge(session.selfPlayerId))
            }
        },
        onNextRound = {
            if (canSendAction && visibilityStillCurrent() && session.isHost && state.phase == GamePhase.ROUND_ENDED) {
                session.onAction(LastLightAction.NextRound)
            }
        },
        onReturnToLobby = {
            if (canSendAction && visibilityStillCurrent() && session.isHost && state.phase == GamePhase.FINISHED) {
                session.onLeave()
            }
        },
        onRequestLeave = session.onLeave,
        privacyEpoch = session.privacyEpoch,
        isForeground = session.isForeground,
        canToggleAwake = visibilityStillCurrent,
        connected = session.isConnected,
        isPartyMatch = session.isPartyMatch,
        modifier = modifier,
    )
}
