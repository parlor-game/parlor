package com.parlor.games.whodunit.ui.flow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.parlor.content.schema.CaseSummary
import com.parlor.content.validation.PayloadValidator
import com.parlor.content.validation.ValidatedCase
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.result.DataError
import com.parlor.core.result.Result
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.CandleFlame
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorIconButtonVariant
import com.parlor.designsystem.components.SessionExitOverlay
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ForceDarkStatusBar
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.WhodunitPlayModePolicy
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.content.WhodunitContentIdentity
import com.parlor.games.whodunit.content.WhodunitPacks
import com.parlor.games.whodunit.content.contentIdentity
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.modes.ClassicVoteMode
import com.parlor.games.whodunit.domain.modes.EliminationMode
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.reducer.WhodunitReducer
import com.parlor.games.whodunit.domain.reducer.WhodunitReducerContext
import com.parlor.games.whodunit.domain.state.VoteState
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.domain.state.WhodunitStateValidator
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.pause_open_description
import com.parlor.games.whodunit.resources.peer_paused_body
import com.parlor.games.whodunit.resources.peer_paused_eyebrow
import com.parlor.games.whodunit.resources.summary_game_title
import com.parlor.games.whodunit.resources.whodunit_data_error_corrupted
import com.parlor.games.whodunit.resources.whodunit_data_error_disk_full
import com.parlor.games.whodunit.resources.whodunit_data_error_io
import com.parlor.games.whodunit.resources.whodunit_data_error_not_found
import com.parlor.games.whodunit.resources.whodunit_data_error_permission_denied
import com.parlor.games.whodunit.resources.whodunit_data_error_unknown
import com.parlor.games.whodunit.resources.whodunit_error_back
import com.parlor.games.whodunit.resources.whodunit_error_back_description
import com.parlor.games.whodunit.resources.whodunit_error_eyebrow
import com.parlor.games.whodunit.resources.whodunit_error_title
import com.parlor.games.whodunit.resources.whodunit_loading_eyebrow
import com.parlor.games.whodunit.resources.whodunit_pack_collection
import com.parlor.games.whodunit.resources.whodunit_unsupported_mode_body
import com.parlor.games.whodunit.resources.whodunit_unsupported_mode_eyebrow
import com.parlor.games.whodunit.resources.whodunit_unsupported_mode_title
import com.parlor.games.whodunit.snapshot.WHODUNIT_SNAPSHOT_ENGINE_VERSION
import com.parlor.games.whodunit.ui.screens.safety.PauseOverlay
import com.parlor.games.whodunit.ui.screens.setup.ModeSelectionScreen
import com.parlor.games.whodunit.ui.screens.setup.PlayerCountDisplayStrategy
import com.parlor.games.whodunit.ui.screens.setup.PlayerCountScreen
import com.parlor.games.whodunit.ui.screens.setup.PlayerEntryScreen
import com.parlor.games.whodunit.ui.screens.setup.WhodunitCasePickerScreen
import com.parlor.sdk.host.ContentPackOption
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.local.LocalSessionStartRequest
import com.parlor.sdk.multiplayer.GameLobbySelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal const val WHODUNIT_PLAY_MODE_KEY: String = "playMode"
internal const val WHODUNIT_CASE_VERSION_KEY: String = "caseVersion"
internal const val WHODUNIT_CASE_DIGEST_KEY: String = "caseDigest"

/** Pure gameplay table container shared by local pass-and-play and multiplayer. */
@Composable
internal fun WhodunitGameTable(
    state: WhodunitState,
    viewer: WhodunitViewer,
    definition: WhodunitDefinition,
    payloadValidator: PayloadValidator<WhodunitCase>,
    host: SdkHostServices,
    onAction: (WhodunitAction) -> Unit,
    onSetActiveViewer: (PlayerId?) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    setupSeed: Long? = null,
    returnToParty: Boolean = false,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnAction by rememberUpdatedState(onAction)
    val dispatchAction = remember {
        { action: WhodunitAction -> if (latestEnabled) latestOnAction(action) }
    }
    val caseId = state.public.caseId
    val cachedCase = remember(definition, caseId) { definition.validatedCaseFor(caseId) }
    val loadedCaseResult by produceState<Result<ValidatedCase<WhodunitCase>, DataError>?>(
        initialValue = cachedCase?.let { Result.Success(it) },
        key1 = caseId,
        key2 = host,
    ) {
        if (cachedCase != null) {
            value = Result.Success(cachedCase)
        } else {
            val loaded = host.caseCatalog.loadCase(caseId, payloadValidator)
            if (loaded is Result.Success) definition.registerValidatedCase(loaded.data)
            value = loaded
        }
    }

    val loadedCase = when (val result = loadedCaseResult) {
        null -> {
            LoadingScreen(modifier)
            return
        }
        is Result.Failure -> {
            ErrorScreen(error = result.error, onBack = onLeave, modifier = modifier)
            return
        }
        is Result.Success -> result.data
    }

    if (!viewer.isMultiDevice && state.phase == WhodunitPhase.Setup && setupSeed != null) {
        LaunchedEffect(state.phase, setupSeed, enabled) {
            if (enabled) onAction(WhodunitAction.AssignRoles(setupSeed))
        }
    }

    if (state.public.paused) {
        if (viewer.isHost) {
            PauseOverlay(
                onResume = { dispatchAction(WhodunitAction.Resume) },
                onResumeLater = onLeave.takeIf { !viewer.isMultiDevice },
                onEndNow = {
                    if (!viewer.isMultiDevice) {
                        dispatchAction(WhodunitAction.EndGameEarly(withReveal = false))
                    } else {
                        onLeave()
                    }
                },
                modifier = modifier.fillMaxSize(),
                confirmEnd = !viewer.isMultiDevice,
            )
        } else {
            PeerHostPausedBanner(modifier = modifier.fillMaxSize())
        }
    } else {
        val showPause = viewer.isHost &&
            state.phase is WhodunitPhase.Round &&
            state.public.voteState !is VoteState.Collecting
        SessionExitOverlay(
            title = stringResource(Res.string.summary_game_title),
            visible = state.phase !is WhodunitPhase.PostGame || !viewer.isHost,
            onClick = onLeave,
            trailing = if (showPause) {
                { PauseAffordance(onPause = { dispatchAction(WhodunitAction.Pause) }) }
            } else {
                null
            },
            modifier = modifier.fillMaxSize(),
        ) {
            when (viewer) {
                is WhodunitViewer.MultiDevice -> if (viewer.isHost) {
                    HostPhaseRouter(
                        viewer = viewer,
                        state = state,
                        case = loadedCase,
                        onAction = dispatchAction,
                        onSetActiveViewer = onSetActiveViewer,
                        onBackToLibrary = onLeave,
                        enabled = enabled,
                        privacyEpoch = privacyEpoch,
                        returnToParty = returnToParty,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    PeerPhaseRouter(
                        viewer = viewer,
                        state = state,
                        payload = loadedCase.payload,
                        onAction = dispatchAction,
                        caseLanguage = loadedCase.envelope.language,
                        enabled = enabled,
                        privacyEpoch = privacyEpoch,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                WhodunitViewer.PassAndPlay -> HostPhaseRouter(
                    viewer = viewer,
                    state = state,
                    case = loadedCase,
                    onAction = dispatchAction,
                    onSetActiveViewer = onSetActiveViewer,
                    onBackToLibrary = onLeave,
                    enabled = enabled,
                    privacyEpoch = privacyEpoch,
                    returnToParty = false,
                    modifier = Modifier.fillMaxSize(),
                )
                WhodunitViewer.Unsupported -> UnsupportedLocalPlayModeScreen(
                    onBack = onLeave,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun PauseAffordance(
    onPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ParlorIconButton(
        icon = ParlorIcons.Pause,
        contentDescription = stringResource(Res.string.pause_open_description),
        onClick = onPause,
        modifier = modifier,
        variant = ParlorIconButtonVariant.Ghost,
        tint = ParlorTheme.colors.accentEmber,
    )
}

// ================================================================ Setup flows ==

/** Local pass-and-play setup: Case → Mode → Player Count → Player Names. */
@Composable
internal fun WhodunitLocalSetupFlow(
    definition: WhodunitDefinition,
    payloadValidator: PayloadValidator<WhodunitCase>,
    host: SdkHostServices,
    onStart: (LocalSessionStartRequest<WhodunitState>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var pickedCaseId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedModeRaw by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPlayerCount by rememberSaveable { mutableStateOf<Int?>(null) }
    var startError by remember { mutableStateOf<DataError?>(null) }
    var starting by remember { mutableStateOf(false) }

    val cachedCase = remember(definition, pickedCaseId) {
        pickedCaseId?.let { definition.validatedCaseFor(CaseId(it)) }
    }
    val loadedCaseResult by produceState<Result<ValidatedCase<WhodunitCase>, DataError>?>(
        initialValue = cachedCase?.let { Result.Success(it) },
        key1 = pickedCaseId,
        key2 = host,
    ) {
        val id = pickedCaseId
        value = when {
            id == null -> null
            cachedCase != null -> Result.Success(cachedCase)
            else -> host.caseCatalog.loadCase(CaseId(id), payloadValidator).also { result ->
                if (result is Result.Success) definition.registerValidatedCase(result.data)
            }
        }
    }

    InPlaceBackHandler(enabled = pickedCaseId != null && !starting) {
        when {
            selectedPlayerCount != null -> selectedPlayerCount = null
            selectedModeRaw != null -> selectedModeRaw = null
            else -> pickedCaseId = null
        }
        startError = null
    }

    when {
        startError != null -> ErrorScreen(
            error = checkNotNull(startError),
            onBack = {
                startError = null
                onBack()
            },
            modifier = modifier,
        )
        pickedCaseId == null -> WhodunitPackPicker(
            host = host,
            onCasePicked = { summary ->
                pickedCaseId = summary.caseId
                selectedModeRaw = null
                selectedPlayerCount = null
            },
            onBack = onBack,
            modifier = modifier,
        )
        loadedCaseResult == null || starting -> LoadingScreen(modifier)
        loadedCaseResult is Result.Failure -> ErrorScreen(
            error = (loadedCaseResult as Result.Failure).error,
            onBack = {
                pickedCaseId = null
                selectedModeRaw = null
                selectedPlayerCount = null
            },
            modifier = modifier,
        )
        selectedModeRaw == null -> {
            val loadedCase = (loadedCaseResult as Result.Success).data
            ModeSelectionScreen(
                onModeSelected = { mode ->
                    selectedModeRaw = mode.raw
                    selectedPlayerCount = null
                },
                onBack = {
                    pickedCaseId = null
                    selectedModeRaw = null
                    selectedPlayerCount = null
                },
                caseSupportedModes = loadedCase.envelope.supportedModes,
                caseSupportedPlayerCounts = loadedCase.envelope.supportedPlayerCounts.toIntRange(),
                modifier = modifier,
            )
        }
        selectedPlayerCount == null -> {
            val loadedCase = (loadedCaseResult as Result.Success).data
            val selectedMode = ModeId(checkNotNull(selectedModeRaw))
            val moduleRange = when (selectedMode) {
                WhodunitIds.ClassicVoteModeId -> ClassicVoteMode.supportedPlayerCounts
                WhodunitIds.EliminationModeId -> EliminationMode.supportedPlayerCounts
                else -> DEFAULT_PLAYER_RANGE
            }
            val caseRange = loadedCase.envelope.supportedPlayerCounts.toIntRange()
            val effective = maxOf(moduleRange.first, caseRange.first)..minOf(moduleRange.last, caseRange.last)
            PlayerCountScreen(
                moduleRange = moduleRange,
                caseSupportedRange = effective,
                displayStrategy = PlayerCountDisplayStrategy.HideUnsupported,
                onCountSelected = { count -> selectedPlayerCount = count },
                onBack = { selectedModeRaw = null },
                modifier = modifier,
            )
        }
        else -> {
            val loadedCase = (loadedCaseResult as Result.Success).data
            val selectedMode = ModeId(checkNotNull(selectedModeRaw))
            val selectedCount = checkNotNull(selectedPlayerCount)
            PlayerEntryScreen(
                playerCount = selectedCount,
                onConfirm = { names ->
                    if (!starting) {
                        starting = true
                        scope.launch {
                            val request = buildLocalStartRequest(
                                definition = definition,
                                loadedCase = loadedCase,
                                selectedMode = selectedMode,
                                names = names,
                                host = host,
                            )
                            if (request == null) {
                                starting = false
                                startError = DataError.IoError("content history unavailable")
                            } else {
                                onStart(request)
                            }
                        }
                    }
                },
                onBack = { selectedPlayerCount = null },
                modifier = modifier,
            )
        }
    }
}

private suspend fun buildLocalStartRequest(
    definition: WhodunitDefinition,
    loadedCase: ValidatedCase<WhodunitCase>,
    selectedMode: ModeId,
    names: List<String>,
    host: SdkHostServices,
): LocalSessionStartRequest<WhodunitState>? {
    val pack = WhodunitPacks.resolve() ?: return null
    val caseId = loadedCase.envelope.caseId
    if (pack.ordinal(caseId) == null || !host.contentPacks.record(pack, caseId)) {
        return null
    }
    definition.registerValidatedCase(loadedCase)
    val players = names.mapIndexed { index, rawName ->
        Player(
            id = PlayerId("p${index + 1}"),
            displayName = DisplayNamePolicy.normalizeDisplayName(rawName),
            seat = index,
        )
    }
    val seed = host.randomLong()
    val config = createLocalWhodunitSessionConfig(
        caseId = CaseId(caseId),
        modeId = selectedMode,
        players = players,
        randomSeed = seed,
        restoredSessionId = null,
        sessionIdGenerator = host::randomId128,
    )
    val initial = definition.createInitialState(config)
    val assigned = WhodunitReducer.reduce(
        state = initial,
        action = WhodunitAction.AssignRoles(seed),
        ctx = WhodunitReducerContext(
            clock = host.clock,
            random = RandomSource.seeded(seed),
            case = loadedCase,
        ),
    ).newState
    return LocalSessionStartRequest(
        config = config,
        initialState = assigned,
        playModeTag = LocalSessionStartRequest.PASS_AND_PLAY_TAG,
    )
}

/** Multiplayer pre-lobby setup: Case → Mode → Confirm lobby selection. */
@Composable
internal fun WhodunitPreLobbySetupFlow(
    host: SdkHostServices,
    onConfirm: (GameLobbySelection) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialSelectedCaseId: String? = null,
) {
    var pickedSummary by remember { mutableStateOf<CaseSummary?>(null) }

    InPlaceBackHandler(enabled = pickedSummary != null) {
        pickedSummary = null
    }

    val current = pickedSummary
    if (current == null) {
        WhodunitPackPicker(
            host = host,
            onCasePicked = { summary -> pickedSummary = summary },
            onBack = onBack,
            initialSelectedCaseId = initialSelectedCaseId,
            modifier = modifier,
        )
    } else {
        ModeSelectionScreen(
            onModeSelected = { modeId ->
                onConfirm(
                    GameLobbySelection(
                        settingsToken = CaseId(current.caseId),
                        modeId = modeId,
                    ),
                )
            },
            onBack = { pickedSummary = null },
            caseSupportedModes = current.supportedModes,
            caseSupportedPlayerCounts = current.supportedPlayerCounts.toIntRange(),
            modifier = modifier,
        )
    }
}

@Composable
internal fun WhodunitPackPicker(
    host: SdkHostServices,
    onCasePicked: (CaseSummary) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialSelectedCaseId: String? = null,
) {
    val pack = WhodunitPacks.resolve()
    if (pack == null) {
        ErrorScreen(error = DataError.NotFound, onBack = onBack, modifier = modifier)
        return
    }
    val available = pack.available(host.contentPacks.usedOrdinals(pack)).toSet()
    val packTitle = stringResource(Res.string.whodunit_pack_collection)
    WhodunitCasePickerScreen(
        caseCatalog = host.caseCatalog,
        availableCaseIds = available,
        initialSelectedCaseId = initialSelectedCaseId,
        packControls = {
            host.contentPacks.PackSelector(
                choices = listOf(ContentPackOption(pack, packTitle)),
                selectedPackId = pack.metadata.id,
                enabled = true,
                onSelect = {},
            )
        },
        onCasePicked = { summary -> if (summary.caseId in available) onCasePicked(summary) },
        onBack = onBack,
        modifier = modifier,
    )
}

// =========================================================== Snapshot validation ==

/** Decoded local snapshot envelope pending case-bound validation. */
internal data class ResumedSession(
    val sessionId: SessionId,
    val state: WhodunitState,
    /** Exact case identity; legacy records may be inspected without it, but cannot launch. */
    val contentIdentity: WhodunitContentIdentity?,
    /** Persisted play-mode tag (`"pass_and_play"`, `"PassAndPlay"`, or `null` for legacy). */
    val playModeTag: String?,
)

/**
 * Validates the outer [GameSnapshot] envelope and decodes its Whodunit payload.
 * Never decodes another game's bytes or a future incompatible engine schema.
 */
internal fun validateResumedSnapshotEnvelope(
    snapshot: GameSnapshot,
    definition: WhodunitDefinition,
    expectedSessionId: SessionId = snapshot.sessionId,
): Result<ResumedSession, DataError> = try {
    val headerValid = snapshot.sessionId == expectedSessionId &&
        snapshot.gameId == WhodunitIds.GameId &&
        snapshot.engineVersion.major == WHODUNIT_SNAPSHOT_ENGINE_VERSION.major &&
        snapshot.engineVersion <= WHODUNIT_SNAPSHOT_ENGINE_VERSION
    val persistedPlayMode = snapshot.metadata[WHODUNIT_PLAY_MODE_KEY]
    val persistedCaseVersion = snapshot.metadata[WHODUNIT_CASE_VERSION_KEY]
    val persistedCaseDigest = snapshot.metadata[WHODUNIT_CASE_DIGEST_KEY]
    if (
        !headerValid ||
        !WhodunitPlayModePolicy.supportsLocalPlayModeTag(persistedPlayMode) ||
        (persistedCaseVersion == null) != (persistedCaseDigest == null)
    ) {
        Result.Failure(DataError.CorruptedData)
    } else {
        val contentIdentity = if (persistedCaseVersion != null && persistedCaseDigest != null) {
            WhodunitContentIdentity(persistedCaseVersion, persistedCaseDigest)
        } else {
            null
        }
        val state = definition.snapshotCodec().decode(snapshot.payload)
        if (snapshot.phaseId != state.phase.id) {
            Result.Failure(DataError.CorruptedData)
        } else {
            Result.Success(
                ResumedSession(
                    sessionId = snapshot.sessionId,
                    state = state,
                    contentIdentity = contentIdentity,
                    playModeTag = persistedPlayMode,
                ),
            )
        }
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
    Result.Failure(DataError.CorruptedData)
}

/**
 * Binds a decoded local snapshot to the exact validated case that will drive
 * its reducer. All launches require a persisted matching content identity:
 * references alone cannot bind a legacy pre-clue save to the original prose.
 */
internal fun validateResumedSessionForCase(
    resumed: ResumedSession,
    case: ValidatedCase<WhodunitCase>,
    expectedIdentity: WhodunitContentIdentity = case.envelope.contentIdentity(),
): Result<Unit, DataError> = try {
    val persistedIdentity = resumed.contentIdentity
    if (persistedIdentity == null || persistedIdentity != expectedIdentity) {
        Result.Failure(DataError.CorruptedData)
    } else {
        WhodunitStateValidator.requireValidForCase(
            state = resumed.state,
            case = case,
        )
        Result.Success(Unit)
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
    Result.Failure(DataError.CorruptedData)
}

// =========================================================== Shared status UI ==

@Composable
internal fun LoadingScreen(modifier: Modifier = Modifier) {
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(
                ParlorTheme.spacing.l,
                Alignment.CenterVertically,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CandleFlame(size = ParlorTheme.iconSize.xl)
            EyebrowLabel(text = stringResource(Res.string.whodunit_loading_eyebrow), accent = false)
        }
    }
}

@Composable
internal fun UnsupportedLocalPlayModeScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(
                ParlorTheme.spacing.l,
                Alignment.CenterVertically,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EyebrowLabel(
                text = stringResource(Res.string.whodunit_unsupported_mode_eyebrow),
                accent = false,
            )
            Text(
                text = stringResource(Res.string.whodunit_unsupported_mode_title),
                style = ParlorTheme.typography.displayMedium,
                color = ParlorTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(Res.string.whodunit_unsupported_mode_body),
                style = ParlorTheme.typography.bodyMedium,
                color = ParlorTheme.colors.textTertiary,
                textAlign = TextAlign.Center,
            )
            ParlorButton(
                label = stringResource(Res.string.whodunit_error_back),
                contentDescription = stringResource(Res.string.whodunit_error_back_description),
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
                variant = ParlorButtonVariant.Ghost,
            )
        }
    }
}

private fun whodunitDataErrorResource(error: DataError) = when (error) {
    is DataError.NotFound -> Res.string.whodunit_data_error_not_found
    is DataError.CorruptedData -> Res.string.whodunit_data_error_corrupted
    is DataError.IoError -> Res.string.whodunit_data_error_io
    is DataError.DiskFull -> Res.string.whodunit_data_error_disk_full
    is DataError.PermissionDenied -> Res.string.whodunit_data_error_permission_denied
    is DataError.Unknown -> Res.string.whodunit_data_error_unknown
}

@Composable
internal fun ErrorScreen(error: DataError, onBack: () -> Unit, modifier: Modifier = Modifier) {
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(
                ParlorTheme.spacing.l,
                Alignment.CenterVertically,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EyebrowLabel(text = stringResource(Res.string.whodunit_error_eyebrow), accent = false)
            Text(
                text = stringResource(Res.string.whodunit_error_title),
                style = ParlorTheme.typography.displayMedium,
                color = ParlorTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(whodunitDataErrorResource(error)),
                style = ParlorTheme.typography.bodyMedium,
                color = ParlorTheme.colors.textTertiary,
                textAlign = TextAlign.Center,
            )
            ParlorButton(
                label = stringResource(Res.string.whodunit_error_back),
                contentDescription = stringResource(Res.string.whodunit_error_back_description),
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
                variant = ParlorButtonVariant.Ghost,
            )
        }
    }
}

/**
 * Fullscreen peer state shown while the host has paused. Peers cannot resume;
 * only a new authoritative host snapshot clears this surface.
 */
@Composable
internal fun PeerHostPausedBanner(modifier: Modifier = Modifier) {
    ForceDarkStatusBar()
    val title = stringResource(Res.string.peer_paused_eyebrow)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ParlorTheme.colors.coverScreen)
            .semantics {
                paneTitle = title
                liveRegion = LiveRegionMode.Assertive
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(
                ParlorTheme.spacing.s,
                Alignment.CenterVertically,
            ),
        ) {
            Text(
                text = title.uppercase(),
                style = ParlorTheme.typography.labelSmall,
                color = ParlorTheme.colors.coverScreenTextSecondary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(Res.string.peer_paused_body),
                style = ParlorTheme.typography.displayMedium,
                color = ParlorTheme.colors.coverScreenTextPrimary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val DEFAULT_PLAYER_RANGE: IntRange = 4..8
