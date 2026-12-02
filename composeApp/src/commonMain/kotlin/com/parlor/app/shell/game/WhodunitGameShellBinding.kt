package com.parlor.app.shell.game

import com.parlor.designsystem.icons.ParlorArtwork
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.parlor.app.permissions.rememberP2pPermissionGate
import com.parlor.app.resources.Res
import com.parlor.app.resources.catalog_genre_whodunit
import com.parlor.app.resources.content_whodunit_collection
import com.parlor.app.shell.content.ContentPackChoice
import com.parlor.app.shell.content.ContentPackSelector
import com.parlor.app.shell.content.tryRecord
import com.parlor.app.resources.party_rules_whodunit
import com.parlor.app.resources.home_whodunit_open
import com.parlor.app.resources.home_whodunit_open_description
import com.parlor.app.resources.home_whodunit_kicker
import com.parlor.app.resources.home_whodunit_subtitle
import com.parlor.app.resources.home_whodunit_tagline
import com.parlor.app.resources.home_whodunit_title
import com.parlor.games.whodunit.ui.screens.setup.WhodunitCasePickerScreen
import com.parlor.games.whodunit.ui.flow.multiplayer.WhodunitHostSessionFlow
import com.parlor.app.shell.multiplayer.JoinPromptScreen
import com.parlor.app.shell.multiplayer.NameInputScreen
import com.parlor.games.whodunit.ui.flow.multiplayer.WhodunitPeerSessionFlow
import com.parlor.app.shell.playmode.PlayModePickerScreen
import com.parlor.content.repository.CaseRepository
import com.parlor.content.schema.CaseSummary
import com.parlor.core.random.RandomSource
import com.parlor.core.ids.ModeId
import com.parlor.engine.definition.GameDefinition
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.designsystem.theme.ParlorAccentScope
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.WhodunitPlayModePolicy
import com.parlor.games.whodunit.content.WhodunitPacks
import com.parlor.storage.content.ContentHistoryStore
import com.parlor.storage.content.InMemoryContentHistoryStore
import com.parlor.games.whodunit.ui.flow.WhodunitGameFlow
import com.parlor.games.whodunit.ui.flow.multiplayer.WhodunitHostRoomBridge
import com.parlor.games.whodunit.ui.screens.setup.ModeSelectionScreen
import com.parlor.games.whodunit.ui.flow.multiplayer.WhodunitPartyMatch
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.networking.transport.HostedGameProtocol
import com.parlor.networking.transport.RoomTransport
import com.parlor.session.PlayMode
import com.parlor.session.multidevice.MultiplayerSessionRole
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

internal val SHIPPED_WHODUNIT_PLAYER_COUNTS: IntRange = 6..6

internal class WhodunitGameShellBinding(
    private val whodunitDefinition: WhodunitDefinition,
    private val history: ContentHistoryStore = InMemoryContentHistoryStore(),
) : GameShellBinding, PartyGameShell {
    override val definition: GameDefinition<*, *, *> = whodunitDefinition
    override val capabilities = GameShellCapabilities(
        setOf(
            GameEntryMode.PassAndPlay,
            GameEntryMode.Host,
            GameEntryMode.Join,
        ),
    )
    override val multiplayerContract = GameShellMultiplayerContract(
        gameId = WhodunitIds.GameId,
        gameVersion = WhodunitHostRoomBridge.GAME_VERSION,
        supportedPlayerCounts = SHIPPED_WHODUNIT_PLAYER_COUNTS,
    )

    @Composable
    override fun catalogPresentation() = GameCatalogPresentation(
        title = stringResource(Res.string.home_whodunit_title),
        subtitle = stringResource(Res.string.home_whodunit_subtitle),
        tagline = stringResource(Res.string.home_whodunit_tagline),
        openLabel = stringResource(Res.string.home_whodunit_open),
        openContentDescription = stringResource(Res.string.home_whodunit_open_description),
        kicker = stringResource(Res.string.home_whodunit_kicker),
        genre = stringResource(Res.string.catalog_genre_whodunit),
        accent = ParlorAccent.Amber,
        artwork = ParlorArtwork.CaseFile,
    )

    @Composable
    override fun PartyRules(playerCount: Int) {
        Text(stringResource(Res.string.party_rules_whodunit), color = ParlorTheme.colors.textPrimary)
    }

    @Composable
    override fun PartyMatch(
        session: ProcessMultiplayerSession,
        onEndHostMatch: (SessionEndReason) -> Unit,
        onReturnToParty: () -> Unit,
        onHostStarted: suspend () -> Unit,
        modifier: Modifier,
    ) = WhodunitPartyMatch(
        session, onEndHostMatch, onReturnToParty, onHostStarted, modifier,
        chooseCase = { eligible ->
            WhodunitPacks.resolve()?.let { pack ->
                pack.draw(history.used(pack), RandomSource.seeded(checkNotNull(session.hostSeed)), eligible)
            }
        },
        recordCase = { history.recordWhodunitCase(it) },
    )

    @Composable
    override fun Content(
        launch: GameShellLaunch,
        onExit: () -> Unit,
        backRequest: GameShellBackRequest,
        modifier: Modifier,
    ) {
        require(launch.gameId == definition.id) { "Whodunit binding received another game" }
        ParlorAccentScope(ParlorAccent.Amber) {
            WhodunitShellContent(
                launch = launch,
                history = history,
                presentation = catalogPresentation(),
                capabilities = capabilities,
                supportedPlayerCounts = SHIPPED_WHODUNIT_PLAYER_COUNTS,
                onExit = onExit,
                backRequest = backRequest,
                modifier = modifier,
            )
        }
    }
}

private enum class WhodunitShellScreen {
    Setup,
    LocalCasePicker,
    LocalGame,
    HostPermission,
    HostName,
    HostCasePicker,
    HostMode,
    HostLobby,
    JoinPermission,
    JoinName,
    JoinPrompt,
    PeerLobby,
    ResumePermission,
    ResumePeer,
}

@Suppress("LongMethod") // Exhaustive declarative rendering of the shell's typed screen state.
@Composable
private fun WhodunitShellContent(
    launch: GameShellLaunch,
    history: ContentHistoryStore,
    presentation: GameCatalogPresentation,
    capabilities: GameShellCapabilities,
    supportedPlayerCounts: IntRange,
    onExit: () -> Unit,
    backRequest: GameShellBackRequest,
    modifier: Modifier,
) {
    val caseRepository: CaseRepository = koinInject()
    val transport: RoomTransport = koinInject()
    val permissionGate = rememberP2pPermissionGate(transport.localNetworkAccess)
    val openNetworkSettings = permissionGate::openAppSettings.takeIf {
        permissionGate.canOpenNetworkSettings
    }
    val restoredRoute = (launch as? GameShellLaunch.RestoreOwnedMultiplayer)?.route

    var screen by remember(launch) { mutableStateOf(launch.initialWhodunitScreen()) }
    var activeBackRequestId by remember(launch) { mutableStateOf(0L) }
    var localCaseId by remember(launch) { mutableStateOf(DEFAULT_CASE_ID) }
    var localPlayMode: PlayMode by remember(launch) { mutableStateOf(PlayMode.PassAndPlay) }
    val resumeSessionId = (launch as? GameShellLaunch.ResumeLocal)?.sessionId
    val restoredHost = restoredRoute?.takeIf { it.role == MultiplayerSessionRole.Host }
    var hostName by remember(launch) { mutableStateOf(restoredHost?.displayName.orEmpty()) }
    var hostCaseId by remember(launch) { mutableStateOf(restoredHost?.contentId.orEmpty()) }
    var hostCaseModes by remember(launch) { mutableStateOf<List<String>>(emptyList()) }
    var hostCasePlayerCounts by remember(launch) { mutableStateOf<IntRange?>(null) }
    var hostModeId by remember(launch) {
        mutableStateOf(restoredHost?.modeId?.let(::ModeId) ?: WhodunitIds.ClassicVoteModeId)
    }
    var peerName by remember(launch) { mutableStateOf(launch.initialWhodunitPeerName()) }
    val invitation = launch.joinInvitation
    var discoveredRoom by remember(launch) { mutableStateOf(restoredRoute?.discoveredRoom) }
    var pendingJoinCode by remember(launch) {
        mutableStateOf(restoredRoute?.roomCode ?: invitation?.code.orEmpty())
    }

    LaunchedEffect(backRequest.id) {
        if (backRequest.id > 0L) {
            when (screen) {
                WhodunitShellScreen.LocalCasePicker -> screen = WhodunitShellScreen.Setup
                WhodunitShellScreen.HostMode -> screen = WhodunitShellScreen.HostCasePicker
                WhodunitShellScreen.LocalGame,
                WhodunitShellScreen.HostLobby,
                WhodunitShellScreen.PeerLobby,
                WhodunitShellScreen.ResumePeer,
                -> activeBackRequestId = backRequest.id
                else -> onExit()
            }
        }
    }

    when (screen) {
        WhodunitShellScreen.Setup -> PlayModePickerScreen(
            presentation = presentation,
            onModeSelected = { mode ->
                if (
                    screen == WhodunitShellScreen.Setup &&
                    capabilities.supports(mode) &&
                    WhodunitPlayModePolicy.supportsLocalEntry(mode)
                ) {
                    localPlayMode = mode
                    screen = WhodunitShellScreen.LocalCasePicker
                }
            },
            onHost = { if (screen == WhodunitShellScreen.Setup) screen = WhodunitShellScreen.HostPermission },
            onJoin = { if (screen == WhodunitShellScreen.Setup) screen = WhodunitShellScreen.JoinPermission },
            onBack = onExit,
            capabilities = capabilities,
            supportedPlayerCounts = supportedPlayerCounts,
            modifier = modifier,
        )

        WhodunitShellScreen.LocalCasePicker -> WhodunitPackPicker(
            repository = caseRepository,
            history = history,
            onCasePicked = { summary ->
                localCaseId = summary.caseId
                screen = WhodunitShellScreen.LocalGame
            },
            onBack = { screen = WhodunitShellScreen.Setup },
            modifier = modifier,
        )

        WhodunitShellScreen.LocalGame -> WhodunitGameFlow(
            onBackToLibrary = onExit,
            modifier = modifier,
            resumeSessionId = resumeSessionId,
            caseId = localCaseId,
            playMode = localPlayMode,
            recordCase = { history.recordWhodunitCase(it) },
            backRequestId = activeBackRequestId,
        )

        WhodunitShellScreen.HostPermission -> P2pPermissionRoute(
            gate = permissionGate,
            gameTitle = presentation.title,
            isHost = true,
            onContinue = { screen = WhodunitShellScreen.HostName },
            onBack = onExit,
        )

        WhodunitShellScreen.HostName -> NameInputScreen(
            gameTitle = presentation.title,
            isHost = true,
            initial = hostName,
            onConfirm = { name ->
                if (screen == WhodunitShellScreen.HostName) {
                    hostName = name
                    screen = WhodunitShellScreen.HostCasePicker
                }
            },
            onBack = onExit,
            modifier = modifier,
        )

        WhodunitShellScreen.HostCasePicker -> WhodunitPackPicker(
            repository = caseRepository,
            history = history,
            onCasePicked = { summary ->
                hostCaseId = summary.caseId
                hostCaseModes = summary.supportedModes
                hostCasePlayerCounts = summary.supportedPlayerCounts.toIntRange()
                screen = WhodunitShellScreen.HostMode
            },
            onBack = onExit,
            modifier = modifier,
        )

        WhodunitShellScreen.HostMode -> {
            val casePlayerCounts = hostCasePlayerCounts
            if (casePlayerCounts == null || hostCaseModes.isEmpty()) {
                InvalidGameRouteFallback { screen = WhodunitShellScreen.HostCasePicker }
            } else {
                ModeSelectionScreen(
                    onModeSelected = { mode ->
                        hostModeId = mode
                        screen = WhodunitShellScreen.HostLobby
                    },
                    onBack = { screen = WhodunitShellScreen.HostCasePicker },
                    caseSupportedModes = hostCaseModes,
                    caseSupportedPlayerCounts = casePlayerCounts,
                    modifier = modifier,
                )
            }
        }

        WhodunitShellScreen.HostLobby -> {
            if (WhodunitPacks.resolve()?.ordinal(hostCaseId) == null || hostName.isBlank()) {
                InvalidGameRouteFallback(onExit)
            } else {
                WhodunitHostSessionFlow(
                    transport = transport,
                    caseId = hostCaseId,
                    modeId = hostModeId,
                    hostName = hostName,
                    recordCase = { history.recordWhodunitCase(it) },
                    onBackToLibrary = onExit,
                    onOpenNetworkSettings = openNetworkSettings,
                    backRequestId = activeBackRequestId,
                    modifier = modifier,
                )
            }
        }

        WhodunitShellScreen.JoinPermission -> P2pPermissionRoute(
            gate = permissionGate,
            gameTitle = presentation.title,
            isHost = false,
            onContinue = { screen = WhodunitShellScreen.JoinName },
            onBack = onExit,
        )

        WhodunitShellScreen.JoinName -> NameInputScreen(
            gameTitle = presentation.title,
            isHost = false,
            initial = peerName,
            onConfirm = { name ->
                if (screen == WhodunitShellScreen.JoinName) {
                    peerName = name
                    screen = whodunitRouteAfterPeerName(invitation != null)
                }
            },
            onBack = onExit,
            modifier = modifier,
        )

        WhodunitShellScreen.JoinPrompt -> JoinPromptScreen(
            gameTitle = presentation.title,
            seatName = peerName,
            onChangeName = { if (screen == WhodunitShellScreen.JoinPrompt) screen = WhodunitShellScreen.JoinName },
            transport = transport,
            game = HostedGameProtocol(WhodunitIds.GameId, WhodunitHostRoomBridge.GAME_VERSION),
            onConfirm = { code, selection ->
                if (screen == WhodunitShellScreen.JoinPrompt) {
                    pendingJoinCode = code
                    discoveredRoom = selection
                    screen = WhodunitShellScreen.PeerLobby
                }
            },
            onCancel = onExit,
            modifier = modifier,
        )

        WhodunitShellScreen.PeerLobby -> {
            if (pendingJoinCode.isBlank() || peerName.isBlank()) {
                InvalidGameRouteFallback(onExit)
            } else {
                WhodunitPeerSessionFlow(
                    transport = transport,
                    code = pendingJoinCode,
                    discoveredRoom = discoveredRoom,
                    invitation = invitation,
                    peerName = peerName,
                    onBackToLibrary = onExit,
                    onOpenNetworkSettings = openNetworkSettings,
                    backRequestId = activeBackRequestId,
                    modifier = modifier,
                )
            }
        }

        WhodunitShellScreen.ResumePermission -> P2pPermissionRoute(
            gate = permissionGate,
            onContinue = { screen = WhodunitShellScreen.ResumePeer },
            onBack = onExit,
        )

        WhodunitShellScreen.ResumePeer -> WhodunitPeerSessionFlow(
            transport = transport,
            code = "",
            peerName = peerName,
            resumeExistingSession = true,
            resumeSelection = (launch as? GameShellLaunch.ResumeMultiplayer)?.selection
                ?: (launch as? GameShellLaunch.RestoreOwnedMultiplayer)?.route?.resumeSelection,
            onBackToLibrary = onExit,
            onOpenNetworkSettings = openNetworkSettings,
            backRequestId = activeBackRequestId,
            modifier = modifier,
        )
    }
}

@Composable
private fun WhodunitPackPicker(
    repository: CaseRepository,
    history: ContentHistoryStore,
    onCasePicked: (CaseSummary) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val pack = WhodunitPacks.resolve()
    if (pack == null) {
        InvalidGameRouteFallback(onBack)
        return
    }
    val histories by history.history.collectAsState()
    val available = pack.available(histories[ContentHistoryStore.key(pack)].orEmpty()).toSet()
    WhodunitCasePickerScreen(
        repository = repository,
        availableCaseIds = available,
        packControls = {
            val choice = ContentPackChoice(pack, stringResource(Res.string.content_whodunit_collection))
            ContentPackSelector(listOf(choice), pack.metadata.id, history, enabled = true, onSelect = {})
        },
        onCasePicked = { if (it.caseId in available) onCasePicked(it) },
        onBack = onBack,
        modifier = modifier,
    )
}

private suspend fun ContentHistoryStore.recordWhodunitCase(caseId: String): Boolean {
    val pack = WhodunitPacks.resolve() ?: return false
    return pack.ordinal(caseId) != null && tryRecord(pack, caseId)
}

private fun whodunitRouteAfterPeerName(hasInvitation: Boolean): WhodunitShellScreen =
    if (hasInvitation) WhodunitShellScreen.PeerLobby else WhodunitShellScreen.JoinPrompt

private fun GameShellLaunch.initialWhodunitPeerName(): String = when (this) {
    is GameShellLaunch.ResumeMultiplayer -> displayName
    is GameShellLaunch.RestoreOwnedMultiplayer -> route
        .takeIf { it.role == MultiplayerSessionRole.Peer }
        ?.displayName
        .orEmpty()
    else -> ""
}

private fun GameShellLaunch.initialWhodunitScreen(): WhodunitShellScreen = when (this) {
    is GameShellLaunch.JoinByInvitation -> WhodunitShellScreen.JoinPermission
    is GameShellLaunch.New -> WhodunitShellScreen.Setup
    is GameShellLaunch.ResumeLocal -> WhodunitShellScreen.LocalGame
    is GameShellLaunch.ResumeMultiplayer -> WhodunitShellScreen.ResumePermission
    is GameShellLaunch.RestoreOwnedMultiplayer -> when (route.role) {
        MultiplayerSessionRole.Host -> WhodunitShellScreen.HostLobby
        MultiplayerSessionRole.Peer -> if (route.resumeExistingSession) {
            WhodunitShellScreen.ResumePeer
        } else {
            WhodunitShellScreen.PeerLobby
        }
    }
}

private const val DEFAULT_CASE_ID = "last-dinner"
