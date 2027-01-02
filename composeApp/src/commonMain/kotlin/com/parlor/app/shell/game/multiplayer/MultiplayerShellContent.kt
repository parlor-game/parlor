package com.parlor.app.shell.game.multiplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalViewConfiguration
import com.parlor.app.permissions.P2pPermissionGate
import com.parlor.app.permissions.rememberP2pPermissionGate
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.app.shell.game.GameShellBackRequest
import com.parlor.app.shell.game.GameShellCapabilities
import com.parlor.app.shell.game.GameShellLaunch
import com.parlor.app.shell.game.InvalidGameRouteFallback
import com.parlor.app.shell.game.P2pPermissionRoute
import com.parlor.app.shell.game.joinInvitation
import com.parlor.app.shell.multiplayer.JoinPromptScreen
import com.parlor.app.shell.multiplayer.NameInputScreen
import com.parlor.app.shell.playmode.PlayModePickerScreen
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.SessionId
import com.parlor.designsystem.components.InPlaceBackOwner
import com.parlor.designsystem.components.ProvideInPlaceBackOwner
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.networking.invitation.JoinInvitation
import com.parlor.networking.room.DiscoveredRoomSelection
import com.parlor.networking.transport.HostedGameProtocol
import com.parlor.networking.transport.ResumableSessionSelection
import com.parlor.networking.transport.RoomTransport
import com.parlor.sdk.multiplayer.GameLobbySelection
import com.parlor.session.PlayMode
import com.parlor.session.multidevice.MultiplayerSessionRole
import com.parlor.session.multidevice.MultiplayerSessionRoute
import kotlinx.coroutines.delay
import org.koin.compose.koinInject

private enum class ShellStep {
    Setup,
    Local,
    HostPermission,
    HostName,
    HostPreLobby,
    Host,
    JoinPermission,
    DiscoveredJoinPermission,
    JoinName,
    JoinCode,
    Peer,
    ResumePermission,
    Resume,
}

private data class ShellRoutingState(
    val step: ShellStep,
    val name: String,
    val code: String,
    val discoveredRoom: DiscoveredRoomSelection?,
    val localPlayMode: PlayMode,
    val lobbySelection: GameLobbySelection,
    val roomActionsReady: Boolean,
    val activeBack: Long,
)

private data class ShellRouteContext(
    val launch: GameShellLaunch,
    val capabilities: GameShellCapabilities,
    val presentation: GameCatalogPresentation,
    val transport: RoomTransport,
    val gate: P2pPermissionGate,
    val invitation: JoinInvitation?,
    val resumeSelection: ResumableSessionSelection?,
    val preLobbyBack: InPlaceBackOwner,
    val privateContentCovered: Boolean,
    val localContent: (@Composable (SessionId?, PlayMode, Long, () -> Unit, Modifier) -> Unit)?,
)

@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> MultiplayerShellContent(
    spec: MultiplayerGameSpec<S, A, E>,
    launch: GameShellLaunch,
    capabilities: GameShellCapabilities,
    presentation: GameCatalogPresentation,
    onExit: () -> Unit,
    backRequest: GameShellBackRequest,
    modifier: Modifier,
    localContent: (
        @Composable (SessionId?, PlayMode, Long, () -> Unit, Modifier) -> Unit
    )? = null,
) {
    if (launch is GameShellLaunch.ResumeLocal && localContent == null) {
        InvalidGameRouteFallback(onExit)
        return
    }
    val transport: RoomTransport = koinInject()
    val gate = rememberP2pPermissionGate(transport.localNetworkAccess)
    val privateContentCovered = rememberPrivateContentCovered()
    val owned = (launch as? GameShellLaunch.RestoreOwnedMultiplayer)?.route
    val invitation = launch.joinInvitation
    val resumeSelection = owned?.resumeSelection ?: (launch as? GameShellLaunch.ResumeMultiplayer)?.selection
    val routingState = remember(launch) { mutableStateOf(initialRoutingState(spec, launch, owned, invitation)) }
    val doubleTapTimeout = LocalViewConfiguration.current.doubleTapTimeoutMillis
    LaunchedEffect(launch, routingState.value.roomActionsReady) {
        if (!routingState.value.roomActionsReady) {
            delay(doubleTapTimeout)
            routingState.value = routingState.value.copy(roomActionsReady = true)
        }
    }
    val preLobbyBack = remember(launch) { InPlaceBackOwner() }
    var handledBack by remember(launch) { mutableStateOf(backRequest.id) }
    LaunchedEffect(backRequest.id) {
        if (backRequest.id != handledBack && backRequest.id > 0L) {
            handledBack = backRequest.id
            val current = routingState.value
            when (current.step) {
                ShellStep.Local, ShellStep.Host, ShellStep.Peer, ShellStep.Resume ->
                    routingState.value = current.copy(activeBack = backRequest.id)
                ShellStep.HostPreLobby -> if (!preLobbyBack.handleBack()) {
                    routingState.value = current.copy(step = ShellStep.HostName)
                }
                else -> onExit()
            }
        }
    }
    val context = ShellRouteContext(
        launch = launch,
        capabilities = capabilities,
        presentation = presentation,
        transport = transport,
        gate = gate,
        invitation = invitation,
        resumeSelection = resumeSelection,
        preLobbyBack = preLobbyBack,
        privateContentCovered = privateContentCovered,
        localContent = localContent,
    )
    MultiplayerShellRouteContent(spec, context, routingState, onExit, modifier)
}

private fun <S : GameState, A : GameAction, E : GameEvent> initialRoutingState(
    spec: MultiplayerGameSpec<S, A, E>,
    launch: GameShellLaunch,
    owned: MultiplayerSessionRoute?,
    invitation: JoinInvitation?,
): ShellRoutingState {
    val restoredHost = owned?.takeIf { it.role == MultiplayerSessionRole.Host }
    val discoveredJoin = launch as? GameShellLaunch.JoinDiscoveredRoom
    return ShellRoutingState(
        step = initialShellStep(launch, owned),
        name = owned?.displayName
            ?: discoveredJoin?.displayName
            ?: (launch as? GameShellLaunch.ResumeMultiplayer)?.displayName.orEmpty(),
        code = owned?.roomCode ?: discoveredJoin?.code ?: invitation?.code.orEmpty(),
        discoveredRoom = owned?.discoveredRoom ?: discoveredJoin?.discoveredRoom,
        localPlayMode = PlayMode.PassAndPlay,
        lobbySelection = GameLobbySelection(
            settingsToken = restoredHost?.contentId?.takeIf(String::isNotBlank)?.let(::CaseId) ?: spec.defaultCaseId,
            modeId = restoredHost?.modeId?.takeIf(String::isNotBlank)?.let(::ModeId) ?: spec.modeId,
        ),
        roomActionsReady = true,
        activeBack = 0L,
    )
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> MultiplayerShellRouteContent(
    spec: MultiplayerGameSpec<S, A, E>,
    context: ShellRouteContext,
    routingState: MutableState<ShellRoutingState>,
    onExit: () -> Unit,
    modifier: Modifier,
) {
    val routing = routingState.value
    val settings = context.gate::openAppSettings.takeIf { context.gate.canOpenNetworkSettings }
    when (routing.step) {
        ShellStep.Setup -> PlayModePickerScreen(
            presentation = context.presentation,
            onModeSelected = { mode ->
                val current = routingState.value
                if (current.step == ShellStep.Setup && context.localContent != null && context.capabilities.supports(mode)) {
                    routingState.value = current.copy(localPlayMode = mode, step = ShellStep.Local)
                }
            },
            // A retained picker callback must not replace a route selected by
            // an earlier activation, including its unsubmitted name draft.
            onHost = {
                val current = routingState.value
                if (current.step == ShellStep.Setup) routingState.value = current.copy(step = ShellStep.HostPermission)
            },
            onJoin = {
                val current = routingState.value
                if (current.step == ShellStep.Setup) routingState.value = current.copy(step = ShellStep.JoinPermission)
            },
            onBack = onExit,
            capabilities = context.capabilities,
            supportedPlayerCounts = spec.supportedPlayerCounts,
            modifier = modifier,
        )
        ShellStep.Local -> context.localContent?.invoke(
            (context.launch as? GameShellLaunch.ResumeLocal)?.sessionId,
            routing.localPlayMode,
            routing.activeBack,
            onExit,
            modifier,
        ) ?: InvalidGameRouteFallback(onExit)
        ShellStep.HostPermission,
        ShellStep.JoinPermission,
        ShellStep.DiscoveredJoinPermission,
        ShellStep.ResumePermission -> MultiplayerPermissionStep(
            step = routing.step,
            context = context,
            routingState = routingState,
            onExit = onExit,
        )
        ShellStep.HostName, ShellStep.JoinName -> MultiplayerNameStep(
            spec,
            context.presentation,
            routingState,
            context.invitation != null,
            context.privateContentCovered,
            onExit,
            modifier,
        )
        ShellStep.HostPreLobby -> ProvideInPlaceBackOwner(context.preLobbyBack) {
            spec.PreLobbySetup(
                initial = routing.lobbySelection,
                onConfirm = { selection ->
                    val current = routingState.value
                    if (current.step == ShellStep.HostPreLobby) {
                        routingState.value = current.copy(
                            lobbySelection = selection,
                            roomActionsReady = false,
                            step = ShellStep.Host,
                        )
                    }
                },
                onBack = {
                    val current = routingState.value
                    if (current.step == ShellStep.HostPreLobby) {
                        routingState.value = current.copy(step = ShellStep.HostName)
                    }
                },
                modifier = modifier,
            )
        }
        ShellStep.JoinCode -> MultiplayerJoinCodeStep(spec, context, routingState, onExit, modifier)
        ShellStep.Host -> if (routing.name.isBlank()) {
            InvalidGameRouteFallback(onExit)
        } else {
            HostedGameLobby(
                spec = spec,
                transport = context.transport,
                name = routing.name,
                onExit = onExit,
                onSettings = settings,
                backRequest = routing.activeBack,
                modifier = modifier,
                presentation = context.presentation,
                actionsReady = routing.roomActionsReady,
                initialSelection = routing.lobbySelection,
            )
        }
        ShellStep.Peer, ShellStep.Resume -> MultiplayerPeerStep(spec, context, routing, onExit, settings, modifier)
    }
}

@Composable
private fun MultiplayerPermissionStep(
    step: ShellStep,
    context: ShellRouteContext,
    routingState: MutableState<ShellRoutingState>,
    onExit: () -> Unit,
) {
    val nextStep = when (step) {
        ShellStep.HostPermission -> ShellStep.HostName
        ShellStep.JoinPermission -> ShellStep.JoinName
        ShellStep.DiscoveredJoinPermission -> ShellStep.Peer
        ShellStep.ResumePermission -> ShellStep.Resume
        else -> return
    }
    val gameTitle = context.presentation.title.takeIf { step != ShellStep.ResumePermission }
    val isHost = when (step) {
        ShellStep.HostPermission -> true
        ShellStep.JoinPermission, ShellStep.DiscoveredJoinPermission -> false
        else -> null
    }
    P2pPermissionRoute(
        gate = context.gate,
        onContinue = {
            val current = routingState.value
            if (current.step == step) {
                routingState.value = current.copy(
                    roomActionsReady = if (step == ShellStep.DiscoveredJoinPermission) false else current.roomActionsReady,
                    step = nextStep,
                )
            }
        },
        onBack = onExit,
        gameTitle = gameTitle,
        isHost = isHost,
    )
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> MultiplayerNameStep(
    spec: MultiplayerGameSpec<S, A, E>,
    presentation: GameCatalogPresentation,
    routingState: MutableState<ShellRoutingState>,
    hasInvitation: Boolean,
    privateContentCovered: Boolean,
    onExit: () -> Unit,
    modifier: Modifier,
) {
    val nameStep = routingState.value.step
    NameInputScreen(
        gameTitle = presentation.title,
        isHost = nameStep == ShellStep.HostName,
        initial = routingState.value.name,
        onConfirm = { confirmed ->
            // A queued activation can retain this callback after the first
            // confirmation. Admit it only in the phase that created it.
            val current = routingState.value
            if (current.step == nameStep) {
                routingState.value = when {
                    nameStep == ShellStep.HostName && spec.hasPreLobbySetup ->
                        current.copy(name = confirmed, step = ShellStep.HostPreLobby)
                    nameStep == ShellStep.HostName ->
                        current.copy(name = confirmed, roomActionsReady = false, step = ShellStep.Host)
                    hasInvitation ->
                        current.copy(name = confirmed, roomActionsReady = false, step = ShellStep.Peer)
                    else ->
                        current.copy(name = confirmed, step = ShellStep.JoinCode)
                }
            }
        },
        onBack = onExit,
        modifier = modifier,
        privateContentCovered = privateContentCovered,
    )
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> MultiplayerJoinCodeStep(
    spec: MultiplayerGameSpec<S, A, E>,
    context: ShellRouteContext,
    routingState: MutableState<ShellRoutingState>,
    onExit: () -> Unit,
    modifier: Modifier,
) {
    JoinPromptScreen(
        gameTitle = context.presentation.title,
        seatName = routingState.value.name,
        onChangeName = {
            val current = routingState.value
            if (current.step == ShellStep.JoinCode) {
                routingState.value = current.copy(step = ShellStep.JoinName)
            }
        },
        transport = context.transport,
        game = HostedGameProtocol(spec.definition.id, spec.version),
        onConfirm = { entered, selection ->
            // Once accepted, late editor/activation callbacks cannot select
            // a different room or move an owned peer back into setup.
            val current = routingState.value
            if (current.step == ShellStep.JoinCode) {
                routingState.value = current.copy(
                    code = entered,
                    discoveredRoom = selection,
                    roomActionsReady = false,
                    step = ShellStep.Peer,
                )
            }
        },
        onCancel = onExit,
        modifier = modifier,
        privateContentCovered = context.privateContentCovered,
    )
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> MultiplayerPeerStep(
    spec: MultiplayerGameSpec<S, A, E>,
    context: ShellRouteContext,
    routing: ShellRoutingState,
    onExit: () -> Unit,
    settings: (() -> Unit)?,
    modifier: Modifier,
) {
    val resume = routing.step == ShellStep.Resume
    if (routing.name.isBlank() || (!resume && routing.code.isBlank())) {
        InvalidGameRouteFallback(onExit)
        return
    }
    val route = remember(
        spec.definition.id,
        routing.code,
        routing.name,
        resume,
        context.resumeSelection,
        routing.discoveredRoom,
        context.invitation,
    ) {
        MultiplayerSessionRoute.peer(
            spec.definition.id,
            routing.name,
            routing.code,
            resume,
            context.resumeSelection,
            routing.discoveredRoom,
            context.invitation,
        )
    }
    PeerGameLobby(
        spec,
        context.transport,
        route,
        onExit,
        settings,
        routing.activeBack,
        modifier,
        context.presentation,
        routing.roomActionsReady,
    )
}

private fun initialShellStep(
    launch: GameShellLaunch,
    owned: MultiplayerSessionRoute?,
): ShellStep = when {
    launch is GameShellLaunch.ResumeLocal -> ShellStep.Local
    launch is GameShellLaunch.ResumeMultiplayer -> ShellStep.ResumePermission
    launch is GameShellLaunch.JoinByInvitation -> ShellStep.JoinPermission
    launch is GameShellLaunch.JoinDiscoveredRoom -> ShellStep.DiscoveredJoinPermission
    owned?.role == MultiplayerSessionRole.Host -> ShellStep.Host
    owned?.resumeExistingSession == true -> ShellStep.Resume
    owned != null -> ShellStep.Peer
    else -> ShellStep.Setup
}
