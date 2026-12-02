package com.parlor.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.resources.Res
import com.parlor.app.resources.home_resume_open_failed
import com.parlor.app.resources.local_resume_failure_discard_failed
import com.parlor.app.shell.game.GameShellBackRequest
import com.parlor.app.shell.game.GameShellLaunch
import com.parlor.app.shell.game.GameShellRegistry
import com.parlor.app.shell.game.GameShellRouter
import com.parlor.app.shell.game.LocalCatalogArt
import com.parlor.app.shell.game.LocalTableArt
import com.parlor.app.shell.home.HomeRecoveryAvailability
import com.parlor.app.shell.home.HomeScreen
import com.parlor.app.shell.home.LocalResumeFailureScreen
import com.parlor.app.shell.home.ResumeDeletionDialog
import com.parlor.app.shell.home.rememberHomeCatalogScrollState
import com.parlor.app.shell.multiplayer.OpenIncomingJoinLink
import com.parlor.app.shell.party.PartyScreen
import com.parlor.app.shell.profile.LocalPreferredDisplayName
import com.parlor.app.shell.profile.ProfileRoute
import com.parlor.app.shell.results.LocalResultShareAction
import com.parlor.app.shell.results.MatchSummaryShareCard
import com.parlor.app.shell.results.rememberResultShareAction
import com.parlor.app.shell.settings.SettingsScreen
import com.parlor.core.ids.SessionId
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorToastHost
import com.parlor.designsystem.components.ParlorToastSeverity
import com.parlor.designsystem.components.ParlorToastState
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.motion.rememberSystemReducedMotion
import com.parlor.designsystem.motion.shouldReduceMotion
import com.parlor.designsystem.results.LocalPublicMatchSummary
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.designsystem.tokens.isLight
import com.parlor.networking.transport.RoomTransport
import com.parlor.session.lobby.ProcessPartySession
import com.parlor.session.lobby.ProcessPartySessionOwner
import com.parlor.session.multidevice.ProcessMultiplayerSessionOwner
import com.parlor.session.multidevice.ProcessMultiplayerState
import com.parlor.session.multidevice.routeOrNull
import com.parlor.storage.settings.SettingsStore
import com.parlor.storage.snapshot.SnapshotStore
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Parlor's application shell. It owns only global screens and resolves games
 * through [GameShellRegistry]; setup, local play, hosting, joining and resume
 * sub-navigation belong to each registered [com.parlor.app.shell.game.GameShellBinding].
 */
@Composable
fun App() = App(koinInject<SettingsStore>())

@Suppress("LongMethod") // Declarative root composition; stateful effects are separately tested.
@Composable
internal fun App(settings: SettingsStore, onPaletteApplied: ((isLight: Boolean) -> Unit)? = null) {
    val preferredDisplayName by settings.preferredDisplayName.collectAsState()
    val languageTag by settings.languageOverride.collectAsState(initial = null)
    val themeModeTag by settings.themeMode.collectAsState(initial = ThemeMode.Default.tag)
    val reducedMotion by settings.reducedMotion.collectAsState(initial = false)
    val language = languageTag?.let(AppLanguage::fromTag)
    val themeMode = ThemeMode.fromTag(themeModeTag)
    val systemReducedMotion = rememberSystemReducedMotion()
    val effectiveReducedMotion = shouldReduceMotion(
        appPreference = reducedMotion,
        systemPreference = systemReducedMotion,
    )

    val snapshotStore: SnapshotStore = koinInject()
    val roomTransport: RoomTransport = koinInject()
    val multiplayerSessionOwner: ProcessMultiplayerSessionOwner = koinInject()
    val startupRecoveryGate: StartupMultiplayerRecoveryGate = koinInject()
    val partyOwner: ProcessPartySessionOwner = koinInject()
    val ownedParty by partyOwner.session.collectAsState()
    val lifecycle: AppLifecycleCoordinator = koinInject()
    val visibility by lifecycle.visibility.collectAsState()
    val gameShellRegistry: GameShellRegistry = koinInject()
    val gameShellRouter = remember(gameShellRegistry) { GameShellRouter(gameShellRegistry) }
    val multiplayerOwnerState by multiplayerSessionOwner.state.collectAsState()
    val ownedMultiplayerRoute = multiplayerOwnerState.routeOrNull

    val toastState = remember { ParlorToastState() }
    val appScope = rememberCoroutineScope()
    // Keep the live anchor across Nav3 disposal and a public keyed anchor across
    // root saved-state recreation, without persisting recovery/session identities.
    val homeScrollState = rememberHomeCatalogScrollState()

    ProvideAppLanguage(language = language) {
        ParlorTheme(
            themeMode = themeMode,
            reducedMotion = effectiveReducedMotion,
        ) {
            if (onPaletteApplied != null) {
                val isLight = ParlorTheme.colors.isLight
                SideEffect { onPaletteApplied(isLight) }
            }
            val shareAction = rememberResultShareAction(toast = toastState)
            CompositionLocalProvider(
                LocalParlorToastState provides toastState,
                LocalResultShareAction provides shareAction,
                LocalCatalogArt provides gameShellRegistry.all.associate { it.definition.id to it.catalogPresentation().artwork },
                LocalPublicMatchSummary provides { MatchSummaryShareCard(it) },
                LocalPreferredDisplayName provides preferredDisplayName,
            ) {
                val resumeOpenFailedText = stringResource(Res.string.home_resume_open_failed)
                val resumeDiscardFailedText = stringResource(
                    Res.string.local_resume_failure_discard_failed,
                )
                val initialLaunch = remember(ownedMultiplayerRoute, gameShellRouter) {
                    ownedMultiplayerRoute?.let(gameShellRouter::restoreOwned)
                }
                val navigator = remember { AppNavigator(initialLaunch, restoreParty = ownedParty != null) }
                val currentRoute = navigator.currentRoute
                val localResumeCoordinator = remember(
                    appScope,
                    snapshotStore,
                    gameShellRouter,
                ) {
                    LocalResumeCoordinator(
                        scope = appScope,
                        store = snapshotStore,
                        router = gameShellRouter,
                    )
                }
                val localResumeBusy by localResumeCoordinator.busy.collectAsState()
                var unfinishedRefreshKey by remember { mutableStateOf(0) }
                val resumeDeletion = remember(appScope, snapshotStore, roomTransport, navigator) {
                    ResumeDeletionCoordinator(
                        scope = appScope,
                        store = snapshotStore,
                        transport = roomTransport,
                        isHome = { navigator.currentRoute == AppRoute.Home },
                        onDeleted = { unfinishedRefreshKey++ },
                    )
                }
                val deletionState by resumeDeletion.state.collectAsState()
                LaunchedEffect(currentRoute) {
                    if (currentRoute != AppRoute.Home) resumeDeletion.invalidate()
                }
                var hadOwnedMultiplayerRoute by remember {
                    mutableStateOf(ownedMultiplayerRoute != null)
                }
                var gameBackRequest by remember(currentRoute) {
                    mutableStateOf(GameShellBackRequest.Initial)
                }

                val homeRecovery by rememberAppHomeRecovery(
                    currentRoute = currentRoute,
                    refreshKey = unfinishedRefreshKey,
                    visibility = visibility.appVisibility,
                    store = snapshotStore,
                    transport = roomTransport,
                    router = gameShellRouter,
                )

                OpenIncomingJoinLink(
                    active = !visibility.privateContentCovered,
                    ownerIdle = noMultiplayerOwner(multiplayerOwnerState, ownedParty),
                    openingRecovery = localResumeBusy,
                    deletingRecovery = deletionState.request != null,
                    navigator = navigator,
                    router = gameShellRouter,
                )
                AttemptStartupMultiplayerRecovery(
                    recovery = homeRecovery,
                    visibility = visibility.appVisibility,
                    gate = startupRecoveryGate,
                    canNavigate = {
                        permitsStartupMultiplayerRecovery(
                            visibility = lifecycle.visibility.value.appVisibility,
                            navigationUntouched = navigator.permitsStartupRecovery,
                            ownerIdle = noMultiplayerOwner(multiplayerSessionOwner.state.value, partyOwner.session.value),
                            actionsBlocked = localResumeCoordinator.busy.value || resumeDeletion.state.value.request != null,
                        )
                    },
                    navigate = { info ->
                        gameShellRouter.resumeMultiplayer(
                            gameId = info.gameId,
                            gameVersion = info.gameVersion,
                            displayName = info.displayName,
                            selection = info.deletionSelection,
                        )?.let(navigator::openGame)
                    },
                )

                val backToHome: (AppRoute) -> Unit = { expectedRoute ->
                    if (
                        navigator.navigateHome(expectedRoute) !=
                        AppNavigationMutation.RejectedStaleRoute
                    ) {
                        localResumeCoordinator.invalidate()
                        unfinishedRefreshKey++
                    }
                }

                val requestLocalResume: (SessionId) -> Unit = { sessionId ->
                    localResumeCoordinator.request(
                        sessionId = sessionId,
                        currentRoute = { navigator.currentRoute },
                        navigate = { destination ->
                            when (destination) {
                                is LocalResumeDestination.Game -> {
                                    navigator.openGame(destination.launch)
                                }
                                is LocalResumeDestination.Recovery -> {
                                    navigator.showLocalResumeFailure(destination.sessionId)
                                }
                            }
                        },
                    )
                }

                LaunchedEffect(ownedMultiplayerRoute) {
                    val route = ownedMultiplayerRoute
                    if (route == null) {
                        if (hadOwnedMultiplayerRoute && navigator.currentRoute is AppRoute.Game) {
                            hadOwnedMultiplayerRoute = false
                            backToHome(navigator.currentRoute)
                        }
                    } else {
                        hadOwnedMultiplayerRoute = true
                        val currentGameId = (navigator.currentRoute as? AppRoute.Game)?.gameId
                        if (currentGameId != route.gameId) {
                            gameShellRouter.restoreOwned(route)?.let { launch ->
                                navigator.openGame(launch)
                            }
                        }
                    }
                }

                val backAction = appBackAction(currentRoute)
                val interceptPlatformBack = backAction == AppBackAction.NavigateGames ||
                    backAction == AppBackAction.DelegateToFlow
                PlatformBackHandler(enabled = interceptPlatformBack) {
                    when (backAction) {
                        AppBackAction.AllowPlatformExit -> Unit
                        AppBackAction.NavigateGames -> {
                            localResumeCoordinator.invalidate()
                            navigator.navigateBack(currentRoute)
                        }
                        AppBackAction.DelegateToFlow -> {
                            gameBackRequest = gameBackRequest.next()
                        }
                        AppBackAction.HandledByNavDisplay -> Unit
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ParlorTheme.colors.surfaceCanvas),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        AppNavDisplay(
                            navigator = navigator,
                            homeContent = {
                                HomeScreen(
                                    games = gameShellRegistry.all,
                                    catalogScrollState = homeScrollState,
                                    onOpenProfile = {
                                        localResumeCoordinator.invalidate()
                                        navigator.selectTopLevel(AppTopLevelDestination.Profile)
                                    },
                                    onParty = {
                                        resumeDeletion.invalidate()
                                        localResumeCoordinator.invalidate()
                                        navigator.openParty()
                                    },
                                    onGameSelected = { gameId ->
                                        resumeDeletion.invalidate()
                                        localResumeCoordinator.invalidate()
                                        gameShellRouter.newGame(gameId)?.let { launch ->
                                            navigator.openGame(launch)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                    unfinishedSessions =
                                        (homeRecovery as? HomeRecoveryAvailability.Ready)
                                            ?.unfinishedSessions.orEmpty(),
                                    onResume = { sessionId ->
                                        if (deletionState.request == null) requestLocalResume(sessionId)
                                    },
                                    recoveryActionsEnabled = !localResumeBusy && deletionState.request == null,
                                    onDiscardLocal = { sessionId, label ->
                                        if (!localResumeBusy) {
                                            resumeDeletion.request(ResumeDeletionTarget.Local(sessionId), label)
                                        }
                                    },
                                    onDiscardMultiplayer = { label ->
                                        val selection = (homeRecovery as? HomeRecoveryAvailability.Ready)
                                            ?.resumableMultiplayer?.deletionSelection
                                        if (!localResumeBusy) {
                                            resumeDeletion.request(ResumeDeletionTarget.Multiplayer(selection), label)
                                        }
                                    },
                                    hasResumableMultiplayer =
                                        (homeRecovery as? HomeRecoveryAvailability.Ready)
                                            ?.resumableMultiplayer != null,
                                    resumableMultiplayerGameId =
                                        (homeRecovery as? HomeRecoveryAvailability.Ready)
                                            ?.resumableMultiplayer?.gameId,
                                    recoveryLoading =
                                        homeRecovery is HomeRecoveryAvailability.Loading,
                                    recoveryUnavailable =
                                        (homeRecovery as? HomeRecoveryAvailability.Ready)
                                            ?.hasUnavailableSource == true,
                                    onRetryRecovery = { unfinishedRefreshKey++ },
                                    onResumeMultiplayer = {
                                        localResumeCoordinator.invalidate()
                                        val info =
                                            (homeRecovery as? HomeRecoveryAvailability.Ready)
                                                ?.resumableMultiplayer
                                        val launch = info?.let {
                                            gameShellRouter.resumeMultiplayer(
                                                gameId = it.gameId,
                                                gameVersion = it.gameVersion,
                                                displayName = it.displayName,
                                                selection = it.deletionSelection,
                                            )
                                        }
                                        if (launch == null) {
                                            toastState.show(
                                                text = resumeOpenFailedText,
                                                severity = ParlorToastSeverity.Danger,
                                            )
                                        } else {
                                            navigator.openGame(launch)
                                        }
                                    },
                                )
                            },
                            recoveryContent = { route ->
                                LocalResumeFailureScreen(
                                    actionsEnabled = !localResumeBusy,
                                    onRetry = { requestLocalResume(route.sessionId) },
                                    onDiscard = {
                                        localResumeCoordinator.discard(
                                            sessionId = route.sessionId,
                                            currentRoute = { navigator.currentRoute },
                                            onDiscarded = {
                                                if (
                                                    navigator.navigateHome(route) ==
                                                    AppNavigationMutation.Applied
                                                ) {
                                                    unfinishedRefreshKey++
                                                }
                                            },
                                            onFailure = {
                                                toastState.show(
                                                    text = resumeDiscardFailedText,
                                                    severity = ParlorToastSeverity.Danger,
                                                )
                                            },
                                        )
                                    },
                                    onBack = { backToHome(route) },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            },
                            gameContent = { route ->
                                val launch = navigator.launchFor(route)
                                val binding = launch?.let(gameShellRouter::bindingFor)
                                if (launch == null || binding == null) {
                                    LaunchedEffect(route) { backToHome(route) }
                                    Box(modifier = Modifier.fillMaxSize())
                                } else {
                                    CompositionLocalProvider(LocalTableArt provides LocalCatalogArt.current[launch.gameId]) {
                                        binding.Content(
                                            launch = launch,
                                            onExit = { backToHome(route) },
                                            backRequest = gameBackRequest,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            },
                            settingsContent = {
                                SettingsScreen(
                                    mutationScope = appScope,
                                    modifier = Modifier.fillMaxSize(),
                                    onOpenProfile = { navigator.selectTopLevel(AppTopLevelDestination.Profile) },
                                )
                            },
                            profileContent = {
                                ProfileRoute(settings, appScope, gameShellRegistry, Modifier.fillMaxSize())
                            },
                            partyContent = {
                                PartyScreen(
                                    owner = partyOwner,
                                    transport = roomTransport,
                                    registry = gameShellRegistry,
                                    settings = settings,
                                    invitation = navigator.partyInvitation,
                                    privateContentCovered = visibility.privateContentCovered,
                                    backRequest = gameBackRequest.id,
                                    onExit = { backToHome(AppRoute.Party) },
                                )
                            },
                            onBack = { route ->
                                localResumeCoordinator.invalidate()
                                navigateShellBack(navigator, route) { gameBackRequest = gameBackRequest.next() }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (currentRoute == AppRoute.Home) {
                            val request = deletionState.request
                            ResumeDeletionDialog(
                                state = deletionState,
                                onConfirm = { request?.let(resumeDeletion::confirm) },
                                onCancel = { request?.let(resumeDeletion::cancel) },
                            )
                        }
                        ParlorToastHost(
                            state = toastState,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    if (currentRoute.isTopLevel) {
                        AppNavigationBar(
                            selectedDestination = navigator.selectedDestination,
                            onDestinationSelected = { destination ->
                                localResumeCoordinator.invalidate()
                                navigator.selectTopLevel(destination)
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun noMultiplayerOwner(game: ProcessMultiplayerState, party: ProcessPartySession?): Boolean =
    game is ProcessMultiplayerState.Idle && party == null

private fun navigateShellBack(navigator: AppNavigator, route: AppRoute, onGuardedBack: () -> Unit) {
    if (appBackAction(route) == AppBackAction.DelegateToFlow) onGuardedBack()
    else navigator.navigateBack(route)
}
