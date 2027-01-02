package com.parlor.app.shell.game.multiplayer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.lifecycle.AppVisibility
import com.parlor.app.resources.Res
import com.parlor.app.resources.room_game_action_failed
import com.parlor.app.resources.room_game_action_recovery
import com.parlor.app.resources.room_game_continue_without
import com.parlor.app.resources.room_game_continue_without_description
import com.parlor.app.resources.room_game_continue_without_dialog_body
import com.parlor.app.resources.room_game_continue_without_dialog_cancel
import com.parlor.app.resources.room_game_continue_without_dialog_confirm
import com.parlor.app.resources.room_game_continue_without_dialog_confirm_description
import com.parlor.app.resources.room_game_continue_without_dialog_title
import com.parlor.app.resources.room_game_ended
import com.parlor.app.resources.room_game_ended_body
import com.parlor.app.resources.room_game_error
import com.parlor.app.resources.room_game_host_recovery
import com.parlor.app.resources.room_game_leave_session
import com.parlor.app.resources.room_game_leave_session_description
import com.parlor.app.resources.room_game_loading
import com.parlor.app.resources.room_game_peer_away_body
import com.parlor.app.resources.room_game_peer_away_title
import com.parlor.app.resources.room_game_private_cover
import com.parlor.app.resources.room_game_recovery
import com.parlor.app.resources.room_game_recovery_body
import com.parlor.app.resources.room_game_starting
import com.parlor.app.resources.room_game_wait_player
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.time.Clock
import com.parlor.designsystem.components.ContinueWithoutDialog
import com.parlor.designsystem.components.HostDisconnectedOverlay
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorToastSeverity
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.networking.protocol.CommandStatus
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.room.RoomMember
import com.parlor.networking.security.SecureIds
import com.parlor.sdk.multiplayer.DisconnectPresentationMode
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.HostViewMode
import com.parlor.session.multidevice.HostStartGateState
import com.parlor.session.multidevice.PeerCommandDelivery
import com.parlor.session.multidevice.PeerCommandProgress
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.session.multidevice.RetainedValueResult
import com.parlor.session.multidevice.ValidatedSessionStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> HostedGamePanel(
    spec: MultiplayerGameSpec<S, A, E>,
    session: ProcessMultiplayerSession,
    roster: List<RoomMember>,
    caseId: CaseId,
    onLeave: () -> Unit,
    onNewRoom: () -> Unit,
    busy: Boolean,
    modifier: Modifier,
    onFinalLeave: () -> Unit = onLeave,
    onStarted: suspend () -> Unit = {},
    onCompleted: (() -> Unit)? = null,
    modeId: ModeId = spec.modeId,
    isPartyMatch: Boolean = false,
) {
    val clock: Clock = koinInject()
    val lookup by key(session) {
        produceState<RetainedValueResult<*>?>(null) {
            if (session.runtime.value != null) {
                value = session.getOrCreateRuntime(spec.kind("host")) { error("Runtime already installed") }
                return@produceState
            }
            value = try {
                val info = session.room.info.value
                val players = listOf(Player(info.hostPlayerId, info.hostDisplayName, 0)) +
                    roster.mapIndexed { index, member -> Player(member.playerId, member.displayName, index + 1) }
                require(spec.validRoster(players) && spec.acceptsSettings(caseId.raw, players.size))
                val matchId = session.room.matchProtocol?.sessionId ?: SessionId(SecureIds.id128())
                val config = SessionConfig(matchId, caseId, modeId, players, checkNotNull(session.hostSeed))
                val initialState = spec.initialHostState(config)
                session.getOrCreateRuntime(spec.kind("host")) { scope ->
                    HostedGameRuntime(spec, clock, config, initialState, session.room, scope)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                RetainedValueResult.CreationFailed(NetError.TransportFailure("session start failed"))
            }
        }
    }
    val runtime = hostRuntime(lookup, spec)
    if (runtime == null) {
        RoomGameStatus(
            stringResource(if (lookup == null) Res.string.room_game_starting else Res.string.room_game_error),
            if (lookup == null) onLeave else onFinalLeave,
            modifier,
            onNewRoom = onNewRoom.takeIf { lookup != null },
            enabled = !busy,
        )
        return
    }
    val gate by runtime.startGate.collectAsState()
    LaunchedEffect(runtime, gate) { if (gate == HostStartGateState.Started) onStarted() }
    val terminal by runtime.bridge.terminalReason.collectAsState()
    val continueInFlight by runtime.bridge.continueWithoutInFlight.collectAsState()
    val stateFlow = remember(runtime.session, session.room.selfPlayerId, spec.hostViewMode) {
        if (spec.hostViewMode == HostViewMode.HostProjection) {
            requireNotNull(runtime.session.hostState)
        } else {
            runtime.session.privateStateFor(session.room.selfPlayerId)
        }
    }
    val state: S = stateFlow.collectAsState().value.state
    val continueWithout: ((PlayerId) -> Unit)? = remember(spec.disconnectedSeatPolicy, runtime.bridge) {
        if (spec.disconnectedSeatPolicy is DisconnectedSeatPolicy.ContinueWithout) {
            runtime.bridge::requestContinueWithout
        } else {
            null
        }
    }
    when {
        terminal != null || spec.isAborted(state) -> RoomGameStatus(
            stringResource(Res.string.room_game_ended),
            onFinalLeave,
            modifier,
            body = stringResource(Res.string.room_game_ended_body),
            onNewRoom = onNewRoom,
            enabled = !busy,
        )
        gate is HostStartGateState.Failed -> RoomGameStatus(
            stringResource(Res.string.room_game_error),
            onFinalLeave,
            modifier,
            body = roomGameError((gate as HostStartGateState.Failed).error),
            onNewRoom = onNewRoom,
            enabled = !busy,
        )
        gate != HostStartGateState.Started -> RoomGameStatus(
            stringResource(Res.string.room_game_starting),
            onLeave,
            modifier,
            enabled = !busy,
        )
        else -> {
            val leave = onCompleted?.takeIf { spec.isCompleted(state) } ?: onLeave
            GameTableSurface(
                spec = spec,
                state = state,
                isHost = true,
                room = session.room,
                actions = runtime.actions,
                recovery = runtime.bridge.recoveryEpoch,
                onLeave = leave,
                busy = busy,
                modifier = modifier,
                sessionId = runtime.bridge.protocol.sessionId.raw,
                isConnected = true,
                onPartyRematch = onCompleted,
                isPartyMatch = isPartyMatch || onCompleted != null,
                onContinueWithout = continueWithout,
                continueInFlight = continueInFlight,
            )
        }
    }
}

@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> PeerGamePanel(
    spec: MultiplayerGameSpec<S, A, E>,
    session: ProcessMultiplayerSession,
    start: ValidatedSessionStart,
    onLeave: () -> Unit,
    onFinalLeave: () -> Unit,
    busy: Boolean,
    modifier: Modifier,
    isPartyMatch: Boolean = false,
) {
    val lookup by key(session) {
        produceState<RetainedValueResult<*>?>(null) {
            if (session.runtime.value != null) {
                value = session.getOrCreateRuntime(spec.kind("peer")) { error("Runtime already installed") }
                return@produceState
            }
            value = try {
                val gameOffer = checkNotNull(start.offer.toGameStartOffer(session.room))
                val placeholder = spec.peerPlaceholderState(gameOffer)
                session.getOrCreateRuntime(spec.kind("peer")) { scope ->
                    PeerGameRuntime(spec, start.offer, start.protocol, placeholder, session.room, scope)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                RetainedValueResult.CreationFailed(NetError.TransportFailure("peer start failed"))
            }
        }
    }
    val runtime = peerRuntime(lookup, spec)
    if (runtime == null) {
        RoomGameStatus(
            stringResource(if (lookup == null) Res.string.room_game_loading else Res.string.room_game_error),
            onLeave,
            modifier,
            enabled = !busy,
        )
        return
    }
    val bridge = runtime.bridge
    GameCommandOutcomeEffect(bridge)
    val terminal by bridge.terminalReason.collectAsState()
    val terminalError by bridge.terminalError.collectAsState()
    val hasSnapshot by bridge.hasAuthoritativeSnapshot.collectAsState()
    val snapshotError by bridge.initialSnapshotError.collectAsState()
    val connection by bridge.connectionState.collectAsState()
    val privateStateFlow = remember(runtime.session, session.room.selfPlayerId) {
        runtime.session.privateStateFor(session.room.selfPlayerId)
    }
    val own by privateStateFlow.collectAsState()
    when {
        terminal != null || terminalError != null || spec.isAborted(own.state) -> RoomGameStatus(
            stringResource(Res.string.room_game_ended),
            onFinalLeave,
            modifier,
            body = stringResource(Res.string.room_game_ended_body),
            enabled = !busy,
        )
        !hasSnapshot -> RoomGameStatus(
            stringResource(if (snapshotError == null) Res.string.room_game_loading else Res.string.room_game_error),
            onLeave,
            modifier,
            enabled = !busy,
        )
        connection.hostLost || connection.selfOffline -> RoomGameStatus(
            title = if (connection.hostLost) {
                val roomInfo by session.room.info.collectAsState()
                stringResource(
                    Res.string.room_game_host_recovery,
                    roomInfo.hostDisplayName.asBidiArgument(),
                )
            } else {
                stringResource(Res.string.room_game_recovery)
            },
            onLeave = onLeave,
            modifier = modifier,
            body = stringResource(Res.string.room_game_recovery_body),
            enabled = !busy,
        )
        else -> GameTableSurface(
            spec = spec,
            state = own.state,
            isHost = false,
            room = session.room,
            actions = runtime.actions,
            recovery = bridge.recoveryEpoch,
            onLeave = onLeave,
            busy = busy,
            modifier = modifier,
            sessionId = bridge.protocol.sessionId.raw,
            isConnected = !connection.hostLost && !connection.selfOffline,
            isPartyMatch = isPartyMatch,
            commandProgress = bridge.commandProgress,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> GameTableSurface(
    spec: MultiplayerGameSpec<S, A, E>,
    state: S,
    isHost: Boolean,
    room: LocalRoom,
    actions: GameActionSubmission<A>,
    recovery: StateFlow<Long>,
    onLeave: () -> Unit,
    busy: Boolean,
    modifier: Modifier,
    sessionId: String = "",
    isConnected: Boolean = true,
    onPartyRematch: (() -> Unit)? = null,
    isPartyMatch: Boolean = onPartyRematch != null,
    onContinueWithout: ((PlayerId) -> Unit)? = null,
    continueInFlight: Set<PlayerId> = emptySet(),
    commandProgress: StateFlow<PeerCommandProgress>? = null,
) {
    val lifecycle: AppLifecycleCoordinator = koinInject()
    val visibility by lifecycle.visibility.collectAsState()
    val roomLifecycle by room.lifecycle.collectAsState()
    val foregroundReady by room.foregroundReady.collectAsState()
    val recoveryEpoch by recovery.collectAsState()
    val active = remember(room, actions) { MutableStateFlow(true) }
    DisposableEffect(active) { onDispose { active.value = false } }
    GameActionFailureEffect(actions)
    val surfaceState = remember(spec, state, isHost, roomLifecycle, foregroundReady, onContinueWithout != null) {
        evaluateTableSurfaceState(
            spec = spec,
            state = state,
            isHost = isHost,
            roomLifecycle = roomLifecycle,
            foregroundReady = foregroundReady,
            hasContinueHandler = onContinueWithout != null,
        )
    }
    when {
        visibility.privateContentCovered -> RoomGameStatus(
            stringResource(Res.string.room_game_private_cover),
            onLeave,
            modifier,
            enabled = !busy,
        )
        surfaceState.canOfferContinueWithout -> HostDisconnectRecoverySurface(
            missing = checkNotNull(surfaceState.missing),
            busy = busy || checkNotNull(surfaceState.missing).id in continueInFlight,
            onContinueWithout = checkNotNull(onContinueWithout),
            onLeave = onLeave,
            modifier = modifier,
        )
        !surfaceState.ready -> RoomGameStatus(
            title = if (surfaceState.missing != null) {
                stringResource(Res.string.room_game_wait_player, surfaceState.missing.displayName.asBidiArgument())
            } else {
                stringResource(Res.string.room_game_recovery)
            },
            onLeave = onLeave,
            modifier = modifier,
            body = stringResource(Res.string.room_game_recovery_body),
            enabled = !busy,
        )
        else -> GameTableActiveContent(
            spec = spec,
            state = state,
            isHost = isHost,
            room = room,
            lifecycle = lifecycle,
            active = active,
            composedPrivacyEpoch = visibility.privacyEpoch,
            recovery = recovery,
            composedRecoveryEpoch = recoveryEpoch,
            actions = actions,
            commandProgress = commandProgress,
            onLeave = onLeave,
            busy = busy,
            isForeground = visibility.appVisibility != AppVisibility.Background,
            isConnected = isConnected && surfaceState.ready,
            sessionId = sessionId,
            onPartyRematch = onPartyRematch,
            isPartyMatch = isPartyMatch || onPartyRematch != null,
            modifier = modifier,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> GameTableActiveContent(
    spec: MultiplayerGameSpec<S, A, E>,
    state: S,
    isHost: Boolean,
    room: LocalRoom,
    lifecycle: AppLifecycleCoordinator,
    active: MutableStateFlow<Boolean>,
    composedPrivacyEpoch: Long,
    recovery: StateFlow<Long>,
    composedRecoveryEpoch: Long,
    actions: GameActionSubmission<A>,
    commandProgress: StateFlow<PeerCommandProgress>?,
    onLeave: () -> Unit,
    busy: Boolean,
    isForeground: Boolean,
    isConnected: Boolean,
    sessionId: String,
    onPartyRematch: (() -> Unit)?,
    isPartyMatch: Boolean,
    modifier: Modifier,
) {
    val pending by actions.pending.collectAsState()
    val commandBusy = if (commandProgress != null) {
        val busyFlow = remember(commandProgress) {
            commandProgress.map { it !is PeerCommandProgress.Idle }.distinctUntilChanged()
        }
        busyFlow.collectAsState(initial = commandProgress.value !is PeerCommandProgress.Idle).value
    } else {
        false
    }
    val actionEnabled = !busy && !pending && !commandBusy
    val latestState by rememberUpdatedState(state)
    val latestActionEnabled by rememberUpdatedState(actionEnabled)
    val latestPrivacyEpoch by rememberUpdatedState(composedPrivacyEpoch)
    val latestRecoveryEpoch by rememberUpdatedState(composedRecoveryEpoch)
    val latestOnPartyRematch by rememberUpdatedState(onPartyRematch)
    val stillAllowed = remember(lifecycle, active, recovery, room) {
        {
            isTableActionStillAllowed(
                lifecycle = lifecycle,
                active = active,
                composedPrivacyEpoch = latestPrivacyEpoch,
                recovery = recovery,
                composedRecoveryEpoch = latestRecoveryEpoch,
                room = room,
            )
        }
    }
    val onAction: (A) -> Unit = remember(spec, isHost, actions, stillAllowed) {
        { action ->
            dispatchTableAction(
                spec = spec,
                state = latestState,
                action = action,
                isHost = isHost,
                actionEnabled = latestActionEnabled,
                stillAllowed = stillAllowed,
                actions = actions,
                onPartyRematch = latestOnPartyRematch,
            )
        }
    }
    spec.Table(
        state = state,
        self = room.selfPlayerId,
        isHost = isHost,
        enabled = actionEnabled,
        privacyEpoch = combinedGamePrivacyEpoch(composedPrivacyEpoch, composedRecoveryEpoch),
        onAction = onAction,
        onLeave = onLeave,
        modifier = modifier,
        isForeground = isForeground,
        isConnected = isConnected,
        sessionId = sessionId,
        isPartyMatch = isPartyMatch,
    )
}

@Composable
private fun <A : GameAction> GameActionFailureEffect(actions: GameActionSubmission<A>) {
    val toast = LocalParlorToastState.current
    val failedCopy = stringResource(Res.string.room_game_action_failed)
    LaunchedEffect(actions, failedCopy) {
        actions.failure.collect { failure ->
            if (failure != null) {
                toast.show(failedCopy, ParlorToastSeverity.Warning)
                actions.acknowledgeFailure(failure)
            }
        }
    }
}

private data class TableSurfaceState(
    val missing: Player?,
    val ready: Boolean,
    val canOfferContinueWithout: Boolean,
)

private fun <S : GameState, A : GameAction, E : GameEvent> evaluateTableSurfaceState(
    spec: MultiplayerGameSpec<S, A, E>,
    state: S,
    isHost: Boolean,
    roomLifecycle: RoomLifecycleState,
    foregroundReady: Boolean,
    hasContinueHandler: Boolean,
): TableSurfaceState {
    val disconnectedIds = spec.disconnected(state)
    val disconnectedPlayers = state.players.filter { it.id in disconnectedIds }
    val eligibleMissing = if (spec.disconnectedSeatPolicy is DisconnectedSeatPolicy.ContinueWithout) {
        disconnectedPlayers.firstOrNull { player ->
            spec.disconnectedSeatPolicy.canContinue(state, player.id)
        }
    } else {
        null
    }
    val missing = eligibleMissing ?: disconnectedPlayers.firstOrNull()
    val roomActive = roomLifecycle == RoomLifecycleState.Active && foregroundReady
    val roomRecoveringOrActive =
        (roomLifecycle == RoomLifecycleState.Active || roomLifecycle is RoomLifecycleState.Resuming) &&
            foregroundReady
    val overlayEnabled = isHost &&
        spec.disconnectPresentationMode == DisconnectPresentationMode.OverlayWithContinueWithout &&
        hasContinueHandler
    val canOfferContinueWithout =
        overlayEnabled && roomRecoveringOrActive && eligibleMissing != null && !spec.isCompleted(state)
    return TableSurfaceState(
        missing = missing,
        ready = roomActive && missing == null,
        canOfferContinueWithout = canOfferContinueWithout,
    )
}

private fun isTableActionStillAllowed(
    lifecycle: AppLifecycleCoordinator,
    active: MutableStateFlow<Boolean>,
    composedPrivacyEpoch: Long,
    recovery: StateFlow<Long>,
    composedRecoveryEpoch: Long,
    room: LocalRoom,
): Boolean {
    val current = lifecycle.visibility.value
    val privacyCurrent = active.value &&
        !current.privateContentCovered &&
        current.privacyEpoch == composedPrivacyEpoch
    val roomCurrent = recovery.value == composedRecoveryEpoch &&
        room.lifecycle.value == RoomLifecycleState.Active &&
        room.foregroundReady.value
    return privacyCurrent && roomCurrent
}

private fun <S : GameState, A : GameAction, E : GameEvent> dispatchTableAction(
    spec: MultiplayerGameSpec<S, A, E>,
    state: S,
    action: A,
    isHost: Boolean,
    actionEnabled: Boolean,
    stillAllowed: () -> Boolean,
    actions: GameActionSubmission<A>,
    onPartyRematch: (() -> Unit)?,
) {
    if (isHost && onPartyRematch != null && spec.isRematch(action)) {
        if (actionEnabled && spec.isCompleted(state) && stillAllowed()) {
            onPartyRematch()
        }
    } else {
        actions.trySubmit(action, actionEnabled, stillAllowed)
    }
}

@Composable
private fun HostDisconnectRecoverySurface(
    missing: Player,
    busy: Boolean,
    onContinueWithout: (PlayerId) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier,
) {
    var confirmFor by remember(missing.id) { mutableStateOf(false) }
    InPlaceBackHandler(enabled = confirmFor) {
        if (!busy) confirmFor = false
    }
    val playerName = missing.displayName.asBidiArgument()
    if (confirmFor) {
        ContinueWithoutDialog(
            title = stringResource(Res.string.room_game_continue_without_dialog_title, playerName),
            body = stringResource(Res.string.room_game_continue_without_dialog_body, playerName),
            cancelLabel = stringResource(Res.string.room_game_continue_without_dialog_cancel),
            confirmLabel = stringResource(Res.string.room_game_continue_without_dialog_confirm, playerName),
            confirmContentDescription = stringResource(
                Res.string.room_game_continue_without_dialog_confirm_description,
                playerName,
            ),
            onCancel = { if (!busy) confirmFor = false },
            onConfirm = {
                if (!busy) {
                    confirmFor = false
                    onContinueWithout(missing.id)
                }
            },
            modifier = modifier.fillMaxSize(),
        )
    } else {
        HostDisconnectedOverlay(
            title = stringResource(Res.string.room_game_peer_away_title),
            body = stringResource(Res.string.room_game_peer_away_body, playerName),
            continueLabel = stringResource(Res.string.room_game_continue_without, playerName),
            continueContentDescription = stringResource(
                Res.string.room_game_continue_without_description,
                playerName,
            ),
            leaveLabel = stringResource(Res.string.room_game_leave_session),
            leaveContentDescription = stringResource(Res.string.room_game_leave_session_description),
            onContinue = { if (!busy) confirmFor = true },
            onLeave = { if (!busy) onLeave() },
            modifier = modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> GameCommandOutcomeEffect(
    bridge: PeerGameBridge<S, A, E>,
) {
    val toast = LocalParlorToastState.current
    val rejected = stringResource(Res.string.room_game_action_failed)
    val recovering = stringResource(Res.string.room_game_action_recovery)
    LaunchedEffect(bridge, rejected, recovering) {
        bridge.commandProgress.collect { progress ->
            if (progress is PeerCommandProgress.Awaiting && progress.delivery == PeerCommandDelivery.RecoveryTimedOut) {
                toast.show(recovering, ParlorToastSeverity.Warning)
            }
            val resolved = progress as? PeerCommandProgress.Resolved ?: return@collect
            if (resolved.outcome.status != CommandStatus.Applied) toast.show(rejected, ParlorToastSeverity.Warning)
            bridge.acknowledgeCommandOutcome(resolved.outcome.commandId)
        }
    }
}

// The retained key binds game ID, role and codec version; the registry forbids duplicate IDs.
// Verify that key before the single erasure cast at the process-owned runtime boundary.
@Suppress("UNCHECKED_CAST")
private fun <S : GameState, A : GameAction, E : GameEvent> hostRuntime(
    lookup: RetainedValueResult<*>?,
    spec: MultiplayerGameSpec<S, A, E>,
): HostedGameRuntime<S, A, E>? =
    ((lookup as? RetainedValueResult.Ready<*>)?.value as? HostedGameRuntime<*, *, *>)
        ?.takeIf { it.runtimeKind == spec.kind("host") } as? HostedGameRuntime<S, A, E>

@Suppress("UNCHECKED_CAST") // Same validated retained-key boundary as hostRuntime.
private fun <S : GameState, A : GameAction, E : GameEvent> peerRuntime(
    lookup: RetainedValueResult<*>?,
    spec: MultiplayerGameSpec<S, A, E>,
): PeerGameRuntime<S, A, E>? =
    ((lookup as? RetainedValueResult.Ready<*>)?.value as? PeerGameRuntime<*, *, *>)
        ?.takeIf { it.runtimeKind == spec.kind("peer") } as? PeerGameRuntime<S, A, E>
