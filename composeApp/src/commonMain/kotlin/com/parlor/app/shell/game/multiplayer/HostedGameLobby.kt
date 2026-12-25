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
import com.parlor.app.resources.room_game_error_body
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
import com.parlor.networking.room.NetError
import com.parlor.networking.room.RoomMember
import com.parlor.networking.security.SecureIds
import com.parlor.networking.transport.HostConfig
import com.parlor.networking.transport.HostedGameProtocol
import com.parlor.networking.transport.RoomTransport
import com.parlor.networking.transport.needsRecoveryGuidance
import com.parlor.sdk.multiplayer.GameLobbySelection
import com.parlor.session.multidevice.MultiplayerOpenMode
import com.parlor.session.multidevice.MultiplayerSessionRoute
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.session.multidevice.ProcessMultiplayerSessionOwner
import com.parlor.session.multidevice.ProcessMultiplayerState
import com.parlor.session.multidevice.RetainedValueResult
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private data class HostedLobbyUiModel(
    val session: ProcessMultiplayerSession?,
    val setupLookup: RetainedValueResult<*>?,
    val setup: GameHostSetupCheckpoint?,
    val frozen: List<RoomMember>?,
    val confirm: Boolean,
    val problem: NetError?,
    val name: String,
    val busy: Boolean,
    val actionsReady: Boolean,
    val settings: SettingsStore,
    val presentation: GameCatalogPresentation,
)

private data class HostedLobbyCallbacks(
    val onDismissConfirm: () -> Unit,
    val onLeave: () -> Unit,
    val onRequestLeave: () -> Unit,
    val onRetry: () -> Unit,
    val onSettings: (() -> Unit)?,
)

@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> HostedGameLobby(
    spec: MultiplayerGameSpec<S, A, E>,
    transport: RoomTransport,
    name: String,
    onExit: () -> Unit,
    onSettings: (() -> Unit)?,
    backRequest: Long,
    modifier: Modifier,
    presentation: GameCatalogPresentation,
    actionsReady: Boolean,
    initialSelection: GameLobbySelection = GameLobbySelection(spec.defaultCaseId, spec.modeId),
) {
    val owner: ProcessMultiplayerSessionOwner = koinInject()
    val settings: SettingsStore = koinInject()
    val route = remember(spec.definition.id, name, initialSelection, spec.hasPreLobbySetup) {
        hostSessionRoute(spec, name, initialSelection)
    }
    val ownerState by owner.state.collectAsState()
    val session = (ownerState as? ProcessMultiplayerState.Active)?.session?.takeIf { it.route == route }
    val ownerError = (ownerState as? ProcessMultiplayerState.Failed)?.takeIf { it.route == route }?.error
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
        val result = owner.acquire(route, hostSeed = SecureIds.randomLong(), retryFailedOpen = attempt > 0) { mode ->
            check(mode == MultiplayerOpenMode.Host)
            transport.host(
                HostConfig(
                    hostDisplayName = name,
                    maxRemotePlayers = spec.supportedPlayerCounts.last - 1,
                    gameProtocol = HostedGameProtocol(spec.definition.id, spec.version),
                ),
            )
        }
        if (result is Result.Failure) error = result.error
    }
    val setupLookup by key(session) {
        produceState<RetainedValueResult<*>?>(null) {
            value = session?.getOrCreateCheckpoint(spec.kind("setup")) {
                GameHostSetupCheckpoint(spec.kind("setup"), initialSelection.settingsToken, initialSelection.modeId)
            }
        }
    }
    val setup = (setupLookup as? RetainedValueResult.Ready<*>)?.value as? GameHostSetupCheckpoint
    val frozen = key(session) { session?.frozenRoster?.collectAsState()?.value }
    LaunchedEffect(frozen) { if (frozen != null) hasStarted = true }
    val leave: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                val reason = if (hasStarted) SessionEndReason.HostLeft else SessionEndReason.Cancelled
                when (val result = owner.leaveRoute(route, reason)) {
                    is Result.Success -> onExit()
                    is Result.Failure -> { error = result.error; confirm = false; busy = false }
                }
            }
        }
    }
    val requestLeave: () -> Unit = { if (!busy) { if (hasStarted || frozen != null) confirm = true else leave() } }
    LaunchedEffect(backRequest) {
        dispatchGameBack(backRequest, busy, confirm, { confirm = false }, inPlaceBack::handleBack, requestLeave)
    }
    val retry: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                val result = session?.let { owner.prepareHostRetry(it, SessionEndReason.Cancelled) } ?: Result.Success(Unit)
                when (result) {
                    is Result.Success -> { hasStarted = false; attempt++ }
                    is Result.Failure -> error = result.error
                }
                busy = false
            }
        }
    }
    val model = HostedLobbyUiModel(
        session = session,
        setupLookup = setupLookup,
        setup = setup,
        frozen = frozen,
        confirm = confirm,
        problem = error ?: ownerError,
        name = name,
        busy = busy,
        actionsReady = actionsReady,
        settings = settings,
        presentation = presentation,
    )
    val callbacks = HostedLobbyCallbacks(
        onDismissConfirm = { if (!busy) confirm = false },
        onLeave = leave,
        onRequestLeave = requestLeave,
        onRetry = retry,
        onSettings = onSettings.takeIf { access.needsRecoveryGuidance },
    )
    ProvideInPlaceBackOwner(inPlaceBack) {
        HostedGameLobbyBody(spec, model, callbacks, modifier)
    }
}

private fun <S : GameState, A : GameAction, E : GameEvent> hostSessionRoute(
    spec: MultiplayerGameSpec<S, A, E>,
    name: String,
    initialSelection: GameLobbySelection,
): MultiplayerSessionRoute = if (spec.hasPreLobbySetup) {
    MultiplayerSessionRoute.host(
        gameId = spec.definition.id,
        displayName = name,
        contentId = initialSelection.settingsToken.raw,
        modeId = initialSelection.modeId.raw,
    )
} else {
    MultiplayerSessionRoute.host(spec.definition.id, name)
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> HostedGameLobbyBody(
    spec: MultiplayerGameSpec<S, A, E>,
    model: HostedLobbyUiModel,
    callbacks: HostedLobbyCallbacks,
    modifier: Modifier,
) {
    when {
        model.confirm -> SessionExitConfirmation(
            SessionExitKind.Host, callbacks.onDismissConfirm, callbacks.onLeave, model.busy, true, modifier,
        )
        model.problem != null -> RoomGameStatus(
            stringResource(Res.string.room_game_error), callbacks.onLeave, modifier,
            body = roomGameError(model.problem), onRetry = callbacks.onRetry,
            enabled = !model.busy && model.actionsReady, onSettings = callbacks.onSettings,
        )
        model.setupLookup != null && model.setup == null -> RoomGameStatus(
            stringResource(Res.string.room_game_error), callbacks.onLeave, modifier,
            body = stringResource(Res.string.room_game_error_body), onNewRoom = callbacks.onRetry,
            enabled = !model.busy && model.actionsReady,
        )
        model.session == null || model.setup == null -> RoomOpeningStatus(
            model.presentation, RoomOpeningPhase.Opening, callbacks.onLeave, modifier,
            hostName = model.name, enabled = !model.busy && model.actionsReady,
        )
        model.frozen == null -> HostRoomControls(
            spec, model.session.room, model.setup, { model.setup.freeze(model.session) }, callbacks.onRequestLeave,
            model.busy || !model.actionsReady, modifier, presentation = model.presentation, settings = model.settings,
        )
        else -> HostedGamePanel(
            spec = spec,
            session = model.session,
            roster = model.frozen,
            caseId = model.setup.state.value.caseId,
            onLeave = callbacks.onRequestLeave,
            onNewRoom = callbacks.onRetry,
            busy = model.busy,
            modifier = modifier,
            onFinalLeave = callbacks.onLeave,
            modeId = model.setup.state.value.modeId,
        )
    }
}
