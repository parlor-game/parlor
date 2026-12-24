package com.parlor.games.lastlight.ui.flow.passandplay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.lastlight.domain.action.LastLightAction
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.projection.LastLightProjectionPolicy
import com.parlor.games.lastlight.domain.state.LastLightState
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.local_recovery_retry
import com.parlor.games.lastlight.resources.local_save_failed
import com.parlor.games.lastlight.ui.flow.common.LastLightSessionTable
import com.parlor.sdk.local.LocalTableSession
import org.jetbrains.compose.resources.stringResource

private data class LocalTurnKey(
    val round: Int,
    val playerId: PlayerId,
    val playSequence: Long,
)

/** Pass-and-play table enforcing per-turn device handoff and privacy reveal over [LocalTableSession]. */
@Composable
internal fun LastLightLocalTable(
    session: LocalTableSession<LastLightState, LastLightAction>,
    modifier: Modifier = Modifier,
) {
    val state = session.state
    val currentTurn = if (state.phase == GamePhase.PLAYING) {
        state.public.turnPlayerId?.let { turnId ->
            LocalTurnKey(
                round = state.public.roundNumber,
                playerId = PlayerId(turnId),
                playSequence = state.public.acceptedPlaySequence,
            )
        }
    } else {
        null
    }

    var readyTurn by remember(session.sessionId) { mutableStateOf<LocalTurnKey?>(null) }
    var lastPrivacyEpoch by remember(session.sessionId) { mutableLongStateOf(session.privacyEpoch) }
    val privacyChanged = session.privacyEpoch != lastPrivacyEpoch
    val composedHostEpoch = session.host.currentVisibility().privacyEpoch
    val visibilityStillCurrent: () -> Boolean = {
        val current = session.host.currentVisibility()
        current.isForeground && !current.privateContentCovered && current.privacyEpoch == composedHostEpoch
    }

    LaunchedEffect(session.sessionId, currentTurn, session.isForeground, session.privacyEpoch) {
        val interrupted = !session.isForeground || session.privacyEpoch != lastPrivacyEpoch
        lastPrivacyEpoch = session.privacyEpoch
        if (interrupted || readyTurn != currentTurn) {
            readyTurn = null
            if (session.activeViewer != null) {
                session.onSetActiveViewer(null)
            }
        }
    }

    val viewerReady = currentTurn != null &&
        session.isForeground &&
        !privacyChanged &&
        readyTurn == currentTurn &&
        session.activeViewer == currentTurn.playerId
    val viewerId = currentTurn?.playerId?.takeIf { viewerReady }
    val view = LastLightProjectionPolicy.viewFor(state, viewerId)
    val handoffPlayerName = currentTurn?.takeIf { !viewerReady }?.let { turn ->
        state.players.firstOrNull { it.id == turn.playerId }?.displayName
    }
    val canSendAction = session.enabled &&
        session.isForeground &&
        !privacyChanged &&
        state.public.disconnectedPlayers.isEmpty() &&
        (currentTurn == null || viewerReady)

    Column(modifier = modifier.fillMaxSize()) {
        if (session.snapshotWriteFailed) {
            SnapshotFailureBanner(onRetry = session.onRetrySnapshotWrite)
        }
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            LastLightSessionTable(
                sessionId = session.sessionId,
                view = view,
                isHost = true,
                canSendAction = canSendAction,
                pendingAction = null,
                privateContentVisible = session.isForeground && !privacyChanged,
                canAdvanceRound = state.phase == GamePhase.ROUND_ENDED,
                canReturnToLobby = state.phase == GamePhase.FINISHED,
                onPlay = { cardIds ->
                    val turn = currentTurn
                    if (
                        turn != null &&
                        canSendAction &&
                        visibilityStillCurrent() &&
                        view.availableActions.canPlay
                    ) {
                        readyTurn = null
                        session.onSetActiveViewer(null)
                        session.onAction(LastLightAction.PlayCards(turn.playerId, cardIds))
                    }
                },
                onChallenge = {
                    val turn = currentTurn
                    if (
                        turn != null &&
                        canSendAction &&
                        visibilityStillCurrent() &&
                        view.availableActions.canChallenge
                    ) {
                        readyTurn = null
                        session.onSetActiveViewer(null)
                        session.onAction(LastLightAction.Challenge(turn.playerId))
                    }
                },
                onNextRound = {
                    if (canSendAction && visibilityStillCurrent() && state.phase == GamePhase.ROUND_ENDED) {
                        readyTurn = null
                        session.onAction(LastLightAction.NextRound)
                    }
                },
                onReturnToLobby = {
                    if (canSendAction && visibilityStillCurrent() && state.phase == GamePhase.FINISHED) {
                        session.onLeave()
                    }
                },
                onRequestLeave = {
                    readyTurn = null
                    session.onSetActiveViewer(null)
                    session.onLeave()
                },
                privacyEpoch = session.privacyEpoch,
                isForeground = session.isForeground,
                canToggleAwake = visibilityStillCurrent,
                celebrateAnyWinner = true,
                cover = handoffPlayerName?.let { name ->
                    {
                        LastLightHandoffScreen(
                            playerName = name,
                            enabled = session.enabled && session.isForeground && !privacyChanged,
                            rejected = false,
                            onTakeDevice = {
                                val turn = currentTurn
                                if (
                                    turn != null &&
                                    session.enabled &&
                                    session.isForeground &&
                                    !privacyChanged &&
                                    visibilityStillCurrent()
                                ) {
                                    readyTurn = turn
                                    session.onSetActiveViewer(turn.playerId)
                                }
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SnapshotFailureBanner(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            )
            .padding(ParlorTheme.spacing.m),
    ) {
        Text(
            stringResource(Res.string.local_save_failed),
            style = ParlorTheme.typography.bodyMedium,
            color = ParlorTheme.colors.textPrimary,
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(Res.string.local_recovery_retry))
        }
    }
}
