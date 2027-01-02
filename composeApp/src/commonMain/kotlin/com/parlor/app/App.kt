package com.parlor.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.resources.Res
import com.parlor.app.resources.home_resume_open_failed
import com.parlor.app.resources.invite_update_required
import com.parlor.app.resources.local_resume_failure_discard_failed
import com.parlor.app.shell.game.GameShellBackRequest
import com.parlor.app.shell.game.GameShellRegistry
import com.parlor.app.shell.game.GameShellRouter
import com.parlor.app.shell.game.LocalCatalogArt
import com.parlor.app.shell.game.LocalTableArt
import com.parlor.app.shell.home.HomeCatalogScrollState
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
import com.parlor.designsystem.components.dismissKeyboardOnTap
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.motion.rememberSystemReducedMotion
import com.parlor.designsystem.motion.shouldReduceMotion
import com.parlor.designsystem.results.LocalPublicMatchSummary
import com.parlor.designsystem.theme.DarkStatusBarController
import com.parlor.designsystem.theme.LocalDarkStatusBarController
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.designsystem.tokens.isLight
import com.parlor.networking.transport.RoomTransport
import com.parlor.session.lobby.ProcessPartySession
import com.parlor.session.lobby.ProcessPartySessionOwner
import com.parlor.session.multidevice.MultiplayerSessionRoute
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

@Composable
private fun ApplySystemBarsEffect(
    onSystemBarsApplied: ((isLight: Boolean, isForcedDark: Boolean) -> Unit)?,
    darkStatusBar: DarkStatusBarController,
) {
    if (onSystemBarsApplied != null) {
        val forcedDark = darkStatusBar.isForcedDark
        val useLightStatusBars = ParlorTheme.colors.isLight && !forcedDark
        SideEffect { onSystemBarsApplied(useLightStatusBars, forcedDark) }
    }
}

@Composable
private fun SyncOwnedMultiplayerRoute(
    ownedMultiplayerRoute: MultiplayerSessionRoute?,
    navigator: AppNavigator,
    gameShellRouter: GameShellRouter,
    backToHome: (AppRoute) -> Unit,
) {
    var hadOwnedMultiplayerRoute by remember {
        mutableStateOf(ownedMultiplayerRoute != null)
    }
    LaunchedEffect(ownedMultiplayerRoute) {
        if (ownedMultiplayerRoute == null) {
            val shouldReturnHome = hadOwnedMultiplayerRoute && navigator.currentRoute is AppRoute.Game
            hadOwnedMultiplayerRoute = false
            if (shouldReturnHome) {
                backToHome(navigator.currentRoute)
            }
        } else {
            hadOwnedMultiplayerRoute = true
            val currentGameId = (navigator.currentRoute as? AppRoute.Game)?.gameId
            if (currentGameId != ownedMultiplayerRoute.gameId) {
                gameShellRouter.restoreOwned(ownedMultiplayerRoute)?.let { launch ->
                    navigator.openGame(launch)
                }
            }
        }
    }
}

@Suppress("LongMethod") // Declarative root composition; stateful effects are separately tested.
@Composable
internal fun App(
    settings: SettingsStore,
    onSystemBarsApplied: ((isLight: Boolean, isForcedDark: Boolean) -> Unit)? = null,
) {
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
            val darkStatusBar = remember { DarkStatusBarController() }
            ApplySystemBarsEffect(onSystemBarsApplied, darkStatusBar)
            val shareAction = rememberResultShareAction(toast = toastState)
            CompositionLocalProvider(
                LocalDarkStatusBarController provides darkStatusBar,
                LocalParlorToastState provides toastState,
                LocalResultShareAction provides shareAction,
                LocalCatalogArt provides gameShellRegistry.all.associate { it.definition.id to it.catalogPresentation().artwork },
                LocalPublicMatchSummary provides { MatchSummaryShareCard(it) },
                LocalPreferredDisplayName provides preferredDisplayName,
            ) {
                val resumeOpenFailedText = stringResource(Res.string.home_resume_open_failed)
                val inviteUpdateRequiredText = stringResource(Res.string.invite_update_required)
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

                SyncOwnedMultiplayerRoute(
                    ownedMultiplayerRoute = ownedMultiplayerRoute,
                    navigator = navigator,
                    gameShellRouter = gameShellRouter,
                    backToHome = backToHome,
                )

                LaunchedEffect(ownedParty) {
                    navigator.setPartySessionActive(ownedParty != null)
                }

                val partyGuarded = ownedParty != null || navigator.isPartyFlowGuarded
                val showBottomDock = currentRoute.isTopLevel && (currentRoute != AppRoute.Party || !partyGuarded)
                val backAction = appBackAction(
                    currentRoute,
                    guardedParty = partyGuarded,
                    busyRecovery = localResumeBusy,
                )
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
                            if (currentRoute !is AppRoute.LocalResumeFailure) {
                                gameBackRequest = gameBackRequest.next()
                            }
                        }
                        AppBackAction.HandledByNavDisplay -> Unit
                    }
                }

                var navBarHeightPx by remember { mutableIntStateOf(0) }
                val navBarHeight = with(LocalDensity.current) {
                    if (navBarHeightPx == 0) 100.dp
                    else (navBarHeightPx - WindowInsets.navigationBars.getBottom(this)).coerceAtLeast(0).toDp()
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ParlorTheme.colors.surfaceCanvas)
                        .dismissKeyboardOnTap(),
                ) {
                    CompositionLocalProvider(LocalDockHeight provides navBarHeight) {
                        AppNavDisplay(
                            navigator = navigator,
                            homeContent = {
                                Box(Modifier.fillMaxSize()) {
                                    AppHomeRoute(
                                        registry = gameShellRegistry,
                                        router = gameShellRouter,
                                        catalogScrollState = homeScrollState,
                                        recovery = homeRecovery,
                                        deletion = resumeDeletion,
                                        deletionState = deletionState,
                                        navigator = navigator,
                                        resumeCoordinator = localResumeCoordinator,
                                        callbacks = HomeRouteCallbacks(
                                            busy = localResumeBusy,
                                            resumeFailedText = resumeOpenFailedText,
                                            toastState = toastState,
                                            onResumeLocal = { requestLocalResume(it) },
                                            onRefreshRecovery = { unfinishedRefreshKey++ },
                                        ),
                                    )
                                }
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
                                AppGameRoute(
                                    route = route,
                                    navigator = navigator,
                                    gameShellRouter = gameShellRouter,
                                    gameBackRequest = gameBackRequest,
                                    onExit = { backToHome(route) },
                                )
                            },
                            settingsContent = {
                                Box(Modifier.fillMaxSize()) {
                                    SettingsScreen(
                                        mutationScope = appScope,
                                        modifier = Modifier.fillMaxSize(),
                                        onOpenProfile = { navigator.selectTopLevel(AppTopLevelDestination.Profile) },
                                    )
                                }
                            },
                            profileContent = {
                                Box(Modifier.fillMaxSize()) {
                                    ProfileRoute(settings, appScope, gameShellRegistry, Modifier.fillMaxSize())
                                }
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
                                    showAsMainTab = !partyGuarded,
                                    onJoinGameRoom = { gameId, displayName, code, selection ->
                                        resumeDeletion.invalidate()
                                        localResumeCoordinator.invalidate()
                                        val launch = gameShellRouter
                                            .joinDiscoveredRoom(gameId, displayName, code, selection)
                                        if (launch == null) {
                                            toastState.show(inviteUpdateRequiredText, ParlorToastSeverity.Warning)
                                        } else {
                                            navigator.openGame(launch)
                                        }
                                    },
                                )
                            },
                            onBack = { route ->
                                if (route is AppRoute.LocalResumeFailure && localResumeBusy) return@AppNavDisplay
                                localResumeCoordinator.invalidate()
                                navigateShellBack(navigator, route, partyGuarded) {
                                    gameBackRequest = gameBackRequest.next()
                                }
                            },
                            busyRecovery = localResumeBusy,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    AnimatedVisibility(
                        visible = showBottomDock,
                        enter = if (effectiveReducedMotion) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(NAV_BAR_ENTER_MILLIS)) +
                                slideInVertically(tween(NAV_BAR_ENTER_MILLIS)) { it }
                        },
                        exit = if (effectiveReducedMotion) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(NAV_BAR_EXIT_MILLIS)) +
                                slideOutVertically(tween(NAV_BAR_EXIT_MILLIS)) { it }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        AppNavigationBar(
                            selectedDestination = navigator.selectedDestination,
                            onParty = {
                                resumeDeletion.invalidate()
                                localResumeCoordinator.invalidate()
                                navigator.openPartyFromDock()
                            },
                            onDestinationSelected = { destination ->
                                localResumeCoordinator.invalidate()
                                navigator.selectTopLevel(destination)
                            },
                            modifier = Modifier.onSizeChanged { size ->
                                if (size.height > 0) navBarHeightPx = size.height
                            },
                        )
                    }
                    if (currentRoute == AppRoute.Home) {
                        val request = deletionState.request
                        ResumeDeletionDialog(
                            state = deletionState,
                            onConfirm = { request?.let(resumeDeletion::confirm) },
                            onCancel = { request?.let(resumeDeletion::cancel) },
                        )
                    }
                    val toastBottomPadding = if (showBottomDock) navBarHeight else 0.dp
                    ParlorToastHost(
                        state = toastState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = toastBottomPadding),
                    )
                }
            }
        }
    }
}

private data class HomeRouteCallbacks(
    val busy: Boolean,
    val resumeFailedText: String,
    val toastState: ParlorToastState,
    val onResumeLocal: (SessionId) -> Unit,
    val onRefreshRecovery: () -> Unit,
)

@Composable
private fun AppHomeRoute(
    registry: GameShellRegistry,
    router: GameShellRouter,
    catalogScrollState: HomeCatalogScrollState,
    recovery: HomeRecoveryAvailability,
    deletion: ResumeDeletionCoordinator,
    deletionState: ResumeDeletionState,
    navigator: AppNavigator,
    resumeCoordinator: LocalResumeCoordinator,
    callbacks: HomeRouteCallbacks,
) {
    val ready = recovery as? HomeRecoveryAvailability.Ready
    val resumable = ready?.resumableMultiplayer
    HomeScreen(
        games = registry.all,
        onJoinParty = {
            deletion.invalidate()
            resumeCoordinator.invalidate()
            navigator.openPartyFromDock()
        },
        catalogScrollState = catalogScrollState,
        onOpenProfile = {
            resumeCoordinator.invalidate()
            navigator.selectTopLevel(AppTopLevelDestination.Profile)
        },
        onGameSelected = { gameId ->
            deletion.invalidate()
            resumeCoordinator.invalidate()
            router.newGame(gameId)?.let(navigator::openGame)
        },
        modifier = Modifier.fillMaxSize(),
        unfinishedSessions = ready?.unfinishedSessions.orEmpty(),
        onResume = { sessionId ->
            if (deletionState.request == null) callbacks.onResumeLocal(sessionId)
        },
        recoveryActionsEnabled = !callbacks.busy && deletionState.request == null,
        onDiscardLocal = { sessionId, label ->
            if (!callbacks.busy) {
                deletion.request(ResumeDeletionTarget.Local(sessionId), label)
            }
        },
        onDiscardMultiplayer = { label ->
            if (!callbacks.busy) {
                deletion.request(ResumeDeletionTarget.Multiplayer(resumable?.deletionSelection), label)
            }
        },
        hasResumableMultiplayer = resumable != null,
        resumableMultiplayerGameId = resumable?.gameId,
        recoveryLoading = recovery is HomeRecoveryAvailability.Loading,
        recoveryUnavailable = ready?.hasUnavailableSource == true,
        onRetryRecovery = callbacks.onRefreshRecovery,
        onResumeMultiplayer = {
            resumeCoordinator.invalidate()
            val launch = resumable?.let {
                router.resumeMultiplayer(
                    gameId = it.gameId,
                    gameVersion = it.gameVersion,
                    displayName = it.displayName,
                    selection = it.deletionSelection,
                )
            }
            if (launch == null) {
                callbacks.toastState.show(text = callbacks.resumeFailedText, severity = ParlorToastSeverity.Danger)
            } else {
                navigator.openGame(launch)
            }
        },
    )
}

@Composable
private fun AppGameRoute(
    route: AppRoute.Game,
    navigator: AppNavigator,
    gameShellRouter: GameShellRouter,
    gameBackRequest: GameShellBackRequest,
    onExit: () -> Unit,
) {
    val launch = navigator.launchFor(route)
    val binding = launch?.let(gameShellRouter::bindingFor)
    if (launch == null || binding == null) {
        LaunchedEffect(route) { onExit() }
        Box(modifier = Modifier.fillMaxSize())
    } else {
        CompositionLocalProvider(LocalTableArt provides LocalCatalogArt.current[launch.gameId]) {
            binding.Content(
                launch = launch,
                onExit = onExit,
                backRequest = gameBackRequest,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun noMultiplayerOwner(game: ProcessMultiplayerState, party: ProcessPartySession?): Boolean =
    game is ProcessMultiplayerState.Idle && party == null

private fun navigateShellBack(
    navigator: AppNavigator,
    route: AppRoute,
    guardedParty: Boolean,
    onGuardedBack: () -> Unit,
) {
    if (appBackAction(route, guardedParty) == AppBackAction.DelegateToFlow) onGuardedBack()
    else navigator.navigateBack(route)
}

private const val NAV_BAR_ENTER_MILLIS = 180
private const val NAV_BAR_EXIT_MILLIS = 140

/** Extra scroll clearance for the overlay, excluding the system inset handled by each route. */
internal val LocalDockHeight = staticCompositionLocalOf { 100.dp }
