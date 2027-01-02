package com.parlor.app.shell.game.sdk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.local_recovery_discard_failed
import com.parlor.app.resources.local_recovery_error_back
import com.parlor.app.resources.local_recovery_error_back_description
import com.parlor.app.resources.local_recovery_error_body
import com.parlor.app.resources.local_recovery_error_discard
import com.parlor.app.resources.local_recovery_error_discard_description
import com.parlor.app.resources.local_recovery_error_eyebrow
import com.parlor.app.resources.local_recovery_error_retry
import com.parlor.app.resources.local_recovery_error_retry_description
import com.parlor.app.resources.local_recovery_error_title
import com.parlor.app.resources.local_recovery_loading
import com.parlor.app.resources.local_recovery_save_failed
import com.parlor.app.resources.room_game_action_failed
import com.parlor.app.resources.room_game_private_cover
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.app.shell.game.GameShellBackRequest
import com.parlor.app.shell.game.GameShellCapabilities
import com.parlor.app.shell.game.GameShellLaunch
import com.parlor.app.shell.game.InvalidGameRouteFallback
import com.parlor.app.shell.game.multiplayer.RoomGameStatus
import com.parlor.app.shell.game.multiplayer.dispatchGameBack
import com.parlor.app.shell.playmode.PlayModePickerScreen
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.result.Result
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InPlaceBackOwner
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorActivityIndicator
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorToastSeverity
import com.parlor.designsystem.components.ParlorToastState
import com.parlor.designsystem.components.ProvideInPlaceBackOwner
import com.parlor.designsystem.components.SessionExitConfirmation
import com.parlor.designsystem.components.SessionExitKind
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.event.GameEvent
import com.parlor.engine.reducer.DefaultReducerContext
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.session.SubmitError
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.engine.state.GameState
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.local.LocalGameFeature
import com.parlor.sdk.local.LocalSessionStartRequest
import com.parlor.sdk.local.LocalTableSession
import com.parlor.sdk.local.RestoredSnapshotEnvelope
import com.parlor.sdk.local.SnapshotRecoveryValidation
import com.parlor.sdk.module.ParlorGamePlugin
import com.parlor.session.PlayMode
import com.parlor.session.SessionController
import com.parlor.session.ViewerContext
import com.parlor.session.party.PartyAwareSession
import com.parlor.session.passandplay.PassAndPlaySessionController
import com.parlor.session.profile.MatchCompletionObserver
import com.parlor.session.profile.publisher
import com.parlor.storage.snapshot.SerializedSnapshotWriter
import com.parlor.storage.snapshot.SnapshotStore
import com.parlor.storage.snapshot.SnapshotWriteStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin
import org.koin.compose.koinInject

private const val LOCAL_PLAY_MODE_KEY = "playMode"
private val RecoveryCardMaxWidth = 560.dp
private val RecoveryIndicatorSize = 32.dp

private sealed interface LocalRecoveryOutcome<S : GameState> {
    data class Restored<S : GameState>(
        val config: SessionConfig,
        val state: S,
        val playMode: PlayMode,
        val playModeTag: String,
    ) : LocalRecoveryOutcome<S>

    data object Failed : LocalRecoveryOutcome<Nothing>
}

private enum class LocalOnlyStep { Picker, Local }

/** Shell flow for a local-only [ParlorGamePlugin] without multiplayer entry modes. */
@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> SdkLocalOnlyShellContent(
    plugin: ParlorGamePlugin<S, A, E>,
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    launch: GameShellLaunch,
    capabilities: GameShellCapabilities,
    presentation: GameCatalogPresentation,
    onExit: () -> Unit,
    backRequest: GameShellBackRequest,
    modifier: Modifier,
) {
    if (launch !is GameShellLaunch.New && launch !is GameShellLaunch.ResumeLocal) {
        InvalidGameRouteFallback(onExit)
        return
    }
    var step by remember(launch) {
        mutableStateOf(if (launch is GameShellLaunch.ResumeLocal) LocalOnlyStep.Local else LocalOnlyStep.Picker)
    }
    var playMode by remember(launch) { mutableStateOf<PlayMode>(PlayMode.PassAndPlay) }
    var activeBack by remember(launch) { mutableStateOf(0L) }
    var handledBack by remember(launch) { mutableStateOf(backRequest.id) }
    LaunchedEffect(backRequest.id) {
        if (backRequest.id != handledBack && backRequest.id > 0L) {
            handledBack = backRequest.id
            if (step == LocalOnlyStep.Local) activeBack = backRequest.id else onExit()
        }
    }
    when (step) {
        LocalOnlyStep.Picker -> PlayModePickerScreen(
            presentation = presentation,
            onModeSelected = { selected ->
                if (step == LocalOnlyStep.Picker && capabilities.supports(selected)) {
                    playMode = selected
                    step = LocalOnlyStep.Local
                }
            },
            onHost = {},
            onJoin = {},
            onBack = onExit,
            capabilities = capabilities,
            supportedPlayerCounts = plugin.definition.supportedPlayerCounts,
            modifier = modifier,
        )
        LocalOnlyStep.Local -> SdkLocalGameHost(
            plugin = plugin,
            localFeature = localFeature,
            hostServices = hostServices,
            resumeSessionId = (launch as? GameShellLaunch.ResumeLocal)?.sessionId,
            playMode = playMode,
            backRequestId = activeBack,
            onExit = onExit,
            modifier = modifier,
        )
    }
}

/**
 * Unified host runtime for any [ParlorGamePlugin] supporting local play.
 *
 * Owns local snapshot recovery, validation, pass-and-play controller wiring,
 * readiness-gate wrapping, serialized auto-persistence, completion recording,
 * and transactional back/exit confirmation.
 */
@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> SdkLocalGameHost(
    plugin: ParlorGamePlugin<S, A, E>,
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    resumeSessionId: SessionId?,
    playMode: PlayMode,
    backRequestId: Long,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (resumeSessionId != null) {
        SdkLocalResumeHost(
            plugin = plugin,
            localFeature = localFeature,
            hostServices = hostServices,
            resumeSessionId = resumeSessionId,
            backRequestId = backRequestId,
            onExit = onExit,
            modifier = modifier,
        )
    } else {
        SdkLocalNewGameHost(
            plugin = plugin,
            localFeature = localFeature,
            hostServices = hostServices,
            playMode = playMode,
            backRequestId = backRequestId,
            onExit = onExit,
            modifier = modifier,
        )
    }
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> SdkLocalResumeHost(
    plugin: ParlorGamePlugin<S, A, E>,
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    resumeSessionId: SessionId,
    backRequestId: Long,
    onExit: () -> Unit,
    modifier: Modifier,
) {
    val snapshotStore: SnapshotStore = koinInject()
    val toastState = LocalParlorToastState.current
    val discardFailedText = stringResource(Res.string.local_recovery_discard_failed)
    val recoveryScope = rememberCoroutineScope()
    var recoveryAttempt by remember(resumeSessionId) { mutableStateOf(0) }
    var discardInFlight by remember(resumeSessionId) { mutableStateOf(false) }

    val outcome by produceState<LocalRecoveryOutcome<S>?>(
        initialValue = null,
        resumeSessionId,
        recoveryAttempt,
    ) {
        value = null
        value = loadAndValidateLocalSnapshot(
            snapshotStore = snapshotStore,
            definition = plugin.definition,
            localFeature = localFeature,
            hostServices = hostServices,
            sessionId = resumeSessionId,
        )
    }

    var activeBack by remember(resumeSessionId) { mutableStateOf(0L) }
    var handledBack by remember(resumeSessionId) { mutableStateOf(backRequestId) }
    LaunchedEffect(backRequestId) {
        if (backRequestId != handledBack && backRequestId > 0L) {
            handledBack = backRequestId
            if (outcome is LocalRecoveryOutcome.Restored) {
                activeBack = backRequestId
            } else if (!discardInFlight) {
                onExit()
            }
        }
    }

    when (val current = outcome) {
        null -> LocalRecoveryLoadingScreen(modifier)
        is LocalRecoveryOutcome.Failed -> LocalRecoveryErrorScreen(
            onRetry = { if (!discardInFlight) recoveryAttempt++ },
            onDiscard = {
                if (!discardInFlight) {
                    discardInFlight = true
                    recoveryScope.launch {
                        val deleted = try {
                            snapshotStore.delete(resumeSessionId) is Result.Success
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                            false
                        }
                        if (deleted) {
                            onExit()
                        } else {
                            discardInFlight = false
                            toastState.show(discardFailedText, ParlorToastSeverity.Danger)
                        }
                    }
                }
            },
            onBack = onExit,
            actionsEnabled = !discardInFlight,
            modifier = modifier,
        )
        is LocalRecoveryOutcome.Restored -> SdkLocalTableHost(
            plugin = plugin,
            localFeature = localFeature,
            hostServices = hostServices,
            launch = LocalTableLaunch(
                config = current.config,
                initialState = current.state,
                playMode = current.playMode,
                playModeTag = current.playModeTag,
            ),
            backRequestId = activeBack,
            onExit = onExit,
            modifier = modifier,
        )
    }
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> SdkLocalNewGameHost(
    plugin: ParlorGamePlugin<S, A, E>,
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    playMode: PlayMode,
    backRequestId: Long,
    onExit: () -> Unit,
    modifier: Modifier,
) {
    var startRequest by remember(plugin.definition.id, playMode) {
        mutableStateOf<LocalSessionStartRequest<S>?>(null)
    }
    val setupBack = remember(plugin.definition.id, playMode) { InPlaceBackOwner() }
    var activeBack by remember(plugin.definition.id, playMode) { mutableStateOf(0L) }
    var handledBack by remember(plugin.definition.id, playMode) { mutableStateOf(backRequestId) }
    LaunchedEffect(backRequestId) {
        if (backRequestId != handledBack && backRequestId > 0L) {
            handledBack = backRequestId
            if (startRequest != null) {
                activeBack = backRequestId
            } else if (!setupBack.handleBack()) {
                onExit()
            }
        }
    }
    val started = startRequest
    if (started == null) {
        ProvideInPlaceBackOwner(setupBack) {
            localFeature.Setup(
                host = hostServices,
                onStart = { request -> if (startRequest == null) startRequest = request },
                onBack = onExit,
                modifier = modifier,
            )
        }
    } else {
        SdkLocalTableHost(
            plugin = plugin,
            localFeature = localFeature,
            hostServices = hostServices,
            launch = LocalTableLaunch(
                config = started.config,
                initialState = started.initialState,
                playMode = playMode,
                playModeTag = started.playModeTag,
            ),
            backRequestId = activeBack,
            onExit = onExit,
            modifier = modifier,
        )
    }
}

private data class LocalTableLaunch<S : GameState>(
    val config: SessionConfig,
    val initialState: S,
    val playMode: PlayMode,
    val playModeTag: String,
)

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> SdkLocalTableHost(
    plugin: ParlorGamePlugin<S, A, E>,
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    launch: LocalTableLaunch<S>,
    backRequestId: Long,
    onExit: () -> Unit,
    modifier: Modifier,
) {
    val config = launch.config
    val snapshotStore: SnapshotStore = koinInject()
    val scope = rememberCoroutineScope()
    val handle = rememberLocalTableSession(
        plugin, localFeature, hostServices, config, launch.initialState, launch.playMode, scope,
    )
    val raw = handle.raw
    val session = handle.session
    val actionCoordinator = remember(session, scope) { LocalTableActionCoordinator(scope, session) }
    val snapshotWriter = remember(config, plugin, localFeature, snapshotStore, launch.playModeTag) {
        createLocalSnapshotWriter(plugin, localFeature, hostServices, snapshotStore, config, launch.playModeTag)
    }
    val snapshotWriteFailed = rememberSnapshotWriteFailed(snapshotWriter)
    val toastState = LocalParlorToastState.current
    val saveFailedText = stringResource(Res.string.local_recovery_save_failed)
    LocalTableSideEffects(raw, snapshotWriter, actionCoordinator, saveFailedText)

    val inPlaceBack = remember(config.sessionId) { InPlaceBackOwner() }
    var exitInFlight by remember(config.sessionId) { mutableStateOf(false) }
    var confirmExit by remember(config.sessionId) { mutableStateOf(false) }
    var handledBack by remember(config.sessionId) { mutableStateOf(backRequestId) }
    val exitAfterFlush: () -> Unit = {
        if (!exitInFlight) {
            exitInFlight = true
            scope.launch {
                val exited = flushAndCloseLocalSession(
                    actionCoordinator = actionCoordinator,
                    raw = raw,
                    snapshotWriter = snapshotWriter,
                    localFeature = localFeature,
                    handle = handle,
                    toastState = toastState,
                    saveFailedText = saveFailedText,
                )
                if (exited) {
                    onExit()
                } else {
                    confirmExit = false
                    exitInFlight = false
                }
            }
        }
    }
    val requestExit: () -> Unit = {
        if (!exitInFlight) {
            if (localFeature.isTerminal(raw.canonicalState.value)) {
                exitAfterFlush()
            } else {
                confirmExit = true
            }
        }
    }
    LaunchedEffect(backRequestId) {
        if (backRequestId != handledBack && backRequestId > 0L) {
            handledBack = backRequestId
            if (!hostServices.currentVisibility().privateContentCovered) {
                dispatchGameBack(
                    backRequestId, exitInFlight, confirmExit,
                    { confirmExit = false }, inPlaceBack::handleBack, requestExit,
                )
            }
        }
    }
    val controls = LocalExitControls(
        exitInFlight = exitInFlight,
        confirmExit = confirmExit,
        inPlaceBack = inPlaceBack,
        onDismissExit = { if (!exitInFlight) confirmExit = false },
        onRequestExit = requestExit,
        onConfirmExit = exitAfterFlush,
    )
    SdkLocalTableSurface(
        localFeature = localFeature,
        hostServices = hostServices,
        session = session,
        actionCoordinator = actionCoordinator,
        sessionId = config.sessionId.raw,
        snapshotWriteFailed = snapshotWriteFailed,
        onRetrySnapshotWrite = {
            scope.launch {
                if (!persistCurrentSnapshot(snapshotWriter, raw.canonicalState.value)) {
                    toastState.show(saveFailedText, ParlorToastSeverity.Danger)
                }
            }
        },
        controls = controls,
        modifier = modifier,
    )
}

@Composable
private fun <S : GameState> rememberSnapshotWriteFailed(snapshotWriter: SerializedSnapshotWriter<S>): Boolean {
    val failedFlow = remember(snapshotWriter) {
        snapshotWriter.status
            .map { it is SnapshotWriteStatus.Failed }
            .distinctUntilChanged()
    }
    val failed by failedFlow.collectAsState(
        initial = snapshotWriter.status.value is SnapshotWriteStatus.Failed,
    )
    return failed
}

private suspend fun <S : GameState, A : GameAction, E : GameEvent> flushAndCloseLocalSession(
    actionCoordinator: LocalTableActionCoordinator<S, A, E>,
    raw: PassAndPlaySessionController<S, A, E>,
    snapshotWriter: SerializedSnapshotWriter<S>,
    localFeature: LocalGameFeature<S, A, E>,
    handle: LocalSessionHandle<S, A, E>,
    toastState: ParlorToastState,
    saveFailedText: String,
): Boolean {
    val (currentState, persisted) = actionCoordinator.mutex.withLock {
        val state = raw.canonicalState.value
        state to persistCurrentSnapshot(snapshotWriter, state)
    }
    if (persisted || localFeature.isTerminal(currentState)) {
        if (!persisted) {
            toastState.show(saveFailedText, ParlorToastSeverity.Warning)
        }
        handle.closeOnce()
        return true
    }
    toastState.show(saveFailedText, ParlorToastSeverity.Danger)
    return false
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> LocalTableSideEffects(
    raw: PassAndPlaySessionController<S, A, E>,
    snapshotWriter: SerializedSnapshotWriter<S>,
    actionCoordinator: LocalTableActionCoordinator<S, A, E>,
    saveFailedText: String,
) {
    val toastState = LocalParlorToastState.current
    val actionFailedText = stringResource(Res.string.room_game_action_failed)
    LaunchedEffect(raw.canonicalState, snapshotWriter) {
        raw.canonicalState.collect { state -> snapshotWriter.persist(state) }
    }
    LaunchedEffect(snapshotWriter, saveFailedText) {
        snapshotWriter.status.collect { status ->
            if (status is SnapshotWriteStatus.Failed) {
                toastState.show(saveFailedText, ParlorToastSeverity.Danger)
            }
        }
    }
    LaunchedEffect(actionCoordinator, actionFailedText) {
        actionCoordinator.failure.collect { error ->
            if (error != null) {
                toastState.show(actionFailedText, ParlorToastSeverity.Warning)
                actionCoordinator.acknowledgeFailure(error)
            }
        }
    }
}

private class LocalTableActionCoordinator<S : GameState, A : GameAction, E : GameEvent>(
    private val scope: CoroutineScope,
    private val session: SessionController<S, A, E>,
) {
    val mutex = Mutex()
    private val actionReserved = MutableStateFlow(false)
    private val _failure = MutableStateFlow<SubmitError?>(null)
    val failure = _failure.asStateFlow()

    fun trySubmit(action: A, allowed: () -> Boolean) {
        if (!allowed() || !actionReserved.compareAndSet(false, true)) return
        val job = scope.launch {
            mutex.withLock {
                if (!allowed()) return@withLock
                val result = try {
                    session.submit(action)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    Result.Failure(SubmitError.SessionClosed)
                }
                if (result is Result.Failure) {
                    _failure.value = result.error
                }
            }
        }
        job.invokeOnCompletion { actionReserved.value = false }
    }

    fun setActiveViewer(viewerId: PlayerId?, allowed: () -> Boolean) {
        if (!allowed()) return
        scope.launch {
            mutex.withLock {
                if (!allowed()) return@withLock
                try {
                    session.setActiveViewer(
                        if (viewerId == null) ViewerContext.Public else ViewerContext.Player(viewerId),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    // Viewer changes are UI-scoped transitions; avoid crashing composition.
                }
            }
        }
    }

    fun acknowledgeFailure(error: SubmitError) {
        _failure.compareAndSet(error, null)
    }
}

private suspend fun <S : GameState> persistCurrentSnapshot(
    snapshotWriter: SerializedSnapshotWriter<S>,
    state: S,
): Boolean = try {
    snapshotWriter.persist(state) is Result.Success
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
    false
}

private class LocalSessionHandle<S : GameState, A : GameAction, E : GameEvent>(
    val sessionScope: CoroutineScope,
    val raw: PassAndPlaySessionController<S, A, E>,
    val session: SessionController<S, A, E>,
) {
    private val closed = MutableStateFlow(false)

    suspend fun closeOnce() {
        if (!closed.compareAndSet(false, true)) return
        try {
            session.close()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // Session teardown should not block leaving a local table.
        } finally {
            sessionScope.cancel()
        }
    }

    fun dispose() {
        if (!closed.compareAndSet(false, true)) return
        val handler = CoroutineExceptionHandler { _, _ -> }
        CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + handler).launch {
            try {
                session.close()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                // Disposal teardown cannot propagate uncaught errors to composition.
            } finally {
                sessionScope.cancel()
            }
        }
    }
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> rememberLocalTableSession(
    plugin: ParlorGamePlugin<S, A, E>,
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    config: SessionConfig,
    initialState: S,
    playMode: PlayMode,
    scope: CoroutineScope,
): LocalSessionHandle<S, A, E> {
    val completionObserver = getKoin().getOrNull<MatchCompletionObserver>()
    val handle = remember(config, initialState, playMode) {
        val sessionScope = CoroutineScope(
            scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]),
        )
        val raw = PassAndPlaySessionController(
            definition = plugin.definition,
            config = config,
            restoredState = initialState,
            reducerContext = DefaultReducerContext(
                clock = hostServices.clock,
                random = RandomSource.seeded(config.randomSeed),
            ),
            scope = sessionScope,
            publishCompletion = completionObserver?.publisher(plugin.definition, config.sessionId),
        )
        val session: SessionController<S, A, E> = localFeature.readinessPolicy?.let { policy ->
            PartyAwareSession(
                delegate = raw,
                playMode = playMode,
                gate = policy.asPartyReadinessGate(),
            )
        } ?: raw
        LocalSessionHandle(
            sessionScope = sessionScope,
            raw = raw,
            session = session,
        )
    }
    DisposableEffect(handle) {
        onDispose { handle.dispose() }
    }
    return handle
}

private data class LocalExitControls(
    val exitInFlight: Boolean,
    val confirmExit: Boolean,
    val inPlaceBack: InPlaceBackOwner,
    val onDismissExit: () -> Unit,
    val onRequestExit: () -> Unit,
    val onConfirmExit: () -> Unit,
)

private data class LocalProjectionPair<S : GameState>(
    val viewerState: S,
    val hostState: S,
)

@Suppress("LongParameterList")
@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> SdkLocalTableSurface(
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    session: SessionController<S, A, E>,
    actionCoordinator: LocalTableActionCoordinator<S, A, E>,
    sessionId: String,
    snapshotWriteFailed: Boolean,
    onRetrySnapshotWrite: () -> Unit,
    controls: LocalExitControls,
    modifier: Modifier,
) {
    val visibility by hostServices.visibility.collectAsState()
    val composedPrivacyEpoch = visibility.privacyEpoch
    val active = remember(session) { MutableStateFlow(true) }
    DisposableEffect(active) { onDispose { active.value = false } }
    val interactionAllowed = {
        isLocalTableInteractionAllowed(
            hostServices = hostServices,
            active = active,
            exitInFlight = controls.exitInFlight,
            composedPrivacyEpoch = composedPrivacyEpoch,
        )
    }
    LaunchedEffect(session, visibility.privateContentCovered, visibility.privacyEpoch) {
        if (visibility.privateContentCovered) {
            actionCoordinator.mutex.withLock {
                session.setActiveViewer(ViewerContext.Public)
            }
        }
    }
    val activeViewerContext by session.activeViewer.collectAsState()
    val activeViewerId: PlayerId? = (activeViewerContext as? ViewerContext.Player)?.id
    val hostFlow = remember(session) { requireNotNull(session.hostState) }
    val viewerFlow = remember(session, activeViewerId) {
        if (activeViewerId != null) session.privateStateFor(activeViewerId) else session.publicState
    }
    val projectionFlow = remember(viewerFlow, hostFlow) {
        combine(viewerFlow, hostFlow) { viewer, host ->
            LocalProjectionPair(viewer.state, host.state)
        }.distinctUntilChanged()
    }
    val projectionsState = remember(viewerFlow, hostFlow) {
        mutableStateOf(LocalProjectionPair(viewerFlow.value.state, hostFlow.value.state))
    }
    LaunchedEffect(projectionFlow) {
        projectionFlow.collect { projectionsState.value = it }
    }
    val projections = projectionsState.value
    val tableSession = LocalTableSession<S, A>(
        state = projections.viewerState,
        hostState = projections.hostState,
        activeViewer = activeViewerId,
        enabled = !controls.exitInFlight,
        privacyEpoch = visibility.privacyEpoch,
        isForeground = visibility.isForeground && !visibility.privateContentCovered,
        sessionId = sessionId,
        snapshotWriteFailed = snapshotWriteFailed,
        onRetrySnapshotWrite = { if (!controls.exitInFlight) onRetrySnapshotWrite() },
        onAction = { action -> actionCoordinator.trySubmit(action, interactionAllowed) },
        onSetActiveViewer = { viewerId -> actionCoordinator.setActiveViewer(viewerId, interactionAllowed) },
        onLeave = controls.onRequestExit,
        host = hostServices,
    )
    ProvideInPlaceBackOwner(controls.inPlaceBack) {
        when {
            visibility.privateContentCovered -> RoomGameStatus(
                title = stringResource(Res.string.room_game_private_cover),
                onLeave = controls.onRequestExit,
                modifier = modifier,
                enabled = !controls.exitInFlight,
            )
            controls.confirmExit -> SessionExitConfirmation(
                kind = SessionExitKind.Local,
                onStay = controls.onDismissExit,
                onExit = controls.onConfirmExit,
                exitInFlight = controls.exitInFlight,
                destructive = false,
                modifier = modifier,
            )
            else -> localFeature.Table(session = tableSession, modifier = modifier)
        }
    }
}

private fun isLocalTableInteractionAllowed(
    hostServices: SdkHostServices,
    active: MutableStateFlow<Boolean>,
    exitInFlight: Boolean,
    composedPrivacyEpoch: Long,
): Boolean {
    if (exitInFlight || !active.value) return false
    val current = hostServices.currentVisibility()
    return current.isForeground &&
        !current.privateContentCovered &&
        current.privacyEpoch == composedPrivacyEpoch
}

private fun <S : GameState, A : GameAction, E : GameEvent> createLocalSnapshotWriter(
    plugin: ParlorGamePlugin<S, A, E>,
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    snapshotStore: SnapshotStore,
    config: SessionConfig,
    playModeTag: String,
): SerializedSnapshotWriter<S> {
    val codec = plugin.definition.snapshotCodec()
    val engineVersion = localFeature.snapshotEngineSemVer
    return SerializedSnapshotWriter(
        store = snapshotStore,
        sessionId = config.sessionId,
        snapshotFor = { state ->
            val metadata = buildMap {
                put(LOCAL_PLAY_MODE_KEY, playModeTag)
                putAll(localFeature.snapshotMetadata(state, config))
            }
            GameSnapshot(
                sessionId = config.sessionId,
                gameId = plugin.definition.id,
                engineVersion = engineVersion,
                createdAt = hostServices.clock.now(),
                phaseId = state.phase.id,
                payload = codec.encode(state),
                metadata = metadata,
            )
        },
        isCompleted = { state ->
            localFeature.isTerminal(state) ||
                plugin.definition.completedOutcome(state, localSeat = null) != null ||
                plugin.multiplayer?.isCompleted(state) == true ||
                plugin.multiplayer?.isAborted(state) == true
        },
    )
}

@Suppress("UNCHECKED_CAST")
private suspend fun <S : GameState, A : GameAction, E : GameEvent> loadAndValidateLocalSnapshot(
    snapshotStore: SnapshotStore,
    definition: GameDefinition<S, A, E>,
    localFeature: LocalGameFeature<S, A, E>,
    hostServices: SdkHostServices,
    sessionId: SessionId,
): LocalRecoveryOutcome<S> {
    val failed = LocalRecoveryOutcome.Failed as LocalRecoveryOutcome<S>
    val loaded = try {
        snapshotStore.load(sessionId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
        return failed
    }
    val snapshot = (loaded as? Result.Success)?.data ?: return failed
    val expectedVersion = localFeature.snapshotEngineSemVer
    val versionValid = snapshot.gameId == definition.id &&
        snapshot.engineVersion.major == localFeature.snapshotEngineVersion &&
        snapshot.engineVersion <= expectedVersion
    val persistedPlayMode = snapshot.metadata[LOCAL_PLAY_MODE_KEY]
    if (!versionValid || !localFeature.supportsLocalPlayMode(persistedPlayMode)) return failed

    val decoded = try {
        definition.snapshotCodec().decode(snapshot.payload)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
        return failed
    }

    val validation = try {
        localFeature.validateRestoredSnapshot(
            envelope = RestoredSnapshotEnvelope(snapshot = snapshot, state = decoded),
            host = hostServices,
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
        return failed
    }

    return when (validation) {
        is SnapshotRecoveryValidation.Valid -> LocalRecoveryOutcome.Restored(
            config = validation.config,
            state = validation.state,
            playMode = if (persistedPlayMode == LocalSessionStartRequest.SOLO_TAG) PlayMode.Solo else PlayMode.PassAndPlay,
            playModeTag = persistedPlayMode ?: LocalSessionStartRequest.PASS_AND_PLAY_TAG,
        )
        is SnapshotRecoveryValidation.Incompatible -> failed
    }
}

@Composable
private fun LocalRecoveryLoadingScreen(modifier: Modifier) {
    LibrarySurface(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .widthIn(max = RecoveryCardMaxWidth)
                    .parlorSafeContentPadding(ParlorTheme.spacing.l),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            ) {
                ParlorActivityIndicator(modifier = Modifier.size(RecoveryIndicatorSize))
                Text(
                    text = stringResource(Res.string.local_recovery_loading),
                    style = ParlorTheme.typography.bodyLarge,
                    color = ParlorTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun LocalRecoveryErrorScreen(
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    onBack: () -> Unit,
    actionsEnabled: Boolean,
    modifier: Modifier,
) {
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .widthIn(max = RecoveryCardMaxWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .parlorSafeContentPadding(ParlorTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ParlorCard(modifier = Modifier.fillMaxWidth(), hero = true) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EyebrowLabel(
                            text = stringResource(Res.string.local_recovery_error_eyebrow),
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(Res.string.local_recovery_error_title),
                            style = ParlorTheme.typography.displayMedium,
                            color = ParlorTheme.colors.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics {
                                heading()
                                liveRegion = LiveRegionMode.Polite
                            },
                        )
                        Text(
                            text = stringResource(Res.string.local_recovery_error_body),
                            style = ParlorTheme.typography.bodyMedium,
                            color = ParlorTheme.colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                ParlorButton(
                    label = stringResource(Res.string.local_recovery_error_retry),
                    contentDescription = stringResource(Res.string.local_recovery_error_retry_description),
                    onClick = onRetry,
                    enabled = actionsEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ParlorButtonVariant.Primary,
                )
                ParlorButton(
                    label = stringResource(Res.string.local_recovery_error_discard),
                    contentDescription = stringResource(Res.string.local_recovery_error_discard_description),
                    onClick = onDiscard,
                    enabled = actionsEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ParlorButtonVariant.Destructive,
                )
                ParlorButton(
                    label = stringResource(Res.string.local_recovery_error_back),
                    contentDescription = stringResource(Res.string.local_recovery_error_back_description),
                    onClick = onBack,
                    enabled = actionsEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ParlorButtonVariant.Secondary,
                )
            }
        }
    }
}
