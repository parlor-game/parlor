package com.parlor.app.shell.party

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.parlor.app.resources.Res
import com.parlor.app.resources.party_action_error
import com.parlor.app.resources.party_cancel
import com.parlor.app.resources.party_cant_switch
import com.parlor.app.resources.party_end_match
import com.parlor.app.resources.party_end_match_confirm
import com.parlor.app.resources.party_invite_loading
import com.parlor.app.resources.party_invite_players
import com.parlor.app.resources.party_leave
import com.parlor.app.resources.party_leave_confirm
import com.parlor.app.resources.party_playlist_retry_return
import com.parlor.app.resources.party_playlist_retry_return_detail
import com.parlor.app.resources.party_private_cover
import com.parlor.app.resources.party_rules_back
import com.parlor.app.shell.game.GameShellRegistry
import com.parlor.app.shell.game.LocalCatalogArt
import com.parlor.app.shell.game.LocalTableArt
import com.parlor.app.shell.game.PartyGameShell
import com.parlor.app.shell.game.multiplayer.dispatchGameBack
import com.parlor.app.shell.game.multiplayer.roomGameError
import com.parlor.core.ids.GameId
import com.parlor.core.ids.SessionId
import com.parlor.core.result.Result
import com.parlor.designsystem.components.InPlaceBackOwner
import com.parlor.designsystem.components.InvitationContent
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ProvideInPlaceBackOwner
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.networking.invitation.PartyJoinInvitation
import com.parlor.networking.protocol.CommandStatus
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.PartyLobbyPhase
import com.parlor.networking.protocol.PublicPartyLobby
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.protocol.SessionProtocol
import com.parlor.networking.room.DiscoveredRoomSelection
import com.parlor.networking.room.NetError
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.transport.RoomTransport
import com.parlor.session.lobby.PartyGame
import com.parlor.session.lobby.PartyRejection
import com.parlor.session.lobby.ProcessPartySession
import com.parlor.session.lobby.ProcessPartySessionOwner
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.stringResource

@Immutable
internal class PartyCatalogIndex(
    val titles: Map<PartyGame, String>,
    val gameTitles: Map<GameId, String>,
    val byProtocol: Map<GameProtocolRef, PartyGame>,
    val byGameId: Map<GameId, PartyGame>,
    val partyGames: List<PartyGame>,
) {
    fun titleFor(game: PartyGame): String = titles[game] ?: game.protocol.gameId.raw

    fun titleForProtocol(protocol: GameProtocolRef): String? = byProtocol[protocol]?.let(titles::get)
}

@Composable
internal fun rememberPartyCatalogIndex(registry: GameShellRegistry): PartyCatalogIndex {
    val bindings = registry.all
    val resolvedTitles = bindings.map { it.catalogPresentation().title }
    return remember(bindings, resolvedTitles) {
        val titles = linkedMapOf<PartyGame, String>()
        val gameTitles = linkedMapOf<GameId, String>()
        val byProtocol = linkedMapOf<GameProtocolRef, PartyGame>()
        val byGameId = linkedMapOf<GameId, PartyGame>()
        val partyGames = mutableListOf<PartyGame>()
        bindings.forEachIndexed { index, binding ->
            val title = resolvedTitles[index]
            gameTitles[binding.definition.id] = title
            val contract = binding.multiplayerContract
            if (binding is PartyGameShell && contract != null) {
                val protocol = GameProtocolRef(contract.gameId, contract.gameVersion)
                val option = PartyGame(protocol, contract.supportedPlayerCounts)
                titles[option] = title
                byProtocol[protocol] = option
                byGameId[contract.gameId] = option
                partyGames += option
            }
        }
        PartyCatalogIndex(
            titles = titles,
            gameTitles = gameTitles,
            byProtocol = byProtocol,
            byGameId = byGameId,
            partyGames = partyGames,
        )
    }
}

@Composable
internal fun PartyScreen(
    owner: ProcessPartySessionOwner,
    transport: RoomTransport,
    registry: GameShellRegistry,
    settings: SettingsStore,
    invitation: PartyJoinInvitation?,
    privateContentCovered: Boolean,
    backRequest: Long,
    showAsMainTab: Boolean = false,
    onJoinGameRoom: ((GameId, String, String, DiscoveredRoomSelection?) -> Unit)? = null,
    onExit: () -> Unit,
) {
    val current by owner.session.collectAsState()
    val session = current
    val exitScope = rememberCoroutineScope()
    val catalogIndex = rememberPartyCatalogIndex(registry)
    if (session != null) {
        ActiveParty(
            owner, session, registry, settings, catalogIndex, privateContentCovered, backRequest, exitScope, onExit,
        )
    } else {
        PartyEntry(
            owner = owner,
            transport = transport,
            titles = catalogIndex.titles,
            invitation = invitation,
            backRequest = backRequest,
            onExit = onExit,
            privateContentCovered = privateContentCovered,
            showAsMainTab = showAsMainTab,
            gameTitles = catalogIndex.gameTitles,
            onJoinGameRoom = onJoinGameRoom,
        )
    }
}

@Composable
internal fun PartyPrivacyCover() {
    Box(
        Modifier.fillMaxSize().background(ParlorTheme.colors.surfaceCanvas),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(Res.string.party_private_cover), color = ParlorTheme.colors.textSecondary)
    }
}

private enum class PartyLobbyPage { Rules, Invite, Playlist }

private sealed interface PartyConfirmation {
    data object Leave : PartyConfirmation
    data class EndMatch(val id: SessionId, val reason: SessionEndReason) : PartyConfirmation
}

private class PartyActions {
    private val mutex = Mutex()
    var waiting by mutableStateOf(false)
        private set
    var networkError by mutableStateOf<NetError?>(null)
        private set
    var rejection by mutableStateOf<PartyRejection?>(null)
        private set

    suspend fun run(action: suspend PartyActions.() -> Unit) {
        if (!mutex.tryLock()) return
        waiting = true
        networkError = null
        rejection = null
        try {
            action()
        } finally {
            waiting = false
            mutex.unlock()
        }
    }

    suspend fun runSerialized(action: suspend PartyActions.() -> Unit) {
        mutex.withLock {
            waiting = true
            networkError = null
            rejection = null
            try {
                action()
            } finally {
                waiting = false
            }
        }
    }

    fun showNetwork(result: Result<*, NetError>): Boolean = when (result) {
        is Result.Success -> true
        is Result.Failure -> false.also { networkError = result.error }
    }

    fun showParty(result: Result<*, PartyRejection>): Boolean = when (result) {
        is Result.Success -> true
        is Result.Failure -> false.also { rejection = result.error }
    }

    fun recordPartyFailure(result: Result<*, PartyRejection>) {
        if (result is Result.Failure) {
            rejection = result.error
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun ActiveParty(
    owner: ProcessPartySessionOwner,
    session: ProcessPartySession,
    registry: GameShellRegistry,
    settings: SettingsStore,
    catalogIndex: PartyCatalogIndex,
    privateContentCovered: Boolean,
    backRequest: Long,
    exitScope: CoroutineScope,
    onExit: () -> Unit,
) {
    val observedLobby by session.lobby.collectAsState()
    val lobby = observedLobby
    val lifecycle by session.lifecycle.collectAsState()
    val match by session.match.collectAsState()
    val activeMatch = match
    val protocol = activeMatch?.room?.matchProtocol
    val matchUi = protocol?.let { registry.byId(it.gameId) as? PartyGameShell }
    val scope = rememberCoroutineScope()
    val actions = remember(session) { PartyActions() }
    val inPlaceBack = remember(session) { InPlaceBackOwner() }
    var hiddenForMatch by remember(session) { mutableStateOf<SessionId?>(null) }
    var confirm by remember(session) { mutableStateOf<PartyConfirmation?>(null) }
    var lobbyPage by remember(session, lobby?.selectedGame, lobby?.phase) { mutableStateOf<PartyLobbyPage?>(null) }
    val showingMatch = matchVisible(protocol, hiddenForMatch, lifecycle)
    val ended = isPartyEnded(lobby, lifecycle)
    val host = session as? ProcessPartySession.Host
    val commands = remember(session, scope, actions) {
        partyLobbyCommands(
            session = session,
            scope = scope,
            actions = actions,
            viewRules = { lobbyPage = PartyLobbyPage.Rules },
            invite = { lobbyPage = PartyLobbyPage.Invite },
            editPlaylist = { lobbyPage = PartyLobbyPage.Playlist },
        )
    }
    val leaveImmediately: () -> Unit = {
        exitScope.launch {
            var left = false
            actions.run {
                left = applyConfirmation(PartyConfirmation.Leave, owner, session)
                if (left) confirm = null
            }
            if (left) onExit()
        }
    }
    val completeHostMatch: (ProcessPartySession.Host, SessionId) -> Unit = { hostSession, sessionId ->
        scope.launch {
            actions.runSerialized {
                if (!showParty(hostSession.returnToLobby(sessionId, SessionEndReason.Completed))) {
                    confirm = PartyConfirmation.EndMatch(sessionId, SessionEndReason.Completed)
                }
            }
        }
    }
    val requestExit: () -> Unit = {
        if (!actions.waiting) {
            when {
                confirm != null -> confirm = null
                lobbyPage != null -> lobbyPage = null
                showingMatch && protocol != null -> when {
                    host == null -> hiddenForMatch = protocol.sessionId
                    activeMatch.runtime.value?.isMatchCompleted == true -> completeHostMatch(host, protocol.sessionId)
                    else -> confirm = PartyConfirmation.EndMatch(protocol.sessionId, SessionEndReason.Cancelled)
                }
                ended -> leaveImmediately()
                else -> confirm = PartyConfirmation.Leave
            }
        }
    }
    ActivePartyBackEffect(
        session = session,
        backRequest = backRequest,
        privateContentCovered = privateContentCovered,
        waiting = actions.waiting,
        confirmingLeave = confirm != null,
        dismissLeave = { confirm = null },
        closeTransient = {
            inPlaceBack.handleBack() || (lobbyPage != null).also { if (it) lobbyPage = null }
        },
        requestLeave = requestExit,
    )
    val confirmation = confirm
    ProvideInPlaceBackOwner(inPlaceBack) {
        ActivePartyBody(
            owner = owner,
            session = session,
            registry = registry,
            settings = settings,
            catalogIndex = catalogIndex,
            lobby = lobby,
            lifecycle = lifecycle,
            host = host,
            activeMatch = activeMatch,
            protocol = protocol,
            matchUi = matchUi,
            showingMatch = showingMatch,
            ended = ended,
            privateContentCovered = privateContentCovered,
            confirmation = confirmation,
            visiblePage = lobbyPage.takeIf { lobby?.phase == PartyLobbyPhase.Lobby },
            scope = scope,
            actions = actions,
            commands = commands,
            onDismissConfirmation = { if (!actions.waiting) confirm = null },
            onClearConfirmation = { confirm = null },
            onRequestConfirmation = { confirm = it },
            onLeaveImmediately = leaveImmediately,
            onSelectLobbyPage = { lobbyPage = it },
            onHideMatch = { hiddenForMatch = it },
        )
    }
}

@Composable
private fun ActivePartyBackEffect(
    session: ProcessPartySession,
    backRequest: Long,
    privateContentCovered: Boolean,
    waiting: Boolean,
    confirmingLeave: Boolean,
    dismissLeave: () -> Unit,
    closeTransient: () -> Boolean,
    requestLeave: () -> Unit,
) {
    var handledBack by remember(session) { mutableStateOf(backRequest) }
    LaunchedEffect(backRequest) {
        if (backRequest > handledBack) {
            handledBack = backRequest
            if (!privateContentCovered) {
                dispatchGameBack(
                    request = backRequest,
                    busy = waiting,
                    confirmingLeave = confirmingLeave,
                    dismissLeave = dismissLeave,
                    closeTransient = closeTransient,
                    requestLeave = requestLeave,
                )
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun ActivePartyBody(
    owner: ProcessPartySessionOwner,
    session: ProcessPartySession,
    registry: GameShellRegistry,
    settings: SettingsStore,
    catalogIndex: PartyCatalogIndex,
    lobby: PublicPartyLobby?,
    lifecycle: RoomLifecycleState,
    host: ProcessPartySession.Host?,
    activeMatch: ProcessMultiplayerSession?,
    protocol: SessionProtocol?,
    matchUi: PartyGameShell?,
    showingMatch: Boolean,
    ended: Boolean,
    privateContentCovered: Boolean,
    confirmation: PartyConfirmation?,
    visiblePage: PartyLobbyPage?,
    scope: CoroutineScope,
    actions: PartyActions,
    commands: PartyLobbyCommands,
    onDismissConfirmation: () -> Unit,
    onClearConfirmation: () -> Unit,
    onRequestConfirmation: (PartyConfirmation) -> Unit,
    onLeaveImmediately: () -> Unit,
    onSelectLobbyPage: (PartyLobbyPage?) -> Unit,
    onHideMatch: (SessionId?) -> Unit,
) {
    val error = partyError(actions)
    when {
        privateContentCovered -> PartyPrivacyCover()
        confirmation != null -> PartyConfirmationContent(
            request = confirmation,
            waiting = actions.waiting,
            error = error,
            onDismiss = onDismissConfirmation,
            onConfirm = {
                if (confirmation == PartyConfirmation.Leave) {
                    onLeaveImmediately()
                } else {
                    scope.launch {
                        actions.run {
                            if (applyConfirmation(confirmation, owner, session)) {
                                onClearConfirmation()
                            }
                        }
                    }
                }
            },
        )
        visiblePage != null && lobby != null -> PartyLobbySubpage(
            visiblePage, lobby, host, registry, settings, catalogIndex, actions, onBack = { onSelectLobbyPage(null) },
        )
        showingMatch && activeMatch != null && protocol != null && matchUi != null -> PartyMatchSurface(
            matchUi = matchUi,
            activeMatch = activeMatch,
            protocol = protocol,
            host = host,
            scope = scope,
            actions = actions,
            onConfirmEnd = onRequestConfirmation,
            onHideMatch = { onHideMatch(protocol.sessionId) },
        )
        else -> PartyLobbyContent(
            session = session,
            lobby = lobby,
            titles = catalogIndex.titles,
            waiting = actions.waiting,
            error = error,
            onLeave = {
                if (!actions.waiting) {
                    if (ended) onLeaveImmediately() else onRequestConfirmation(PartyConfirmation.Leave)
                }
            },
            onViewMatch = { onHideMatch(null) },
            commands = commands,
            catalogIndex = catalogIndex,
            observedLifecycle = lifecycle,
            observedHasMatch = activeMatch != null,
        )
    }
}

private fun isPartyEnded(lobby: PublicPartyLobby?, lifecycle: RoomLifecycleState): Boolean =
    lobby?.phase == PartyLobbyPhase.Ended ||
        lifecycle == RoomLifecycleState.Expired ||
        lifecycle == RoomLifecycleState.Closed

@Composable
private fun PartyMatchSurface(
    matchUi: PartyGameShell,
    activeMatch: ProcessMultiplayerSession,
    protocol: SessionProtocol,
    host: ProcessPartySession.Host?,
    scope: CoroutineScope,
    actions: PartyActions,
    onConfirmEnd: (PartyConfirmation.EndMatch) -> Unit,
    onHideMatch: () -> Unit,
) {
    CompositionLocalProvider(LocalTableArt provides LocalCatalogArt.current[protocol.gameId]) {
        matchUi.PartyMatch(
            session = activeMatch,
            onEndHostMatch = { reason ->
                if (host != null && reason == SessionEndReason.Completed) {
                    scope.launch {
                        actions.runSerialized {
                            if (!showParty(host.returnToLobby(protocol.sessionId, reason))) {
                                onConfirmEnd(PartyConfirmation.EndMatch(protocol.sessionId, reason))
                            }
                        }
                    }
                } else {
                    onConfirmEnd(PartyConfirmation.EndMatch(protocol.sessionId, reason))
                }
            },
            onReturnToParty = onHideMatch,
            onHostStarted = { if (host != null) actions.recordPartyFailure(host.confirmStarted(protocol.sessionId)) },
            modifier = Modifier.fillMaxSize(),
            busy = actions.waiting,
        )
    }
}

@Composable
private fun PartyLobbySubpage(
    page: PartyLobbyPage,
    lobby: PublicPartyLobby,
    host: ProcessPartySession.Host?,
    registry: GameShellRegistry,
    settings: SettingsStore,
    catalogIndex: PartyCatalogIndex,
    actions: PartyActions,
    onBack: () -> Unit,
) {
    when (page) {
        PartyLobbyPage.Rules -> {
            val selectedTitle = catalogIndex.titleForProtocol(lobby.selectedGame) ?: return
            PartyRulesContent(selectedTitle, onBack) {
                val binding = registry.byId(lobby.selectedGame.gameId) as? PartyGameShell
                binding?.PartyRules(lobby.members.count { it.connected })
            }
        }
        PartyLobbyPage.Invite -> if (host != null) PartyInvitationContent(host, onBack)
        PartyLobbyPage.Playlist -> {
            if (host == null) return
            val scope = rememberCoroutineScope()
            val initialGames = host.playlist?.takeIf { it.results.isEmpty() }?.games.orEmpty()
            val connectedCount = lobby.members.count { it.connected }
            PartyPlaylistEditor(
                catalogIndex.titles, initialGames, connectedCount, !actions.waiting, partyError(actions), settings,
                onSave = { games -> scope.launch { actions.run { if (showParty(host.configurePlaylist(games))) onBack() } } },
                onBack = onBack,
                catalogIndex = catalogIndex,
            )
        }
    }
}

private suspend fun PartyActions.applyConfirmation(
    confirmation: PartyConfirmation,
    owner: ProcessPartySessionOwner,
    session: ProcessPartySession,
): Boolean = when (confirmation) {
    PartyConfirmation.Leave -> showNetwork(owner.leave(session))
    is PartyConfirmation.EndMatch -> (session as? ProcessPartySession.Host)?.let { host ->
        showParty(host.returnToLobby(confirmation.id, confirmation.reason))
    } == true
}

private fun partyLobbyCommands(
    session: ProcessPartySession,
    scope: CoroutineScope,
    actions: PartyActions,
    viewRules: () -> Unit,
    invite: () -> Unit,
    editPlaylist: () -> Unit,
): PartyLobbyCommands {
    val host = session as? ProcessPartySession.Host
    return PartyLobbyCommands(
        selectGame = { game -> scope.launch { actions.run { host?.let { showParty(it.selectGame(game)) } } } },
        start = { scope.launch { actions.run { host?.let { showParty(it.start()) } } } },
        approve = { player -> scope.launch { actions.run { host?.let { showNetwork(it.approve(player)) } } } },
        reject = { player -> scope.launch { actions.run { host?.let { showNetwork(it.reject(player)) } } } },
        setReady = { ready ->
            scope.launch {
                actions.run {
                    val peer = session as? ProcessPartySession.Peer ?: return@run
                    val result = peer.setReady(ready)
                    if (showNetwork(result) && (result as Result.Success).data != CommandStatus.Applied) {
                        showParty(Result.Failure(PartyRejection.StaleRevision))
                    }
                }
            }
        },
        viewRules = viewRules,
        invite = invite,
        editPlaylist = editPlaylist,
    )
}

@Composable
private fun partyError(actions: PartyActions): String? = when {
    actions.networkError != null -> roomGameError(checkNotNull(actions.networkError))
    actions.rejection == PartyRejection.IneligibleCount || actions.rejection == PartyRejection.IncompatibleGame ->
        stringResource(Res.string.party_cant_switch)
    actions.rejection != null -> stringResource(Res.string.party_action_error)
    else -> null
}

private data class PartyInvitation(val link: String?)

@Composable
private fun PartyInvitationContent(host: ProcessPartySession.Host, onBack: () -> Unit) {
    val invitation by produceState<PartyInvitation?>(null, host) {
        value = PartyInvitation(host.createInvitation())
    }
    PartyScaffold {
        PartyHeading(stringResource(Res.string.party_invite_players))
        val loaded = invitation
        if (loaded == null) {
            PartyDetail(stringResource(Res.string.party_invite_loading))
        } else {
            ParlorCard(modifier = Modifier.fillMaxWidth(), hero = true) {
                InvitationContent(loaded.link)
            }
        }
        PartyButton(Res.string.party_rules_back, variant = ParlorButtonVariant.Secondary, onClick = onBack)
    }
}

@Composable
private fun PartyConfirmationContent(
    request: PartyConfirmation,
    waiting: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val leave = request is PartyConfirmation.Leave
    val retryReturn = request is PartyConfirmation.EndMatch && request.reason == SessionEndReason.Completed
    val title = when {
        leave -> Res.string.party_leave_confirm
        retryReturn -> Res.string.party_playlist_retry_return_detail
        else -> Res.string.party_end_match_confirm
    }
    val action = when {
        leave -> Res.string.party_leave
        retryReturn -> Res.string.party_playlist_retry_return
        else -> Res.string.party_end_match
    }
    PartyScaffold {
        PartyHeading(stringResource(title))
        error?.let { PartyError(it) }
        val variant = if (retryReturn) ParlorButtonVariant.Primary else ParlorButtonVariant.Destructive
        PartyButton(action, enabled = !waiting, variant = variant, onClick = onConfirm)
        PartyButton(Res.string.party_cancel, enabled = !waiting, variant = ParlorButtonVariant.Ghost, onClick = onDismiss)
    }
}

private fun matchVisible(
    protocol: SessionProtocol?,
    hiddenMatch: SessionId?,
    lifecycle: RoomLifecycleState,
): Boolean = protocol != null && hiddenMatch != protocol.sessionId &&
    lifecycle != RoomLifecycleState.Closed && lifecycle != RoomLifecycleState.Expired
