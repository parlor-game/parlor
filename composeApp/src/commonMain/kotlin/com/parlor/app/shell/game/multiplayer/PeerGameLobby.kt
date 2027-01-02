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
                when (val result = owner.leaveRoute(route, SessionEndReason.Cancelled)) {
                    is Result.Success -> onExit()
                    is Result.Failure -> { error = result.error; confirm = false; busy = false }
                }
            }
        }
    }
    val requestLeave: () -> Unit = { if (!busy) { if (hasStarted || accepted != null) confirm = true else leave() } }
    LaunchedEffect(backRequest) {
        dispatchGameBack(backRequest, busy, confirm, { confirm = false }, inPlaceBack::handleBack, requestLeave)
    }
    val retry: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                val failed = (start as? GameStartState.Failed)?.error
                val result = if (session != null && failed != null) owner.preparePeerRetry(session, failed) else Result.Success(Unit)
                when (result) {
                    is Result.Success -> { hasStarted = false; attempt++ }
                    is Result.Failure -> error = result.error
                }
                busy = false
            }
        }
    }
    val statusActionsEnabled = !busy && actionsReady
    val problem = error ?: (start as? GameStartState.Failed)?.error ?: ownerError
    val roomLifecycle = key(session) { session?.room?.lifecycle?.collectAsState()?.value }
    val roomInfo = key(session) { session?.room?.info?.collectAsState()?.value }
    ProvideInPlaceBackOwner(inPlaceBack) {
        PeerGameLobbyBody(
            spec = spec,
            route = route,
            session = session,
            presentation = presentation,
            confirm = confirm,
            busy = busy,
            statusActionsEnabled = statusActionsEnabled,
            problem = problem,
            incompatibleCheckpoint = lookup != null && checkpoint == null,
            approval = approval,
            preStartRecovering = isPreStartRecovering(accepted, roomInfo, roomLifecycle),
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
    confirm: Boolean,
    busy: Boolean,
    statusActionsEnabled: Boolean,
    problem: NetError?,
    incompatibleCheckpoint: Boolean,
    approval: ApprovalWait?,
    preStartRecovering: Boolean,
    accepted: ValidatedSessionStart?,
    onDismissConfirm: () -> Unit,
    onLeave: () -> Unit,
    onRequestLeave: () -> Unit,
    onRetry: () -> Unit,
    onSettings: (() -> Unit)?,
    modifier: Modifier,
) {
    when {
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
        preStartRecovering -> RoomGameStatus(
            stringResource(Res.string.room_game_recovery), onLeave, modifier,
            body = stringResource(Res.string.room_game_recovery_body), enabled = statusActionsEnabled,
        )
        accepted == null -> RoomOpeningStatus(
            presentation, RoomOpeningPhase.Admitted, onLeave, modifier,
            hostName = session.room.info.value.hostDisplayName, enabled = statusActionsEnabled,
        )
        else -> PeerGamePanel(spec, session, accepted, onRequestLeave, onLeave, busy, modifier)
    }
}

private fun isPreStartRecovering(
    accepted: ValidatedSessionStart?,
    roomInfo: RoomInfo?,
    roomLifecycle: RoomLifecycleState?,
): Boolean = accepted == null && (
    roomInfo?.status == RoomInfo.Status.Lost ||
        roomLifecycle is RoomLifecycleState.Resuming ||
        roomLifecycle is RoomLifecycleState.Suspended
    )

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
