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
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.parlor.core.ids.GameId
import com.parlor.core.ids.SessionId
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorToastHost
import com.parlor.designsystem.components.ParlorToastSeverity
import com.parlor.designsystem.components.ParlorToastState
import com.parlor.designsystem.components.dismissKeyboardOnTap
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.motion.rememberSystemReducedMotion
import com.parlor.designsystem.motion.shouldReduceMotion
import com.parlor.designsystem.results.LocalPublicMatchSummary
import com.parlor.designsystem.results.PublicMatchOutcome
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
import kotlinx.coroutines.CoroutineScope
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

@Composable
internal fun App(
    settings: SettingsStore,
    onSystemBarsApplied: ((isLight: Boolean, isForcedDark: Boolean) -> Unit)? = null,
) {
    val languageTag by settings.languageOverride.collectAsState()
    val themeModeTag by settings.themeMode.collectAsState()
    val reducedMotion by settings.reducedMotion.collectAsState()
    val language = languageTag?.let(AppLanguage::fromTag)
    val themeMode = ThemeMode.fromTag(themeModeTag)
    val systemReducedMotion = rememberSystemReducedMotion()
    val effectiveReducedMotion = shouldReduceMotion(
        appPreference = reducedMotion,
        systemPreference = systemReducedMotion,
    )

    val gameShellRegistry: GameShellRegistry = koinInject()
    val toastState = remember { ParlorToastState() }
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
            val catalogArt = rememberCatalogArtMap(gameShellRegistry)
            CompositionLocalProvider(
                LocalDarkStatusBarController provides darkStatusBar,
                LocalParlorToastState provides toastState,
                LocalResultShareAction provides shareAction,
                LocalCatalogArt provides catalogArt,
                LocalPublicMatchSummary provides DefaultPublicMatchSummary,
            ) {
                AppPreferredNameProvider(settings) {
                    AppShellContent(
                        settings = settings,
                        gameShellRegistry = gameShellRegistry,
                        toastState = toastState,
                        homeScrollState = homeScrollState,
                        effectiveReducedMotion = effectiveReducedMotion,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppPreferredNameProvider(
    settings: SettingsStore,
    content: @Composable () -> Unit,
) {
    val preferredDisplayName by settings.preferredDisplayName.collectAsState()
    CompositionLocalProvider(
        LocalPreferredDisplayName provides preferredDisplayName,
        content = content,
    )
}

@Composable
private fun rememberCatalogArtMap(registry: GameShellRegistry): Map<GameId, ParlorArtwork> {
    val artworks = registry.all.map { it.catalogPresentation().artwork }
    return remember(registry.all, artworks) {
        registry.all.indices.associate { index ->
            registry.all[index].definition.id to artworks[index]
        }
    }
}

private data class AppShellRuntime(
    val navigator: AppNavigator,
    val gameShellRouter: GameShellRouter,
    val snapshotStore: SnapshotStore,
    val roomTransport: RoomTransport,
    val multiplayerSessionOwner: ProcessMultiplayerSessionOwner,
    val startupRecoveryGate: StartupMultiplayerRecoveryGate,
    val partyOwner: ProcessPartySessionOwner,
    val lifecycle: AppLifecycleCoordinator,
    val localResumeCoordinator: LocalResumeCoordinator,
    val resumeDeletion: ResumeDeletionCoordinator,
    val unfinishedRefreshKey: MutableIntState,
    val homeRecoveryState: MutableState<HomeRecoveryAvailability>,
)

@Composable
private fun AppShellSideEffects(
    runtime: AppShellRuntime,
    backToHome: (AppRoute) -> Unit,
) {
    val visibility by runtime.lifecycle.visibility.collectAsState()
    val multiplayerOwnerState by runtime.multiplayerSessionOwner.state.collectAsState()
    val ownedParty by runtime.partyOwner.session.collectAsState()
    val localResumeBusy by runtime.localResumeCoordinator.busy.collectAsState()
    val deletionState by runtime.resumeDeletion.state.collectAsState()
    val currentRoute = runtime.navigator.currentRoute

    LaunchedEffect(currentRoute) {
        if (currentRoute != AppRoute.Home) runtime.resumeDeletion.invalidate()
    }

    val homeRecovery by rememberAppHomeRecovery(
        currentRoute = currentRoute,
        refreshKey = runtime.unfinishedRefreshKey.intValue,
        visibility = visibility.appVisibility,
        store = runtime.snapshotStore,
        transport = runtime.roomTransport,
        router = runtime.gameShellRouter,
        state = runtime.homeRecoveryState,
    )

    OpenIncomingJoinLink(
        active = !visibility.privateContentCovered,
        ownerIdle = noMultiplayerOwner(multiplayerOwnerState, ownedParty),
        openingRecovery = localResumeBusy,
        deletingRecovery = deletionState.request != null,
        navigator = runtime.navigator,
        router = runtime.gameShellRouter,
    )

    AttemptStartupMultiplayerRecovery(
        recovery = homeRecovery,
        visibility = visibility.appVisibility,
        gate = runtime.startupRecoveryGate,
        canNavigate = {
            permitsStartupMultiplayerRecovery(
                visibility = runtime.lifecycle.visibility.value.appVisibility,
                navigationUntouched = runtime.navigator.permitsStartupRecovery,
                ownerIdle = noMultiplayerOwner(
                    runtime.multiplayerSessionOwner.state.value,
                    runtime.partyOwner.session.value,
                ),
                actionsBlocked = runtime.localResumeCoordinator.busy.value ||
                    runtime.resumeDeletion.state.value.request != null,
            )
        },
        navigate = { info ->
            runtime.gameShellRouter.resumeMultiplayer(
                gameId = info.gameId,
                gameVersion = info.gameVersion,
                displayName = info.displayName,
                selection = info.deletionSelection,
            )?.let(runtime.navigator::openGame)
        },
    )

    SyncOwnedMultiplayerRoute(
        ownedMultiplayerRoute = multiplayerOwnerState.routeOrNull,
        navigator = runtime.navigator,
        gameShellRouter = runtime.gameShellRouter,
        backToHome = backToHome,
    )

    LaunchedEffect(ownedParty) {
        runtime.navigator.setPartySessionActive(ownedParty != null)
    }
}

@Composable
private fun AppDockHeightProvider(
    navBarHeightPx: State<Int>,
    content: @Composable () -> Unit,
) {
    val measuredPx = navBarHeightPx.value
    val navBarHeight = with(LocalDensity.current) {
        if (measuredPx == 0) DefaultDockHeight
        else (measuredPx - WindowInsets.navigationBars.getBottom(this)).coerceAtLeast(0).toDp()
    }
    CompositionLocalProvider(LocalDockHeight provides navBarHeight, content = content)
}

@Composable
private fun AppToastOverlay(
    showBottomDock: Boolean,
    navBarHeightPx: State<Int>,
    toastState: ParlorToastState,
    modifier: Modifier = Modifier,
) {
    val measuredPx = navBarHeightPx.value
    val toastBottomPadding = if (showBottomDock) {
        with(LocalDensity.current) {
            if (measuredPx == 0) DefaultDockHeight
            else (measuredPx - WindowInsets.navigationBars.getBottom(this)).coerceAtLeast(0).toDp()
        }
    } else {
        0.dp
    }
    ParlorToastHost(
        state = toastState,
        modifier = modifier.padding(bottom = toastBottomPadding),
    )
}

@Composable
private fun HomeDeletionDialogHost(
    currentRoute: AppRoute,
    resumeDeletion: ResumeDeletionCoordinator,
) {
    if (currentRoute != AppRoute.Home) return
    val deletionState by resumeDeletion.state.collectAsState()
    val request = deletionState.request
    ResumeDeletionDialog(
        state = deletionState,
        onConfirm = { request?.let(resumeDeletion::confirm) },
        onCancel = { request?.let(resumeDeletion::cancel) },
    )
}

@Composable
private fun AppPartyRoute(
    runtime: AppShellRuntime,
    gameShellRegistry: GameShellRegistry,
    settings: SettingsStore,
    toastState: ParlorToastState,
    inviteUpdateRequiredText: String,
    partyGuarded: Boolean,
    backRequestId: Long,
    onExit: () -> Unit,
) {
    val visibility by runtime.lifecycle.visibility.collectAsState()
    PartyScreen(
        owner = runtime.partyOwner,
        transport = runtime.roomTransport,
        registry = gameShellRegistry,
        settings = settings,
        invitation = runtime.navigator.partyInvitation,
        privateContentCovered = visibility.privateContentCovered,
        backRequest = backRequestId,
        onExit = onExit,
        showAsMainTab = !partyGuarded,
        onJoinGameRoom = { gameId, displayName, code, selection ->
            runtime.resumeDeletion.invalidate()
            runtime.localResumeCoordinator.invalidate()
            val launch = runtime.gameShellRouter
                .joinDiscoveredRoom(gameId, displayName, code, selection)
            if (launch == null) {
                toastState.show(inviteUpdateRequiredText, ParlorToastSeverity.Warning)
            } else {
                runtime.navigator.openGame(launch)
            }
        },
    )
}

@Suppress("LongMethod") // Declarative shell container assembling Nav3 routes and overlays.
@Composable
private fun AppShellContent(
    settings: SettingsStore,
    gameShellRegistry: GameShellRegistry,
    toastState: ParlorToastState,
    homeScrollState: HomeCatalogScrollState,
    effectiveReducedMotion: Boolean,
) {
    val snapshotStore: SnapshotStore = koinInject()
    val roomTransport: RoomTransport = koinInject()
    val multiplayerSessionOwner: ProcessMultiplayerSessionOwner = koinInject()
    val startupRecoveryGate: StartupMultiplayerRecoveryGate = koinInject()
    val partyOwner: ProcessPartySessionOwner = koinInject()
    val lifecycle: AppLifecycleCoordinator = koinInject()
    val gameShellRouter = remember(gameShellRegistry) { GameShellRouter(gameShellRegistry) }
    val appScope: CoroutineScope = rememberCoroutineScope()

    val resumeOpenFailedText = stringResource(Res.string.home_resume_open_failed)
    val inviteUpdateRequiredText = stringResource(Res.string.invite_update_required)
    val resumeDiscardFailedText = stringResource(Res.string.local_resume_failure_discard_failed)

    val initialLaunch = remember {
        multiplayerSessionOwner.state.value.routeOrNull?.let(gameShellRouter::restoreOwned)
    }
    val navigator = remember {
        AppNavigator(initialLaunch, restoreParty = partyOwner.session.value != null)
    }
    val localResumeCoordinator = remember(appScope, snapshotStore, gameShellRouter) {
        LocalResumeCoordinator(
            scope = appScope,
            store = snapshotStore,
            router = gameShellRouter,
        )
    }
    val unfinishedRefreshKey = remember { mutableIntStateOf(0) }
    val resumeDeletion = remember(appScope, snapshotStore, roomTransport, navigator) {
        ResumeDeletionCoordinator(
            scope = appScope,
            store = snapshotStore,
            transport = roomTransport,
            isHome = { navigator.currentRoute == AppRoute.Home },
            onDeleted = { unfinishedRefreshKey.intValue++ },
        )
    }
    val homeRecoveryState = remember {
        mutableStateOf<HomeRecoveryAvailability>(HomeRecoveryAvailability.Loading)
    }
    val runtime = remember(
        navigator,
        gameShellRouter,
        snapshotStore,
        roomTransport,
        multiplayerSessionOwner,
        startupRecoveryGate,
        partyOwner,
        lifecycle,
        localResumeCoordinator,
        resumeDeletion,
    ) {
        AppShellRuntime(
            navigator = navigator,
            gameShellRouter = gameShellRouter,
            snapshotStore = snapshotStore,
            roomTransport = roomTransport,
            multiplayerSessionOwner = multiplayerSessionOwner,
            startupRecoveryGate = startupRecoveryGate,
            partyOwner = partyOwner,
            lifecycle = lifecycle,
            localResumeCoordinator = localResumeCoordinator,
            resumeDeletion = resumeDeletion,
            unfinishedRefreshKey = unfinishedRefreshKey,
            homeRecoveryState = homeRecoveryState,
        )
    }

    val backToHome: (AppRoute) -> Unit = remember(navigator, localResumeCoordinator) {
        { expectedRoute ->
            if (
                navigator.navigateHome(expectedRoute) !=
                AppNavigationMutation.RejectedStaleRoute
            ) {
                localResumeCoordinator.invalidate()
                unfinishedRefreshKey.intValue++
            }
        }
    }

    val requestLocalResume: (SessionId) -> Unit = remember(navigator, localResumeCoordinator) {
        { sessionId ->
            localResumeCoordinator.request(
                sessionId = sessionId,
                currentRoute = { navigator.currentRoute },
                navigate = { destination ->
                    when (destination) {
                        is LocalResumeDestination.Game -> navigator.openGame(destination.launch)
                        is LocalResumeDestination.Recovery -> {
                            navigator.showLocalResumeFailure(destination.sessionId)
                        }
                    }
                },
            )
        }
    }

    AppShellSideEffects(runtime = runtime, backToHome = backToHome)

    val currentRoute = navigator.currentRoute
    val ownedParty by partyOwner.session.collectAsState()
    val localResumeBusy by localResumeCoordinator.busy.collectAsState()
    var gameBackRequest by remember(currentRoute) {
        mutableStateOf(GameShellBackRequest.Initial)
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

    val navBarHeightPx = remember { mutableIntStateOf(0) }
    val homeCallbacks = remember(resumeOpenFailedText, toastState, requestLocalResume) {
        HomeRouteCallbacks(
            resumeFailedText = resumeOpenFailedText,
            toastState = toastState,
            onResumeLocal = requestLocalResume,
            onRefreshRecovery = { unfinishedRefreshKey.intValue++ },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ParlorTheme.colors.surfaceCanvas)
            .dismissKeyboardOnTap(),
    ) {
        AppDockHeightProvider(navBarHeightPx) {
            AppNavDisplay(
                navigator = navigator,
                homeContent = {
                    Box(Modifier.fillMaxSize()) {
                        AppHomeRoute(
                            registry = gameShellRegistry,
                            router = gameShellRouter,
                            catalogScrollState = homeScrollState,
                            recoveryState = homeRecoveryState,
                            deletion = resumeDeletion,
                            navigator = navigator,
                            resumeCoordinator = localResumeCoordinator,
                            callbacks = homeCallbacks,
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
                                        unfinishedRefreshKey.intValue++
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
                            onOpenProfile = {
                                navigator.selectTopLevel(AppTopLevelDestination.Profile)
                            },
                            settings = settings,
                        )
                    }
                },
                profileContent = {
                    Box(Modifier.fillMaxSize()) {
                        ProfileRoute(settings, appScope, gameShellRegistry, Modifier.fillMaxSize())
                    }
                },
                partyContent = {
                    AppPartyRoute(
                        runtime = runtime,
                        gameShellRegistry = gameShellRegistry,
                        settings = settings,
                        toastState = toastState,
                        inviteUpdateRequiredText = inviteUpdateRequiredText,
                        partyGuarded = partyGuarded,
                        backRequestId = gameBackRequest.id,
                        onExit = { backToHome(AppRoute.Party) },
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
                    if (size.height > 0) navBarHeightPx.intValue = size.height
                },
            )
        }
        HomeDeletionDialogHost(currentRoute = currentRoute, resumeDeletion = resumeDeletion)
        AppToastOverlay(
            showBottomDock = showBottomDock,
            navBarHeightPx = navBarHeightPx,
            toastState = toastState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

private data class HomeRouteCallbacks(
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
    recoveryState: State<HomeRecoveryAvailability>,
    deletion: ResumeDeletionCoordinator,
    navigator: AppNavigator,
    resumeCoordinator: LocalResumeCoordinator,
    callbacks: HomeRouteCallbacks,
) {
    val recovery = recoveryState.value
    val deletionState by deletion.state.collectAsState()
    val busy by resumeCoordinator.busy.collectAsState()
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
        recoveryActionsEnabled = !busy && deletionState.request == null,
        onDiscardLocal = { sessionId, label ->
            if (!busy) {
                deletion.request(ResumeDeletionTarget.Local(sessionId), label)
            }
        },
        onDiscardMultiplayer = { label ->
            if (!busy) {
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
private val DefaultDockHeight = 100.dp

private val DefaultPublicMatchSummary: @Composable (PublicMatchOutcome) -> Unit = {
    MatchSummaryShareCard(it)
}

/** Extra scroll clearance for the overlay, excluding the system inset handled by each route. */
internal val LocalDockHeight = compositionLocalOf { DefaultDockHeight }
