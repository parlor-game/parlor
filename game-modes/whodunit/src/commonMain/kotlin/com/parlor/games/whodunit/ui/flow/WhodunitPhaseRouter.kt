package com.parlor.games.whodunit.ui.flow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import com.parlor.content.validation.ValidatedCase
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.content.Character
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.event.Verdict
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.rules.WhodunitRoundPolicy
import com.parlor.games.whodunit.domain.rules.WhodunitRules
import com.parlor.games.whodunit.domain.state.VoteState
import com.parlor.games.whodunit.domain.state.WhodunitPrivate
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.peer_briefing_body
import com.parlor.games.whodunit.resources.peer_briefing_title
import com.parlor.games.whodunit.resources.peer_intro_body
import com.parlor.games.whodunit.resources.peer_intro_title
import com.parlor.games.whodunit.resources.peer_leave_room
import com.parlor.games.whodunit.resources.peer_postgame_body
import com.parlor.games.whodunit.resources.peer_postgame_title
import com.parlor.games.whodunit.resources.peer_round_body
import com.parlor.games.whodunit.resources.peer_round_title
import com.parlor.games.whodunit.resources.peer_vote_waiting_body
import com.parlor.games.whodunit.resources.peer_vote_waiting_title_format
import com.parlor.games.whodunit.resources.peer_waiting_eyebrow
import com.parlor.games.whodunit.resources.peer_waiting_for_host
import com.parlor.games.whodunit.resources.round_context_host
import com.parlor.games.whodunit.resources.round_context_table
import com.parlor.games.whodunit.resources.round_default_alibis_tagline
import com.parlor.games.whodunit.resources.round_default_alibis_title
import com.parlor.games.whodunit.resources.round_default_contradictions_tagline
import com.parlor.games.whodunit.resources.round_default_contradictions_title
import com.parlor.games.whodunit.resources.round_default_final_evidence_tagline
import com.parlor.games.whodunit.resources.round_default_final_evidence_title
import com.parlor.games.whodunit.resources.round_default_generic_title_format
import com.parlor.games.whodunit.resources.round_default_motives_tagline
import com.parlor.games.whodunit.resources.round_default_motives_title
import com.parlor.games.whodunit.resources.setup_waiting_for_players_format
import com.parlor.games.whodunit.resources.vote_next_voter_fallback
import com.parlor.games.whodunit.resources.vote_voter_fallback
import com.parlor.games.whodunit.resources.whodunit_list_separator
import com.parlor.games.whodunit.resources.whodunit_vote_counting
import com.parlor.games.whodunit.ui.completedMatchOutcome
import com.parlor.games.whodunit.ui.components.HideScreen
import com.parlor.games.whodunit.ui.flow.party.PartyFlowController
import com.parlor.games.whodunit.ui.screens.peer.PeerWaitingForHostScreen
import com.parlor.games.whodunit.ui.screens.postgame.CaseSolution
import com.parlor.games.whodunit.ui.screens.postgame.PostGameScreen
import com.parlor.games.whodunit.ui.screens.reveal.CharacterRevealGateScreen
import com.parlor.games.whodunit.ui.screens.reveal.CharacterRevealHandoffScreen
import com.parlor.games.whodunit.ui.screens.reveal.CharacterRevealWaitingScreen
import com.parlor.games.whodunit.ui.screens.reveal.DossierRevealScreen
import com.parlor.games.whodunit.ui.screens.reveal.HideAndPassScreen
import com.parlor.games.whodunit.ui.screens.reveal.RevealStageScreen
import com.parlor.games.whodunit.ui.screens.round.ClueRevealScreen
import com.parlor.games.whodunit.ui.screens.round.DiscussionScreen
import com.parlor.games.whodunit.ui.screens.round.RoundTitleCardScreen
import com.parlor.games.whodunit.ui.screens.safety.PrivacyConcernAffordance
import com.parlor.games.whodunit.ui.screens.safety.PrivacyConcernDialog
import com.parlor.games.whodunit.ui.screens.safety.PrivacyConcernUiPolicy
import com.parlor.games.whodunit.ui.screens.safety.privacyConcernUiPolicy
import com.parlor.games.whodunit.ui.screens.setup.PublicIntroScreen
import com.parlor.games.whodunit.ui.screens.setup.RulesBriefingScreen
import com.parlor.games.whodunit.ui.screens.setup.caseTextDirection
import com.parlor.games.whodunit.ui.screens.vote.EliminationInnocentOutcomeScreen
import com.parlor.games.whodunit.ui.screens.vote.TiedRevoteScreen
import com.parlor.games.whodunit.ui.screens.vote.VoteBallotScreen
import com.parlor.games.whodunit.ui.screens.vote.VoteHandoffScreen
import com.parlor.games.whodunit.ui.timer.runDiscussionTickerLoop
import org.jetbrains.compose.resources.stringResource

/**
 * Host/local dispatch for the Whodunit per-phase UI.
 *
 * Peers use [PeerPhaseRouter], whose parameter guarantees a seated own-player
 * projection from one authoritative revision.
 */
@Composable
internal fun HostPhaseRouter(
    viewer: WhodunitViewer,
    state: WhodunitState,
    case: ValidatedCase<WhodunitCase>,
    onAction: (WhodunitAction) -> Unit,
    onSetActiveViewer: (PlayerId?) -> Unit,
    onBackToLibrary: () -> Unit,
    modifier: Modifier = Modifier,
    returnToParty: Boolean = false,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
) {
    require(viewer.isHost) { "A peer must render through PeerPhaseRouter" }
    if (viewer == WhodunitViewer.Unsupported) {
        UnsupportedLocalPlayModeScreen(onBackToLibrary, modifier)
        return
    }
    HostPhaseScreens(
        viewer = viewer,
        phase = state.phase,
        state = state,
        case = case,
        payload = case.payload,
        onAction = onAction,
        onSetActiveViewer = onSetActiveViewer,
        verdict = state.public.verdict,
        onBackToLibrary = onBackToLibrary,
        returnToParty = returnToParty,
        enabled = enabled,
        privacyEpoch = privacyEpoch,
        modifier = modifier,
    )
}

/**
 * Peer-only router. [state] is the sole rendering source for this tree: its
 * public fields and own-private bucket were decoded from the same host
 * snapshot and therefore cannot cross role-assignment generations.
 */
@Composable
internal fun PeerPhaseRouter(
    viewer: WhodunitViewer.MultiDevice,
    state: WhodunitState,
    payload: WhodunitCase,
    onAction: (WhodunitAction) -> Unit,
    modifier: Modifier = Modifier,
    caseLanguage: String? = null,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
) {
    require(!viewer.isHost) { "A host must render through HostPhaseRouter" }
    PeerPhaseScreens(
        viewer = viewer,
        phase = state.phase,
        state = state,
        payload = payload,
        caseLanguage = caseLanguage,
        onAction = onAction,
        verdict = state.public.verdict,
        enabled = enabled,
        privacyEpoch = privacyEpoch,
        modifier = modifier,
    )
}

// ==================================================================== Host screens ==

@Composable
private fun HostPhaseScreens(
    viewer: WhodunitViewer,
    phase: WhodunitPhase,
    state: WhodunitState,
    case: ValidatedCase<WhodunitCase>,
    payload: WhodunitCase,
    onAction: (WhodunitAction) -> Unit,
    onSetActiveViewer: (PlayerId?) -> Unit,
    verdict: Verdict?,
    onBackToLibrary: () -> Unit,
    modifier: Modifier,
    returnToParty: Boolean,
    enabled: Boolean,
    privacyEpoch: Long,
) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnActionArg by rememberUpdatedState(onAction)
    val dispatchAction = remember {
        { action: WhodunitAction -> if (latestEnabled) latestOnActionArg(action) }
    }
    val caseIndex = remember(payload, case.envelope.language) {
        WhodunitCaseIndex(
            charactersById = payload.characters.associateBy { it.id },
            textDirection = caseTextDirection(case.envelope.language),
        )
    }
    val multiDeviceSelf = (viewer as? WhodunitViewer.MultiDevice)?.selfPlayerId
    val generation = state.public.roleAssignmentGeneration
    var introAdvanceRequested by remember(phase, multiDeviceSelf, generation) { mutableStateOf(false) }
    var briefingAdvanceRequested by remember(phase, multiDeviceSelf, generation) { mutableStateOf(false) }

    val partyController = remember(state, multiDeviceSelf) {
        if (multiDeviceSelf != null) PartyFlowController(state) else null
    }
    val introReady = partyController?.canAdvance(WhodunitPhase.PublicIntro) ?: true
    val briefingReady = partyController?.canAdvance(WhodunitPhase.RulesBriefing) ?: true

    if (multiDeviceSelf != null) {
        HostReadinessEffects(
            phase = phase,
            state = state,
            multiDeviceSelf = multiDeviceSelf,
            generation = generation,
            introAdvanceRequested = introAdvanceRequested,
            briefingAdvanceRequested = briefingAdvanceRequested,
            introReady = introReady,
            briefingReady = briefingReady,
            enabled = enabled,
            dispatchAction = dispatchAction,
        )
    }

    when (phase) {
        is WhodunitPhase.Setup -> LoadingScreen(modifier)

        is WhodunitPhase.PublicIntro -> PublicIntroScreen(
            title = case.envelope.title,
            intro = payload.publicIntro,
            bedrockClues = payload.bedrockClues,
            onContinue = {
                runIfEnabled(enabled) {
                    if (introReady) {
                        dispatchAction(WhodunitAction.AdvanceFromIntro)
                    } else {
                        introAdvanceRequested = true
                    }
                }
            },
            caseDirection = caseIndex.textDirection,
            waitingMessage = hostReadinessWaitingMessage(partyController, WhodunitPhase.PublicIntro),
            continueEnabled = introReady || !introAdvanceRequested,
            modifier = modifier,
        )

        is WhodunitPhase.RulesBriefing -> RulesBriefingScreen(
            cardIndex = state.public.briefingCardIndex,
            onAdvance = { next ->
                runIfEnabled(enabled) {
                    if (next == BRIEFING_COMPLETION_INDEX && !briefingReady) {
                        briefingAdvanceRequested = true
                    } else {
                        dispatchAction(WhodunitAction.AdvanceBriefingCard(next))
                    }
                }
            },
            waitingMessage = hostReadinessWaitingMessage(partyController, WhodunitPhase.RulesBriefing),
            continueEnabled = briefingReady || !briefingAdvanceRequested,
            modifier = modifier,
        )

        is WhodunitPhase.CharacterReveal -> HostCharacterRevealSegment(
            viewer = viewer,
            multiDeviceSelf = multiDeviceSelf,
            state = state,
            payload = payload,
            caseIndex = caseIndex,
            onAction = dispatchAction,
            onSetActiveViewer = onSetActiveViewer,
            onBackToLibrary = onBackToLibrary,
            enabled = enabled,
            privacyEpoch = privacyEpoch,
            modifier = modifier,
        )

        is WhodunitPhase.Round -> RoundSegment(
            roundIndex = phase.index,
            state = state,
            payload = payload,
            caseIndex = caseIndex,
            viewer = viewer,
            onAction = dispatchAction,
            enabled = enabled,
            privacyEpoch = privacyEpoch,
            modifier = modifier,
        )

        is WhodunitPhase.FinalVote -> VoteSegment(
            state = state,
            players = state.players,
            viewer = viewer,
            onAction = dispatchAction,
            enabled = enabled,
            privacyEpoch = privacyEpoch,
            modifier = modifier,
        )

        is WhodunitPhase.TiedRevote -> if (state.public.voteState is VoteState.Collecting) {
            VoteSegment(
                state = state,
                players = state.players,
                viewer = viewer,
                onAction = dispatchAction,
                enabled = enabled,
                privacyEpoch = privacyEpoch,
                modifier = modifier,
            )
        } else {
            TiedRevoteSegment(state = state, onAction = dispatchAction, modifier = modifier)
        }

        is WhodunitPhase.Reveal -> if (verdict == null) {
            LoadingScreen(modifier)
        } else {
            RevealStageScreen(
                verdict = verdict,
                killerDisplayName = killerDisplayName(verdict, caseIndex),
                revealNarrative = revealNarrativeFor(verdict, payload),
                onAcknowledge = { dispatchAction(WhodunitAction.AcknowledgeReveal) },
                caseDirection = caseIndex.textDirection,
                modifier = modifier,
            )
        }

        is WhodunitPhase.PostGame -> HostPostGameSegment(
            state = state,
            case = case,
            caseIndex = caseIndex,
            verdict = verdict,
            returnToParty = returnToParty,
            onAction = dispatchAction,
            onBackToLibrary = onBackToLibrary,
            modifier = modifier,
        )
    }
}

@Composable
private fun HostReadinessEffects(
    phase: WhodunitPhase,
    state: WhodunitState,
    multiDeviceSelf: PlayerId,
    generation: Long,
    introAdvanceRequested: Boolean,
    briefingAdvanceRequested: Boolean,
    introReady: Boolean,
    briefingReady: Boolean,
    enabled: Boolean,
    dispatchAction: (WhodunitAction) -> Unit,
) {
    val latestState by rememberUpdatedState(state)
    val latestOnAction by rememberUpdatedState(dispatchAction)
    LaunchedEffect(phase, multiDeviceSelf, generation, enabled) {
        runIfEnabled(enabled) {
            val current = latestState
            when (phase) {
                WhodunitPhase.PublicIntro -> if (multiDeviceSelf !in current.public.introAcknowledged) {
                    latestOnAction(WhodunitAction.AcknowledgeIntro(multiDeviceSelf))
                }
                WhodunitPhase.RulesBriefing -> if (multiDeviceSelf !in current.public.briefingReady) {
                    latestOnAction(WhodunitAction.AcknowledgeBriefing(multiDeviceSelf))
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(phase, introAdvanceRequested, introReady, enabled) {
        runIfEnabled(enabled && phase == WhodunitPhase.PublicIntro && introAdvanceRequested && introReady) {
            latestOnAction(WhodunitAction.AdvanceFromIntro)
        }
    }
    LaunchedEffect(phase, briefingAdvanceRequested, briefingReady, state.public.briefingCardIndex, enabled) {
        val canCompleteBriefing = enabled &&
            phase == WhodunitPhase.RulesBriefing &&
            briefingAdvanceRequested &&
            briefingReady &&
            state.public.briefingCardIndex == LAST_BRIEFING_CARD_INDEX
        runIfEnabled(canCompleteBriefing) {
            latestOnAction(WhodunitAction.AdvanceBriefingCard(BRIEFING_COMPLETION_INDEX))
        }
    }
}

@Composable
private fun hostReadinessWaitingMessage(
    partyController: PartyFlowController?,
    phase: WhodunitPhase,
): String? {
    if (partyController == null) return null
    val pending = partyController.pendingFor(phase)
    if (pending.isEmpty()) return null
    val separator = stringResource(Res.string.whodunit_list_separator)
    val pendingNames = pending.joinToString(separator) { it.displayName.asBidiArgument() }
    return stringResource(
        Res.string.setup_waiting_for_players_format,
        pendingNames,
        partyController.readyCountFor(phase),
        partyController.activeCount,
    )
}

@Composable
private fun HostCharacterRevealSegment(
    viewer: WhodunitViewer,
    multiDeviceSelf: PlayerId?,
    state: WhodunitState,
    payload: WhodunitCase,
    caseIndex: WhodunitCaseIndex,
    onAction: (WhodunitAction) -> Unit,
    onSetActiveViewer: (PlayerId?) -> Unit,
    onBackToLibrary: () -> Unit,
    enabled: Boolean,
    privacyEpoch: Long,
    modifier: Modifier,
) {
    if (multiDeviceSelf != null) {
        SelfCharacterRevealSegment(
            state = state,
            selfPlayerId = multiDeviceSelf,
            isHost = true,
            payload = payload,
            caseIndex = caseIndex,
            onAction = onAction,
            enabled = enabled,
            privacyEpoch = privacyEpoch,
            modifier = modifier,
        )
    } else if (viewer == WhodunitViewer.PassAndPlay) {
        LocalCharacterRevealSegment(
            state = state,
            payload = payload,
            caseIndex = caseIndex,
            onAction = onAction,
            onSetActiveViewer = onSetActiveViewer,
            enabled = enabled,
            privacyEpoch = privacyEpoch,
            modifier = modifier,
        )
    } else {
        UnsupportedLocalPlayModeScreen(onBackToLibrary, modifier)
    }
}

@Composable
private fun HostPostGameSegment(
    state: WhodunitState,
    case: ValidatedCase<WhodunitCase>,
    caseIndex: WhodunitCaseIndex,
    verdict: Verdict?,
    returnToParty: Boolean,
    onAction: (WhodunitAction) -> Unit,
    onBackToLibrary: () -> Unit,
    modifier: Modifier,
) {
    val otherModeId = remember(state.public.modeId, case, state.players) {
        val candidate = if (state.public.modeId == WhodunitIds.ClassicVoteModeId) {
            WhodunitIds.EliminationModeId
        } else {
            WhodunitIds.ClassicVoteModeId
        }
        candidate.takeIf {
            WhodunitRules.isValidRoster(it, state.players) &&
                WhodunitRules.isSupportedByCase(case, state.public.caseId, it, state.players.size)
        }
    }
    val solution = remember(verdict, caseIndex) {
        verdict?.let { outcome ->
            caseIndex.charactersById[killerCharIdFromVerdict(outcome)]?.let {
                CaseSolution(it.displayName, it.publicMotive, it.guiltyBrief.method)
            }
        }
    }
    PostGameScreen(
        onReplaySameCase = { onAction(WhodunitAction.BeginReplay) },
        onTryOtherMode = otherModeId?.let { nextMode ->
            { onAction(WhodunitAction.BeginReplayInMode(nextMode)) }
        },
        onBackToLibrary = onBackToLibrary,
        modifier = modifier,
        returnToParty = returnToParty,
        canReplay = state.public.droppedPlayers.isEmpty(),
        summary = state.completedMatchOutcome(),
        solution = solution,
        caseDirection = caseIndex.textDirection,
    )
}

// ==================================================================== Peer screens ==

@Composable
private fun PeerPhaseScreens(
    viewer: WhodunitViewer.MultiDevice,
    phase: WhodunitPhase,
    state: WhodunitState,
    payload: WhodunitCase,
    caseLanguage: String?,
    onAction: (WhodunitAction) -> Unit,
    verdict: Verdict?,
    enabled: Boolean,
    privacyEpoch: Long,
    modifier: Modifier,
) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnActionArg by rememberUpdatedState(onAction)
    val dispatchAction = remember {
        { action: WhodunitAction -> if (latestEnabled) latestOnActionArg(action) }
    }
    val caseIndex = remember(payload, caseLanguage) {
        WhodunitCaseIndex(
            charactersById = payload.characters.associateBy { it.id },
            textDirection = caseLanguage?.let(::caseTextDirection) ?: TextDirection.Content,
        )
    }
    val waitingHint = stringResource(Res.string.peer_waiting_for_host)
    val waitingEyebrow = stringResource(Res.string.peer_waiting_eyebrow)
    val selfPlayerId = viewer.selfPlayerId
    val generation = state.public.roleAssignmentGeneration
    val latestState by rememberUpdatedState(state)
    val latestOnAction by rememberUpdatedState(dispatchAction)
    LaunchedEffect(phase, selfPlayerId, generation, enabled) {
        if (!enabled) return@LaunchedEffect
        val current = latestState
        if (current.phase != phase || current.public.roleAssignmentGeneration != generation) {
            return@LaunchedEffect
        }
        when (phase) {
            WhodunitPhase.PublicIntro -> if (selfPlayerId !in current.public.introAcknowledged) {
                latestOnAction(WhodunitAction.AcknowledgeIntro(selfPlayerId))
            }
            WhodunitPhase.RulesBriefing -> if (selfPlayerId !in current.public.briefingReady) {
                latestOnAction(WhodunitAction.AcknowledgeBriefing(selfPlayerId))
            }
            else -> Unit
        }
    }
    when (phase) {
        is WhodunitPhase.Setup -> LoadingScreen(modifier)

        is WhodunitPhase.PublicIntro -> PeerWaitingForHostScreen(
            eyebrow = waitingEyebrow,
            title = stringResource(Res.string.peer_intro_title),
            body = stringResource(Res.string.peer_intro_body),
            waitingHint = waitingHint,
            modifier = modifier,
        )

        is WhodunitPhase.RulesBriefing -> PeerWaitingForHostScreen(
            eyebrow = waitingEyebrow,
            title = stringResource(Res.string.peer_briefing_title),
            body = stringResource(Res.string.peer_briefing_body),
            waitingHint = waitingHint,
            modifier = modifier,
        )

        is WhodunitPhase.CharacterReveal -> SelfCharacterRevealSegment(
            state = state,
            selfPlayerId = selfPlayerId,
            isHost = false,
            payload = payload,
            caseIndex = caseIndex,
            onAction = dispatchAction,
            enabled = enabled,
            privacyEpoch = privacyEpoch,
            modifier = modifier,
        )

        is WhodunitPhase.Round -> {
            val vs = state.public.voteState
            when {
                vs is VoteState.Collecting -> VoteSegment(
                    state = state,
                    players = state.players,
                    viewer = viewer,
                    onAction = dispatchAction,
                    enabled = enabled,
                    privacyEpoch = privacyEpoch,
                    modifier = modifier,
                )
                vs is VoteState.Resolved && !vs.wasKiller -> {
                    val accusedName = state.players
                        .firstOrNull { it.id == vs.accusedPlayerId }
                        ?.displayName ?: ""
                    EliminationInnocentOutcomeScreen(
                        eliminatedPlayerName = accusedName,
                        onContinue = null,
                        modifier = modifier,
                    )
                }
                else -> PeerWaitingForHostScreen(
                    eyebrow = waitingEyebrow,
                    title = stringResource(Res.string.peer_round_title),
                    body = stringResource(Res.string.peer_round_body),
                    waitingHint = waitingHint,
                    modifier = modifier,
                )
            }
        }

        is WhodunitPhase.FinalVote -> VoteSegment(
            state = state,
            players = state.players,
            viewer = viewer,
            onAction = dispatchAction,
            enabled = enabled,
            privacyEpoch = privacyEpoch,
            modifier = modifier,
        )

        is WhodunitPhase.TiedRevote -> {
            if (state.public.voteState is VoteState.Collecting) {
                VoteSegment(
                    state = state,
                    players = state.players,
                    viewer = viewer,
                    onAction = dispatchAction,
                    enabled = enabled,
                    privacyEpoch = privacyEpoch,
                    modifier = modifier,
                )
            } else {
                PeerWaitingForHostScreen(
                    eyebrow = waitingEyebrow,
                    title = stringResource(Res.string.peer_round_title),
                    body = stringResource(Res.string.peer_round_body),
                    waitingHint = waitingHint,
                    modifier = modifier,
                )
            }
        }

        is WhodunitPhase.Reveal -> {
            if (verdict == null) {
                LoadingScreen(modifier)
            } else {
                RevealStageScreen(
                    verdict = verdict,
                    killerDisplayName = killerDisplayName(verdict, caseIndex),
                    revealNarrative = revealNarrativeFor(verdict, payload),
                    onAcknowledge = null,
                    waitingLabel = waitingHint,
                    caseDirection = caseIndex.textDirection,
                    modifier = modifier,
                )
            }
        }

        is WhodunitPhase.PostGame -> PeerWaitingForHostScreen(
            eyebrow = waitingEyebrow,
            title = stringResource(Res.string.peer_postgame_title),
            body = stringResource(Res.string.peer_postgame_body),
            waitingHint = stringResource(Res.string.peer_leave_room),
            modifier = modifier,
            summary = state.completedMatchOutcome(),
        )
    }
}

// ================================================================== Shared helpers ==

private data class WhodunitCaseIndex(
    val charactersById: Map<String, Character>,
    val textDirection: TextDirection,
)

private fun killerCharIdFromVerdict(verdict: Verdict): String = when (verdict) {
    is Verdict.PlayersWin -> verdict.killerCharacterId
    is Verdict.KillerWins -> verdict.killerCharacterId
}

private fun killerDisplayName(verdict: Verdict, caseIndex: WhodunitCaseIndex): String {
    val killerCharId = killerCharIdFromVerdict(verdict)
    return caseIndex.charactersById[killerCharId]?.displayName.orEmpty()
}

private fun revealNarrativeFor(
    verdict: Verdict,
    payload: WhodunitCase,
): String = payload.revealNarratives[killerCharIdFromVerdict(verdict)] ?: ""

// =================================================================== Character reveal ==

private enum class RevealStage { Handoff, Gate, Dossier, Hide }

private fun resolveSelfRevealStage(
    current: RevealStage,
    dossierUnlocked: Boolean,
    requiresManualReopen: Boolean,
): RevealStage = when {
    dossierUnlocked && !requiresManualReopen && (current == RevealStage.Handoff || current == RevealStage.Gate) -> {
        RevealStage.Dossier
    }
    !dossierUnlocked && (current == RevealStage.Dossier || current == RevealStage.Hide) -> {
        RevealStage.Gate
    }
    else -> current
}

@Composable
private fun LocalCharacterRevealSegment(
    state: WhodunitState,
    payload: WhodunitCase,
    caseIndex: WhodunitCaseIndex,
    onAction: (WhodunitAction) -> Unit,
    onSetActiveViewer: (PlayerId?) -> Unit,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val roster = state.players
    val rolesViewed = state.public.rolesViewed
    val droppedPlayers = state.public.droppedPlayers
    val roleAssignmentGeneration = state.public.roleAssignmentGeneration
    val pending = remember(roster, droppedPlayers, rolesViewed) {
        roster.filter { it.id !in droppedPlayers && it.id !in rolesViewed }
    }
    val currentPlayer = pending.firstOrNull()
    val latestOnAction by rememberUpdatedState(onAction)
    val latestOnSetActiveViewer by rememberUpdatedState(onSetActiveViewer)

    if (currentPlayer == null) {
        LaunchedEffect(enabled) {
            runIfEnabled(enabled) { latestOnAction(WhodunitAction.AdvanceFromCharacterReveal) }
        }
        LoadingScreen(modifier)
        return
    }

    val nextPlayer = pending.getOrNull(1)
    val privateData = state.privatePerPlayer[currentPlayer.id]
    val role = privateData?.role
    val character = privateData?.characterId?.raw?.let { caseIndex.charactersById[it] }

    val dossierUnlocked = privateData?.dossierUnlocked == true
    var seenPrivacyEpoch by remember(currentPlayer.id, roleAssignmentGeneration) {
        mutableLongStateOf(privacyEpoch)
    }
    var coveredAtEpoch by remember(currentPlayer.id, roleAssignmentGeneration) {
        mutableLongStateOf(if (dossierUnlocked && privacyEpoch > 0L) privacyEpoch else NO_COVER_EPOCH)
    }
    val privacyChanged = seenPrivacyEpoch != privacyEpoch
    val requiresManualReopen = privacyChanged || coveredAtEpoch == privacyEpoch
    var gateOpened by remember(currentPlayer.id, roleAssignmentGeneration, privacyEpoch) {
        mutableStateOf(false)
    }
    var stage by remember(currentPlayer.id, roleAssignmentGeneration, privacyEpoch) {
        mutableStateOf(RevealStage.Handoff)
    }
    var privacyOpen by remember(currentPlayer.id, roleAssignmentGeneration, privacyEpoch) {
        mutableStateOf(false)
    }
    InPlaceBackHandler(privacyOpen) { privacyOpen = false }

    LaunchedEffect(currentPlayer.id, roleAssignmentGeneration, privacyEpoch) {
        if (seenPrivacyEpoch != privacyEpoch) {
            coveredAtEpoch = privacyEpoch
            seenPrivacyEpoch = privacyEpoch
            gateOpened = false
            stage = RevealStage.Handoff
        }
    }

    LaunchedEffect(currentPlayer.id, roleAssignmentGeneration, privacyEpoch, gateOpened, requiresManualReopen) {
        val viewerId = if (gateOpened && !requiresManualReopen) currentPlayer.id else null
        latestOnSetActiveViewer(viewerId)
    }

    LaunchedEffect(
        currentPlayer.id,
        roleAssignmentGeneration,
        dossierUnlocked,
        stage,
        requiresManualReopen,
        gateOpened,
    ) {
        when {
            dossierUnlocked && !requiresManualReopen && gateOpened && stage == RevealStage.Gate -> {
                stage = RevealStage.Dossier
            }
            !dossierUnlocked && gateOpened && stage == RevealStage.Dossier -> {
                stage = RevealStage.Gate
            }
        }
    }

    if (privacyOpen) {
        PrivacyConcernDialog(
            policy = PrivacyConcernUiPolicy.HostMayReroll,
            onContinue = { runIfEnabled(enabled) { privacyOpen = false } },
            onReroll = {
                runIfEnabled(enabled) {
                    privacyOpen = false
                    onAction(WhodunitAction.RequestReroll)
                }
            },
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            when (stage) {
                RevealStage.Handoff -> CharacterRevealHandoffScreen(
                    playerName = currentPlayer.displayName,
                    onContinue = { runIfEnabled(enabled) { stage = RevealStage.Gate } },
                    modifier = Modifier.fillMaxSize(),
                    footer = { PrivacyConcernAffordance(onOpen = { runIfEnabled(enabled) { privacyOpen = true } }) },
                )
                RevealStage.Gate -> CharacterRevealGateScreen(
                    playerName = currentPlayer.displayName,
                    onRevealed = {
                        runIfEnabled(enabled) {
                            coveredAtEpoch = NO_COVER_EPOCH
                            gateOpened = true
                            latestOnSetActiveViewer(currentPlayer.id)
                            if (dossierUnlocked) {
                                stage = RevealStage.Dossier
                            } else {
                                onAction(
                                    WhodunitAction.StartCharacterReveal(
                                        currentPlayer.id,
                                        roleAssignmentGeneration,
                                    ),
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                RevealStage.Dossier -> {
                    if (!dossierUnlocked || character == null || role == null) {
                        LoadingScreen(Modifier.fillMaxSize())
                    } else {
                        DossierRevealScreen(
                            character = character,
                            role = role,
                            onDone = {
                                runIfEnabled(enabled) {
                                    gateOpened = false
                                    latestOnSetActiveViewer(null)
                                    stage = RevealStage.Hide
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                            allCharacters = payload.characters,
                            deflectionTargets = privateData.deflectionTargets,
                            caseDirection = caseIndex.textDirection,
                        )
                    }
                }
                RevealStage.Hide -> HideAndPassScreen(
                    nextPlayerName = nextPlayer?.displayName,
                    onTap = {
                        runIfEnabled(enabled) {
                            gateOpened = false
                            onSetActiveViewer(null)
                            onAction(
                                WhodunitAction.CompleteCharacterReveal(
                                    currentPlayer.id,
                                    roleAssignmentGeneration,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    footer = {
                        PrivacyConcernAffordance(
                            onOpen = { runIfEnabled(enabled) { privacyOpen = true } },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun SelfCharacterRevealSegment(
    state: WhodunitState,
    selfPlayerId: PlayerId,
    isHost: Boolean,
    payload: WhodunitCase,
    caseIndex: WhodunitCaseIndex,
    onAction: (WhodunitAction) -> Unit,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val roster = state.players
    val rolesViewed = state.public.rolesViewed
    val droppedPlayers = state.public.droppedPlayers
    val roleAssignmentGeneration = state.public.roleAssignmentGeneration
    val selfPlayer = roster.firstOrNull { it.id == selfPlayerId } ?: return
    val pending = remember(roster, droppedPlayers, rolesViewed) {
        roster.filter { it.id !in droppedPlayers && it.id !in rolesViewed }
    }
    val latestOnAction by rememberUpdatedState(onAction)

    if (selfPlayer.id in rolesViewed) {
        if (isHost && pending.isEmpty()) {
            LaunchedEffect(rolesViewed, enabled) {
                runIfEnabled(enabled) { latestOnAction(WhodunitAction.AdvanceFromCharacterReveal) }
            }
        }
        val stillPending = pending.firstOrNull { it.id != selfPlayer.id }
        CharacterRevealWaitingScreen(
            activePlayerName = stillPending?.displayName,
            modifier = modifier,
        )
        return
    }

    val privateData: WhodunitPrivate? = state.privatePerPlayer[selfPlayer.id]
    val role = privateData?.role
    val character = privateData?.characterId?.raw?.let { caseIndex.charactersById[it] }

    val dossierUnlocked = privateData?.dossierUnlocked == true
    var seenPrivacyEpoch by remember(selfPlayer.id, roleAssignmentGeneration) {
        mutableLongStateOf(privacyEpoch)
    }
    var coveredAtEpoch by remember(selfPlayer.id, roleAssignmentGeneration) {
        mutableLongStateOf(if (dossierUnlocked && privacyEpoch > 0L) privacyEpoch else NO_COVER_EPOCH)
    }
    val privacyChanged = seenPrivacyEpoch != privacyEpoch
    val requiresManualReopen = privacyChanged || coveredAtEpoch == privacyEpoch
    var stage by remember(selfPlayer.id, roleAssignmentGeneration, privacyEpoch) {
        mutableStateOf(
            if (dossierUnlocked && !requiresManualReopen) RevealStage.Dossier else RevealStage.Handoff,
        )
    }
    var privacyOpen by remember(selfPlayer.id, roleAssignmentGeneration, privacyEpoch) {
        mutableStateOf(false)
    }
    InPlaceBackHandler(privacyOpen) { privacyOpen = false }
    val privacyPolicy = privacyConcernUiPolicy(isHost)

    LaunchedEffect(selfPlayer.id, roleAssignmentGeneration, privacyEpoch) {
        if (seenPrivacyEpoch != privacyEpoch) {
            coveredAtEpoch = privacyEpoch
            seenPrivacyEpoch = privacyEpoch
            stage = RevealStage.Handoff
        }
    }

    LaunchedEffect(selfPlayer.id, roleAssignmentGeneration, dossierUnlocked, stage, requiresManualReopen) {
        val next = resolveSelfRevealStage(stage, dossierUnlocked, requiresManualReopen)
        if (next != stage) stage = next
    }

    if (privacyOpen) {
        PrivacyConcernDialog(
            policy = privacyPolicy,
            onContinue = { runIfEnabled(enabled) { privacyOpen = false } },
            onReroll = if (privacyPolicy == PrivacyConcernUiPolicy.HostMayReroll) {
                {
                    runIfEnabled(enabled) {
                        privacyOpen = false
                        onAction(WhodunitAction.RequestReroll)
                    }
                }
            } else {
                null
            },
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            when (stage) {
                RevealStage.Handoff -> CharacterRevealHandoffScreen(
                    playerName = selfPlayer.displayName,
                    onContinue = { runIfEnabled(enabled) { stage = RevealStage.Gate } },
                    modifier = Modifier.fillMaxSize(),
                    footer = { PrivacyConcernAffordance(onOpen = { runIfEnabled(enabled) { privacyOpen = true } }) },
                    isMultiDevice = true,
                )
                RevealStage.Gate -> CharacterRevealGateScreen(
                    playerName = selfPlayer.displayName,
                    onRevealed = {
                        runIfEnabled(enabled) {
                            coveredAtEpoch = NO_COVER_EPOCH
                            if (dossierUnlocked) {
                                stage = RevealStage.Dossier
                            } else {
                                onAction(
                                    WhodunitAction.StartCharacterReveal(
                                        selfPlayer.id,
                                        roleAssignmentGeneration,
                                    ),
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                RevealStage.Dossier -> {
                    if (!dossierUnlocked || character == null || role == null) {
                        LoadingScreen(Modifier.fillMaxSize())
                    } else {
                        DossierRevealScreen(
                            character = character,
                            role = role,
                            onDone = { runIfEnabled(enabled) { stage = RevealStage.Hide } },
                            modifier = Modifier.fillMaxSize(),
                            allCharacters = payload.characters,
                            deflectionTargets = privateData.deflectionTargets,
                            caseDirection = caseIndex.textDirection,
                            isMultiDevice = true,
                        )
                    }
                }
                RevealStage.Hide -> HideAndPassScreen(
                    nextPlayerName = null,
                    onTap = {
                        runIfEnabled(enabled) {
                            onAction(
                                WhodunitAction.CompleteCharacterReveal(
                                    selfPlayer.id,
                                    roleAssignmentGeneration,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    footer = {
                        PrivacyConcernAffordance(
                            onOpen = { runIfEnabled(enabled) { privacyOpen = true } },
                        )
                    },
                    isMultiDevice = true,
                )
            }
        }
    }
}

// ============================================================================== Rounds ==

@Composable
private fun RoundSegment(
    roundIndex: Int,
    state: WhodunitState,
    payload: WhodunitCase,
    caseIndex: WhodunitCaseIndex,
    viewer: WhodunitViewer,
    onAction: (WhodunitAction) -> Unit,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val clueThisRound = state.public.revealedClues.firstOrNull { it.roundIndex == roundIndex }
    val timer = state.public.timer
    val display = resolveRoundDisplayConfig(
        payload = payload,
        roundIndex = roundIndex,
        playerCount = state.players.size,
    )
    val title = display.title
    val tagline = display.tagline
    val discussionSeconds = display.discussionSeconds
    val authorityLabel = stringResource(
        if (viewer.isMultiDevice) {
            Res.string.round_context_host
        } else {
            Res.string.round_context_table
        },
    )

    val latestState by rememberUpdatedState(state)
    val latestOnAction by rememberUpdatedState(onAction)
    val latestTimer by rememberUpdatedState(timer)
    val timerProvider = remember { { latestTimer } }
    val suspects = remember(state.players, state.public.eliminatedPlayers) {
        val eliminated = state.public.eliminatedPlayers.toSet()
        state.players.filter { it.id !in eliminated }.map { it.displayName }
    }
    val onAdvanceDiscussion = remember {
        { latestOnAction(WhodunitAction.AdvanceFromDiscussion) }
    }
    val timerId = timer?.timerId
    LaunchedEffect(timerId, viewer.isHost, enabled) {
        if (timerId != null && viewer.isHost && enabled) {
            runDiscussionTickerLoop(
                currentState = { latestState },
                submitAction = { latestOnAction(it) },
                timerId = timerId,
            )
        }
    }

    when {
        clueThisRound == null -> RoundTitleCardScreen(
            roundIndex = roundIndex,
            title = title,
            tagline = tagline,
            authorityLabel = authorityLabel,
            onContinue = { onAction(WhodunitAction.RevealNextClue) },
            modifier = modifier,
        )
        timer == null && state.public.voteState == VoteState.Idle -> ClueRevealScreen(
            clue = clueThisRound,
            authorityLabel = authorityLabel,
            onContinue = { onAction(WhodunitAction.StartDiscussionTimer(discussionSeconds)) },
            caseDirection = caseIndex.textDirection,
            modifier = modifier,
        )
        timer != null -> DiscussionScreen(
            timerProvider = timerProvider,
            revealedClues = state.public.revealedClues,
            suspects = suspects,
            authorityLabel = authorityLabel,
            onAdvance = onAdvanceDiscussion,
            caseDirection = caseIndex.textDirection,
            modifier = modifier,
        )
        state.public.voteState is VoteState.Collecting -> VoteSegment(
            state = state,
            players = state.players,
            viewer = viewer,
            onAction = onAction,
            enabled = enabled,
            privacyEpoch = privacyEpoch,
            modifier = modifier,
        )
        state.public.voteState.let { it is VoteState.Resolved && !it.wasKiller } -> {
            val resolved = state.public.voteState as VoteState.Resolved
            val accusedName = state.players
                .firstOrNull { it.id == resolved.accusedPlayerId }
                ?.displayName ?: ""
            EliminationInnocentOutcomeScreen(
                eliminatedPlayerName = accusedName,
                onContinue = { onAction(WhodunitAction.AcknowledgeRevealCard) },
                modifier = modifier,
            )
        }
        else -> RoundTitleCardScreen(
            roundIndex = roundIndex,
            title = title,
            tagline = tagline,
            authorityLabel = authorityLabel,
            onContinue = { onAction(WhodunitAction.RevealNextClue) },
            modifier = modifier,
        )
    }
}

private data class RoundDisplayConfig(
    val title: String,
    val tagline: String,
    val discussionSeconds: Int,
)

@Composable
private fun resolveRoundDisplayConfig(
    payload: WhodunitCase,
    roundIndex: Int,
    playerCount: Int,
): RoundDisplayConfig {
    val round = WhodunitRoundPolicy.authoredRound(payload, roundIndex, playerCount)
    val (defaultTitle, defaultTagline) = defaultRoundTitleAndTagline(roundIndex, playerCount)
    return RoundDisplayConfig(
        title = round?.titleCardText?.takeIf { it.isNotBlank() } ?: defaultTitle,
        tagline = round?.taglineText?.takeIf { it.isNotBlank() } ?: defaultTagline,
        discussionSeconds = WhodunitRoundPolicy.discussionSeconds(
            payload,
            roundIndex,
            playerCount,
        ),
    )
}

@Composable
private fun defaultRoundTitleAndTagline(roundIndex: Int, playerCount: Int): Pair<String, String> {
    val isLast = if (playerCount <= 4) roundIndex >= 3 else roundIndex >= 4
    return when (roundIndex) {
        1 -> stringResource(Res.string.round_default_alibis_title) to
            stringResource(Res.string.round_default_alibis_tagline)
        2 -> stringResource(Res.string.round_default_motives_title) to
            stringResource(Res.string.round_default_motives_tagline)
        3 -> if (isLast) {
            stringResource(Res.string.round_default_final_evidence_title) to
                stringResource(Res.string.round_default_final_evidence_tagline)
        } else {
            stringResource(Res.string.round_default_contradictions_title) to
                stringResource(Res.string.round_default_contradictions_tagline)
        }
        4 -> stringResource(Res.string.round_default_final_evidence_title) to
            stringResource(Res.string.round_default_final_evidence_tagline)
        else -> stringResource(Res.string.round_default_generic_title_format, roundIndex) to ""
    }
}

private const val LAST_BRIEFING_CARD_INDEX = 3
private const val BRIEFING_COMPLETION_INDEX = 4
private const val NO_COVER_EPOCH = -1L

// ============================================================================== Voting ==

@Composable
private fun VoteSegment(
    state: WhodunitState,
    players: List<Player>,
    viewer: WhodunitViewer,
    onAction: (WhodunitAction) -> Unit,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val vote = state.public.voteState as? VoteState.Collecting ?: return
    val presentation = voteTurnPresentation(viewer, vote)
    val nextVoter = when (presentation) {
        is VoteTurnPresentation.LocalBallot -> presentation.voterId
        is VoteTurnPresentation.WaitingForVoter -> presentation.voterId
        VoteTurnPresentation.CloseByHost,
        VoteTurnPresentation.WaitingForHostTally,
        VoteTurnPresentation.Unsupported -> null
    }
    val nextVoterName = nextVoter?.let { id -> players.firstOrNull { it.id == id }?.displayName }
    val nextVoterFallback = stringResource(Res.string.vote_next_voter_fallback)
    val voterFallback = stringResource(Res.string.vote_voter_fallback)
    val latestOnAction by rememberUpdatedState(onAction)

    when (presentation) {
        VoteTurnPresentation.CloseByHost -> {
            LaunchedEffect(enabled) {
                runIfEnabled(enabled) { latestOnAction(WhodunitAction.CloseVote) }
            }
            HideScreen(
                line = stringResource(Res.string.whodunit_vote_counting),
                onTap = null,
                modifier = modifier,
            )
            return
        }
        VoteTurnPresentation.WaitingForHostTally -> {
            HideScreen(
                line = stringResource(Res.string.whodunit_vote_counting),
                onTap = null,
                modifier = modifier,
            )
            return
        }
        is VoteTurnPresentation.WaitingForVoter -> {
            PeerWaitingForHostScreen(
                eyebrow = stringResource(Res.string.peer_waiting_eyebrow),
                title = stringResource(
                    Res.string.peer_vote_waiting_title_format,
                    (nextVoterName ?: nextVoterFallback).asBidiArgument(),
                ),
                body = stringResource(Res.string.peer_vote_waiting_body),
                waitingHint = stringResource(Res.string.peer_waiting_for_host),
                modifier = modifier,
            )
            return
        }
        VoteTurnPresentation.Unsupported -> return
        is VoteTurnPresentation.LocalBallot -> Unit
    }

    val localVoter = presentation.voterId
    var ballotOpen by remember(localVoter, privacyEpoch) { mutableStateOf(false) }
    InPlaceBackHandler(ballotOpen) { ballotOpen = false }
    if (!ballotOpen) {
        VoteHandoffScreen(
            nextVoterName = nextVoterName ?: nextVoterFallback,
            onContinue = { runIfEnabled(enabled) { ballotOpen = true } },
            isMultiDevice = viewer.isMultiDevice,
            modifier = modifier,
        )
    } else {
        val candidates = remember(players, vote.candidatePlayerIds, localVoter) {
            val candidateIds = vote.candidatePlayerIds.toSet()
            players
                .filter { it.id in candidateIds && it.id != localVoter }
                .map { it.id to it.displayName }
        }
        VoteBallotScreen(
            currentVoterName = nextVoterName ?: voterFallback,
            candidates = candidates,
            onVote = { target ->
                runIfEnabled(enabled) {
                    onAction(WhodunitAction.CastVote(localVoter, target))
                    if (!viewer.isMultiDevice) ballotOpen = false
                }
            },
            onRefuse = {
                runIfEnabled(enabled) {
                    onAction(WhodunitAction.RefuseToVote(localVoter))
                    if (!viewer.isMultiDevice) ballotOpen = false
                }
            },
            modifier = modifier,
        )
    }
}

@Composable
private fun TiedRevoteSegment(
    state: WhodunitState,
    onAction: (WhodunitAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tied = state.public.voteState as? VoteState.Tied ?: return
    val tiedNames = tied.tiedPlayerIds.mapNotNull { id ->
        state.players.firstOrNull { it.id == id }?.displayName
    }
    TiedRevoteScreen(
        tiedNames = tiedNames,
        onBeginRevote = { onAction(WhodunitAction.OpenVote) },
        modifier = modifier,
    )
}

private inline fun runIfEnabled(enabled: Boolean, block: () -> Unit) {
    if (enabled) block()
}
