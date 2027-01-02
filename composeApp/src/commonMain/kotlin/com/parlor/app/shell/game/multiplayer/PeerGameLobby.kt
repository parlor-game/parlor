package com.parlor.app.shell.game.multiplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.parlor.app.resources.Res
import com.parlor.app.resources.room_game_error
import com.parlor.app.resources.room_game_incompatible
import com.parlor.app.resources.room_game_joining
import com.parlor.app.resources.room_game_private_cover
import com.parlor.app.resources.room_game_recovery
import com.parlor.app.resources.room_game_recovery_body
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.core.result.Result
import com.parlor.designsystem.components.InPlaceBackOwner
import com.parlor.designsystem.components.ProvideInPlaceBackOwner
import com.parlor.designsystem.components.SessionExitConfirmation
import com.parlor.designsystem.components.SessionExitKind
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import com.parlor.networking.room.RoomInfo
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.transport.ApprovalWait
import com.parlor.networking.transport.HostedGameProtocol
import com.parlor.networking.transport.JoinConfig
import com.parlor.networking.transport.RoomTransport
import com.parlor.networking.transport.needsRecoveryGuidance
import com.parlor.session.multidevice.MultiplayerOpenMode
import com.parlor.session.multidevice.approvalFor
import com.parlor.session.multidevice.MultiplayerSessionRoute
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.session.multidevice.ProcessMultiplayerSessionOwner
import com.parlor.session.multidevice.ProcessMultiplayerState
import com.parlor.session.multidevice.RetainedValueResult
import com.parlor.session.multidevice.ValidatedSessionStart
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> PeerGameLobby(
    spec: MultiplayerGameSpec<S, A, E>, transport: RoomTransport, route: MultiplayerSessionRoute,
    onExit: () -> Unit, onSettings: (() -> Unit)?, backRequest: Long, modifier: Modifier,
    presentation: GameCatalogPresentation, actionsReady: Boolean,
) {
    val owner: ProcessMultiplayerSessionOwner = koinInject()
    val ownerState by owner.state.collectAsState()
    val approval by ownerState.approvalFor(route).collectAsState()
    val session = (ownerState as? ProcessMultiplayerState.Active)?.session?.takeIf { it.route == route }
    val ownerError = ownerState.peerRouteError(route)
    val scope = rememberCoroutineScope()
    val inPlaceBack = remember(route) { InPlaceBackOwner() }
    var attempt by remember(route) { mutableStateOf(0) }
    var error by remember(route) { mutableStateOf<NetError?>(null) }
    var busy by remember(route) { mutableStateOf(false) }
    var confirm by remember(route) { mutableStateOf(false) }
    var hasStarted by remember(route) { mutableStateOf(false) }
    var handledBack by remember(route) { mutableStateOf(backRequest) }
    val privateContentCovered = rememberPrivateContentCovered()
    val access by transport.localNetworkAccess.collectAsState()
    LaunchedEffect(transport, route, attempt) {
        error = null
        val protocol = HostedGameProtocol(spec.definition.id, spec.version)
        when (val result = owner.acquire(route, retryFailedOpen = attempt > 0) { mode ->
            transport.openPeerRoom(route, mode, protocol, owner.approvalReporter(route))
        }) {
            is Result.Success -> Unit
            is Result.Failure -> error = result.error
        }
    }
    val lookup by key(session) {
        produceState<RetainedValueResult<*>?>(null) {
            value = session?.getOrCreateCheckpoint(spec.kind("start")) { GamePeerStartCheckpoint(spec.kind("start")) }
        }
    }
    val checkpoint = (lookup as? RetainedValueResult.Ready<*>)?.value as? GamePeerStartCheckpoint
    LaunchedEffect(checkpoint, session) { if (checkpoint != null && session != null) checkpoint.start(spec, session, owner) }
    val start = key(checkpoint) { checkpoint?.state?.collectAsState()?.value ?: GameStartState.Waiting }
    val accepted = (start as? GameStartState.Started)?.value
    LaunchedEffect(accepted) { if (accepted != null) hasStarted = true }
    val leave: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                var exited = false
                try {
                    val failed = leavePeerRoute(owner, route)
                    if (failed == null) {
                        exited = true
                        onExit()
                    } else {
                        error = failed
                        confirm = false
                    }
                } finally {
                    if (!exited) busy = false
                }
            }
        }
    }
    val requestLeave: () -> Unit = { if (!busy) { if (hasStarted || accepted != null) confirm = true else leave() } }
    LaunchedEffect(backRequest) {
        if (backRequest != handledBack && backRequest > 0L) {
            handledBack = backRequest
            if (!privateContentCovered) {
                dispatchGameBack(backRequest, busy, confirm, { confirm = false }, inPlaceBack::handleBack, requestLeave)
            }
        }
    }
    val retry: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    val failed = preparePeerRetryOrError(owner, session, start)
                    if (failed == null) {
                        hasStarted = false
                        attempt++
                    } else {
                        error = failed
                    }
                } finally {
                    busy = false
                }
            }
        }
    }
    val statusActionsEnabled = !busy && actionsReady
    val problem = error ?: (start as? GameStartState.Failed)?.error ?: ownerError
    ProvideInPlaceBackOwner(inPlaceBack) {
        PeerGameLobbyBody(
            spec = spec,
            route = route,
            session = session,
            presentation = presentation,
            privateContentCovered = privateContentCovered,
            confirm = confirm,
            busy = busy,
            statusActionsEnabled = statusActionsEnabled,
            problem = problem,
            incompatibleCheckpoint = lookup != null && checkpoint == null,
            approval = approval,
            accepted = accepted,
            onDismissConfirm = { if (!busy) confirm = false },
            onLeave = leave,
            onRequestLeave = requestLeave,
            onRetry = retry,
            onSettings = onSettings.takeIf { access.needsRecoveryGuidance },
            modifier = modifier,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> PeerGameLobbyBody(
    spec: MultiplayerGameSpec<S, A, E>,
    route: MultiplayerSessionRoute,
    session: ProcessMultiplayerSession?,
    presentation: GameCatalogPresentation,
    privateContentCovered: Boolean,
    confirm: Boolean,
    busy: Boolean,
    statusActionsEnabled: Boolean,
    problem: NetError?,
    incompatibleCheckpoint: Boolean,
    approval: ApprovalWait?,
    accepted: ValidatedSessionStart?,
    onDismissConfirm: () -> Unit,
    onLeave: () -> Unit,
    onRequestLeave: () -> Unit,
    onRetry: () -> Unit,
    onSettings: (() -> Unit)?,
    modifier: Modifier,
) {
    when {
        privateContentCovered -> RoomGameStatus(
            stringResource(Res.string.room_game_private_cover),
            onRequestLeave,
            modifier,
            enabled = !busy,
        )
        confirm -> SessionExitConfirmation(SessionExitKind.Peer, onDismissConfirm, onLeave, busy, true, modifier)
        problem != null -> RoomGameStatus(
            stringResource(Res.string.room_game_error), onLeave, modifier,
            body = roomGameError(problem), onRetry = onRetry.takeIf { problem != NetError.RejoinExpired },
            enabled = statusActionsEnabled, onSettings = onSettings,
        )
        incompatibleCheckpoint -> RoomGameStatus(
            stringResource(Res.string.room_game_error), onLeave, modifier,
            body = stringResource(Res.string.room_game_incompatible), enabled = statusActionsEnabled,
        )
        session == null && route.resumeExistingSession -> RoomGameStatus(
            stringResource(Res.string.room_game_joining), onLeave, modifier, enabled = statusActionsEnabled,
        )
        session == null -> RoomOpeningStatus(
            presentation,
            if (approval != null) RoomOpeningPhase.Approval else RoomOpeningPhase.Discovering,
            onLeave, modifier, enabled = statusActionsEnabled, approval = approval,
        )
        accepted == null -> PeerPreStartRoomStatus(
            session = session,
            presentation = presentation,
            onLeave = onLeave,
            statusActionsEnabled = statusActionsEnabled,
            modifier = modifier,
        )
        else -> PeerGamePanel(spec, session, accepted, onRequestLeave, onLeave, busy, modifier)
    }
}

@Composable
private fun PeerPreStartRoomStatus(
    session: ProcessMultiplayerSession,
    presentation: GameCatalogPresentation,
    onLeave: () -> Unit,
    statusActionsEnabled: Boolean,
    modifier: Modifier,
) {
    val roomLifecycle by session.room.lifecycle.collectAsState()
    val roomInfo by session.room.info.collectAsState()
    if (isPreStartRecovering(roomInfo, roomLifecycle)) {
        RoomGameStatus(
            stringResource(Res.string.room_game_recovery),
            onLeave,
            modifier,
            body = stringResource(Res.string.room_game_recovery_body),
            enabled = statusActionsEnabled,
        )
    } else {
        RoomOpeningStatus(
            presentation,
            RoomOpeningPhase.Admitted,
            onLeave,
            modifier,
            hostName = roomInfo.hostDisplayName,
            enabled = statusActionsEnabled,
        )
    }
}

private fun isPreStartRecovering(
    roomInfo: RoomInfo,
    roomLifecycle: RoomLifecycleState,
): Boolean = roomInfo.status == RoomInfo.Status.Lost ||
    roomLifecycle is RoomLifecycleState.Resuming ||
    roomLifecycle is RoomLifecycleState.Suspended

private suspend fun RoomTransport.openPeerRoom(
    route: MultiplayerSessionRoute,
    mode: MultiplayerOpenMode,
    protocol: HostedGameProtocol,
    onApprovalPending: ((ApprovalWait) -> Unit)?,
): Result<LocalRoom, NetError> = when (mode) {
    MultiplayerOpenMode.Join -> join(JoinConfig(
        code = checkNotNull(route.roomCode),
        displayName = route.displayName,
        expectedGameProtocol = protocol,
        discoveredRoom = route.discoveredRoom,
        invitation = route.invitation,
        onApprovalPending = onApprovalPending,
    ))
    MultiplayerOpenMode.Resume -> route.resumeSelection?.let { resumeLastSession(protocol, it) }
        ?: resumeLastSession(protocol)
    MultiplayerOpenMode.Host -> error("Peer route cannot host")
}

private fun ProcessMultiplayerState.peerRouteError(route: MultiplayerSessionRoute): NetError? = when (this) {
    is ProcessMultiplayerState.Failed -> takeIf { it.route == route }?.error
    is ProcessMultiplayerState.Retryable -> takeIf { it.route == route }?.lastError
    else -> null
}

private suspend fun leavePeerRoute(
    owner: ProcessMultiplayerSessionOwner,
    route: MultiplayerSessionRoute,
): NetError? = (owner.leaveRoute(route, SessionEndReason.Cancelled) as? Result.Failure)?.error

private suspend fun preparePeerRetryOrError(
    owner: ProcessMultiplayerSessionOwner,
    session: ProcessMultiplayerSession?,
    start: GameStartState,
): NetError? {
    val failed = (start as? GameStartState.Failed)?.error ?: return null
    val activeSession = session ?: return null
    return (owner.preparePeerRetry(activeSession, failed) as? Result.Failure)?.error
}
