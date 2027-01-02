package com.parlor.games.mafia.ui.flow.passandplay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.engine.state.Player
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.mafia.domain.state.Role
import com.parlor.games.mafia.domain.state.VoteOutcome
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.night_civilian_headline
import com.parlor.games.mafia.resources.night_civilian_instructions
import com.parlor.games.mafia.resources.night_civilian_skip
import com.parlor.games.mafia.resources.night_civilian_submit
import com.parlor.games.mafia.resources.reveal_eyebrow_your_role
import com.parlor.games.mafia.resources.vote_eyebrow
import com.parlor.games.mafia.resources.vote_outcome_all_abstained
import com.parlor.games.mafia.resources.vote_outcome_eliminated
import com.parlor.games.mafia.resources.vote_outcome_max_revotes
import com.parlor.games.mafia.resources.vote_outcome_tied
import com.parlor.games.mafia.resources.vote_revote_eyebrow_format
import com.parlor.games.mafia.resources.waiting_night_eyebrow
import com.parlor.games.mafia.ui.completedMatchOutcome
import com.parlor.games.mafia.ui.screens.announce.NightAnnouncementScreen
import com.parlor.games.mafia.ui.screens.discussion.DiscussionScreen
import com.parlor.games.mafia.ui.screens.handoff.MafiaHideAndPassScreen
import com.parlor.games.mafia.ui.screens.handoff.MafiaRoleRevealGateScreen
import com.parlor.games.mafia.ui.screens.handoff.MafiaRoleRevealHandoffScreen
import com.parlor.games.mafia.ui.screens.night.CivilianSuspectScreen
import com.parlor.games.mafia.ui.screens.night.DetectiveInspectScreen
import com.parlor.games.mafia.ui.screens.night.DetectiveResultScreen
import com.parlor.games.mafia.ui.screens.night.DoctorProtectScreen
import com.parlor.games.mafia.ui.screens.night.MafiaKillVoteScreen
import com.parlor.games.mafia.ui.screens.night.PickableTarget
import com.parlor.games.mafia.ui.screens.night.TargetPickerScreen
import com.parlor.games.mafia.ui.screens.night.isDoctorTargetEligible
import com.parlor.games.mafia.ui.screens.postgame.PostGameScreen
import com.parlor.games.mafia.ui.screens.reveal.PrivateRoleCardScreen
import com.parlor.games.mafia.ui.screens.reveal.roleDisplayName
import com.parlor.games.mafia.ui.screens.setup.MafiaSetupScreen
import com.parlor.games.mafia.ui.screens.vote.VoteAnnouncementScreen
import com.parlor.games.mafia.ui.screens.vote.VoteCastScreen
import org.jetbrains.compose.resources.stringResource

/**
 * Routes the pass-and-play Mafia phase tree.
 *
 * Privacy is enforced by the state model: this router runs on the local host
 * device and inspects [MafiaState.privatePerPlayer] directly only to drive
 * the per-player cycle (who plays next, what their role is). Every private
 * screen is gated by a Handoff → Gate → Screen → Hide ceremony, mandatory
 * between any two consecutive private renderings — including between Mafia
 * members during the coordination pass.
 *
 * Multi-device flows use `ui/flow/multidevice/MafiaMultiDevicePhaseRouter.kt`.
 */
@Composable
internal fun MafiaPassAndPlayPhaseRouter(
    state: MafiaState,
    onAction: (MafiaAction) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
) {
    val dispatchAction: (MafiaAction) -> Unit = { action ->
        if (enabled) onAction(action)
    }
    val displayNames = remember(state.public.roster, state.players) {
        buildDisplayNameMap(state)
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (val phase = state.phase) {
            MafiaPhase.Setup -> SetupSegment(
                state = state,
                onAction = dispatchAction,
                modifier = Modifier.fillMaxSize(),
            )

            MafiaPhase.RoleAssignment -> RoleAssignmentSegment(
                state = state,
                displayNames = displayNames,
                enabled = enabled,
                privacyEpoch = privacyEpoch,
                onAction = dispatchAction,
                modifier = Modifier.fillMaxSize(),
            )

            is MafiaPhase.Night -> NightSegment(
                state = state,
                phase = phase,
                displayNames = displayNames,
                enabled = enabled,
                privacyEpoch = privacyEpoch,
                onAction = dispatchAction,
                modifier = Modifier.fillMaxSize(),
            )

            is MafiaPhase.NightAnnouncement -> NightAnnouncementSegment(
                state = state,
                phase = phase,
                displayNames = displayNames,
                onAction = dispatchAction,
                modifier = Modifier.fillMaxSize(),
            )

            is MafiaPhase.Discussion -> DiscussionSegment(
                state = state,
                phase = phase,
                onAction = dispatchAction,
                isHost = true,
                modifier = Modifier.fillMaxSize(),
            )

            is MafiaPhase.Voting -> VotingSegment(
                state = state,
                phase = phase,
                displayNames = displayNames,
                enabled = enabled,
                privacyEpoch = privacyEpoch,
                onAction = dispatchAction,
                modifier = Modifier.fillMaxSize(),
            )

            is MafiaPhase.VoteAnnouncement -> VoteAnnouncementSegment(
                state = state,
                phase = phase,
                displayNames = displayNames,
                onAction = dispatchAction,
                modifier = Modifier.fillMaxSize(),
            )

            MafiaPhase.PostGame -> {
                val finalRoleList = remember(state.players, state.privatePerPlayer) {
                    finalRoles(state)
                }
                PostGameScreen(
                    winner = state.public.winner,
                    finalRoles = finalRoleList,
                    summary = state.completedMatchOutcome(),
                    onExit = onLeave,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

// =============================================================================== Setup ==

@Composable
private fun SetupSegment(
    state: MafiaState,
    onAction: (MafiaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    MafiaSetupScreen(
        playerCount = state.players.size,
        initialSettings = state.public.settings,
        onStart = { chosen -> onAction(MafiaAction.ConfigureAndStart(chosen)) },
        modifier = modifier,
    )
}

// ====================================================================== Role assignment ==

private enum class RevealStage { Handoff, Gate, Reveal, Hide }

@Composable
private fun RoleAssignmentSegment(
    state: MafiaState,
    displayNames: Map<PlayerId, String>,
    enabled: Boolean,
    privacyEpoch: Long,
    onAction: (MafiaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pending = remember(state.players, state.public.droppedPlayers, state.privatePerPlayer) {
        state.players
            .filter { it.id !in state.public.droppedPlayers }
            .filter { state.privatePerPlayer[it.id]?.roleAcknowledged != true }
    }

    val current = pending.firstOrNull()
    if (current == null) {
        LaunchedEffect(enabled) {
            if (enabled) onAction(MafiaAction.AdvanceFromRoleAssignment)
        }
        MafiaLoadingScreen(modifier)
        return
    }

    val next = pending.getOrNull(1)
    val priv = state.privatePerPlayer[current.id]
    if (priv == null) {
        MafiaLoadingScreen(modifier)
        return
    }

    var stage by remember(current.id, privacyEpoch) { mutableStateOf(RevealStage.Handoff) }
    InPlaceBackHandler(stage == RevealStage.Reveal || stage == RevealStage.Gate) {
        stage = RevealStage.Handoff
    }
    val knownTeammateNames = remember(priv.knownTeammates, displayNames) {
        priv.knownTeammates.mapNotNull(displayNames::get)
    }

    when (stage) {
        RevealStage.Handoff -> MafiaRoleRevealHandoffScreen(
            playerName = current.displayName,
            onContinue = { stage = RevealStage.Gate },
            modifier = modifier,
        )

        RevealStage.Gate -> MafiaRoleRevealGateScreen(
            playerName = current.displayName,
            eyebrow = stringResource(Res.string.reveal_eyebrow_your_role),
            onRevealed = { stage = RevealStage.Reveal },
            modifier = modifier,
        )

        RevealStage.Reveal -> PrivateRoleCardScreen(
            playerName = current.displayName,
            role = priv.role,
            team = priv.team,
            knownTeammateNames = knownTeammateNames,
            onAcknowledged = { stage = RevealStage.Hide },
            modifier = modifier,
        )

        RevealStage.Hide -> MafiaHideAndPassScreen(
            nextPlayerName = next?.displayName,
            onTap = { onAction(MafiaAction.AcknowledgeRoleViewed(current.id)) },
            modifier = modifier,
        )
    }
}

// =============================================================================== Night ==

private enum class NightStage { Handoff, Gate, Choose, Hide }

@Composable
private fun NightSegment(
    state: MafiaState,
    phase: MafiaPhase.Night,
    displayNames: Map<PlayerId, String>,
    enabled: Boolean,
    privacyEpoch: Long,
    onAction: (MafiaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val aliveActive = remember(state.public.roster, state.public.droppedPlayers, state.players) {
        aliveActivePlayers(state)
    }
    var revoteVisited by rememberSaveable(
        phase.day,
        phase.mafiaCoordinationRound,
        stateSaver = PlayerIdSetSaver,
    ) {
        mutableStateOf(emptySet<PlayerId>())
    }
    var inlineDetectiveId by remember(phase.day, phase.mafiaCoordinationRound, privacyEpoch) {
        mutableStateOf<PlayerId?>(null)
    }
    val pending = remember(state, phase, revoteVisited) {
        pendingNightPlayers(state, phase, revoteVisited)
    }

    val pendingDetective = aliveActive.firstOrNull { player ->
        val private = state.privatePerPlayer[player.id]
        private?.role == Role.Detective &&
            private.pendingDetectiveResult != null &&
            !private.detectiveResultAcknowledged
    }
    if (pendingDetective != null) {
        DetectivePrivateResultSegment(
            detective = pendingDetective,
            state = state,
            displayNames = displayNames,
            privacyEpoch = privacyEpoch,
            skipCover = inlineDetectiveId == pendingDetective.id,
            nextPlayerName = pending.firstOrNull()?.displayName,
            onAction = { action ->
                inlineDetectiveId = null
                onAction(action)
            },
            modifier = modifier,
        )
        return
    }

    val current = pending.firstOrNull()
    if (current == null) {
        LaunchedEffect(phase, enabled) {
            if (enabled) onAction(MafiaAction.ResolveNight)
        }
        MafiaLoadingScreen(modifier)
        return
    }

    val next = pending.getOrNull(1)
    val priv = state.privatePerPlayer[current.id]
    if (priv == null) {
        MafiaLoadingScreen(modifier)
        return
    }

    var stage by remember(phase, current.id, privacyEpoch) {
        mutableStateOf(NightStage.Handoff)
    }
    var pendingChoice by remember(phase, current.id, privacyEpoch) {
        mutableStateOf<NightChoice?>(null)
    }
    InPlaceBackHandler(stage == NightStage.Choose || stage == NightStage.Gate) {
        stage = NightStage.Handoff
    }
    val isRevoteDecoy = phase.mafiaCoordinationRound >= 2 && priv.role != Role.Mafia

    when (stage) {
        NightStage.Handoff -> MafiaRoleRevealHandoffScreen(
            playerName = current.displayName,
            onContinue = { stage = NightStage.Gate },
            modifier = modifier,
        )

        NightStage.Gate -> MafiaRoleRevealGateScreen(
            playerName = current.displayName,
            eyebrow = stringResource(Res.string.waiting_night_eyebrow),
            onRevealed = { stage = NightStage.Choose },
            modifier = modifier,
        )

        NightStage.Choose -> NightChooseScreen(
            current = current,
            currentRole = priv.role,
            state = state,
            phase = phase,
            aliveActive = aliveActive,
            displayNames = displayNames,
            onSubmit = { target ->
                if (!isRevoteDecoy && priv.role == Role.Detective && target != null) {
                    if (enabled) {
                        inlineDetectiveId = current.id
                        onAction(MafiaAction.SubmitDetectiveInspect(current.id, target))
                    }
                } else {
                    pendingChoice = NightChoice(role = priv.role, target = target)
                    stage = NightStage.Hide
                }
            },
            modifier = modifier,
        )

        NightStage.Hide -> MafiaHideAndPassScreen(
            nextPlayerName = next?.displayName,
            onTap = {
                if (isRevoteDecoy) {
                    if (enabled) revoteVisited = revoteVisited + current.id
                    return@MafiaHideAndPassScreen
                }
                val choice = pendingChoice ?: return@MafiaHideAndPassScreen
                onAction(actionFor(choice.role, current.id, choice.target))
            },
            modifier = modifier,
        )
    }
}

private data class NightChoice(val role: Role, val target: PlayerId?)

private fun actionFor(role: Role, by: PlayerId, target: PlayerId?): MafiaAction = when (role) {
    Role.Mafia -> MafiaAction.SubmitMafiaKillVote(by, target)
    Role.Detective -> MafiaAction.SubmitDetectiveInspect(by, target)
    Role.Doctor -> MafiaAction.SubmitDoctorProtect(by, target)
    Role.Civilian -> MafiaAction.SubmitCivilianSuspicion(by, target)
}

@Composable
private fun NightChooseScreen(
    current: Player,
    currentRole: Role,
    state: MafiaState,
    phase: MafiaPhase.Night,
    aliveActive: List<Player>,
    displayNames: Map<PlayerId, String>,
    onSubmit: (PlayerId?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = state.public.settings
    val aliveIds = remember(aliveActive) { aliveActive.map { it.id } }

    if (phase.mafiaCoordinationRound >= 2 && currentRole != Role.Mafia) {
        val targets = remember(aliveIds, current.id, displayNames) {
            aliveIds
                .filter { it != current.id }
                .map { id -> PickableTarget(id = id, name = displayNames[id] ?: id.raw) }
        }
        TargetPickerScreen(
            eyebrow = stringResource(Res.string.waiting_night_eyebrow),
            headline = stringResource(Res.string.night_civilian_headline),
            instructions = stringResource(Res.string.night_civilian_instructions),
            targets = targets,
            submitLabel = stringResource(Res.string.night_civilian_submit),
            onSubmit = onSubmit,
            allowSkip = true,
            skipLabel = stringResource(Res.string.night_civilian_skip),
            modifier = modifier,
        )
        return
    }

    when (currentRole) {
        Role.Mafia -> {
            val targets = remember(aliveIds, current.id, settings.mafiaCanTargetMafia, state.privatePerPlayer, displayNames) {
                targetsForMafia(aliveIds, state, current.id, settings.mafiaCanTargetMafia, displayNames)
            }
            val priv = state.privatePerPlayer[current.id]
            val coordination = priv?.mafiaCoordination
            MafiaKillVoteScreen(
                voterName = current.displayName,
                targets = targets,
                coordinationRound = phase.mafiaCoordinationRound,
                previousRoundTally = coordination?.previousRoundTally,
                targetNameLookup = { id -> displayNames[id] ?: id.raw },
                onSubmit = onSubmit,
                modifier = modifier,
            )
        }

        Role.Detective -> {
            val targets = remember(aliveIds, current.id, settings.detectiveCanInspectSelf, displayNames) {
                aliveIds
                    .filter { settings.detectiveCanInspectSelf || it != current.id }
                    .map { id -> PickableTarget(id = id, name = displayNames[id] ?: id.raw) }
            }
            DetectiveInspectScreen(
                detectiveName = current.displayName,
                targets = targets,
                onSubmit = onSubmit,
                modifier = modifier,
            )
        }

        Role.Doctor -> {
            val previousTarget = state.privatePerPlayer[current.id]?.previousDoctorProtect
            val targets = remember(aliveIds, current.id, previousTarget, settings, displayNames) {
                aliveIds
                    .filter { isDoctorTargetEligible(it, current.id, previousTarget, settings) }
                    .map { id -> PickableTarget(id = id, name = displayNames[id] ?: id.raw) }
            }
            DoctorProtectScreen(
                doctorName = current.displayName,
                targets = targets,
                onSubmit = onSubmit,
                modifier = modifier,
            )
        }

        Role.Civilian -> {
            val targets = remember(aliveIds, current.id, displayNames) {
                aliveIds
                    .filter { it != current.id }
                    .map { id -> PickableTarget(id = id, name = displayNames[id] ?: id.raw) }
            }
            CivilianSuspectScreen(
                civilianName = current.displayName,
                targets = targets,
                onSubmit = onSubmit,
                modifier = modifier,
            )
        }
    }
}

private fun targetsForMafia(
    aliveIds: List<PlayerId>,
    state: MafiaState,
    voterId: PlayerId,
    mafiaCanTargetMafia: Boolean,
    displayNames: Map<PlayerId, String>,
): List<PickableTarget> {
    val mafiaIds = state.privatePerPlayer
        .filterValues { it.role == Role.Mafia }
        .keys
    return aliveIds
        .filter { id -> id != voterId && (mafiaCanTargetMafia || id !in mafiaIds) }
        .map { id -> PickableTarget(id = id, name = displayNames[id] ?: id.raw) }
}

// ==================================================================== Night announcement ==

@Composable
private fun NightAnnouncementSegment(
    state: MafiaState,
    phase: MafiaPhase.NightAnnouncement,
    displayNames: Map<PlayerId, String>,
    onAction: (MafiaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val announcement = state.public.lastNight
    if (announcement == null || announcement.day != phase.day) {
        MafiaLoadingScreen(modifier)
        return
    }
    val killedName = announcement.killedPlayerId?.let(displayNames::get)
    val revealedRole = announcement.killedPlayerId
        ?.let { id -> state.public.roster.firstOrNull { it.playerId == id }?.revealedRole }

    NightAnnouncementScreen(
        day = phase.day,
        killedPlayerName = killedName,
        revealedRole = revealedRole,
        wasSaved = announcement.wasSaved,
        onAcknowledged = { onAction(MafiaAction.OpenDiscussion) },
        modifier = modifier,
    )
}

@Composable
private fun DetectivePrivateResultSegment(
    detective: Player,
    state: MafiaState,
    displayNames: Map<PlayerId, String>,
    privacyEpoch: Long,
    onAction: (MafiaAction) -> Unit,
    modifier: Modifier = Modifier,
    skipCover: Boolean = false,
    nextPlayerName: String? = null,
) {
    val priv = state.privatePerPlayer[detective.id]
    val result = priv?.pendingDetectiveResult
    if (result == null) {
        MafiaLoadingScreen(modifier)
        return
    }

    var stage by remember(detective.id, result.day, privacyEpoch, skipCover) {
        mutableStateOf(if (skipCover) RevealStage.Reveal else RevealStage.Handoff)
    }
    InPlaceBackHandler(stage == RevealStage.Reveal || stage == RevealStage.Gate) {
        stage = RevealStage.Handoff
    }
    val inspectedName = displayNames[result.target] ?: result.target.raw

    when (stage) {
        RevealStage.Handoff -> MafiaRoleRevealHandoffScreen(
            playerName = detective.displayName,
            onContinue = { stage = RevealStage.Gate },
            modifier = modifier,
        )

        RevealStage.Gate -> MafiaRoleRevealGateScreen(
            playerName = detective.displayName,
            eyebrow = stringResource(Res.string.waiting_night_eyebrow),
            onRevealed = { stage = RevealStage.Reveal },
            modifier = modifier,
        )

        RevealStage.Reveal -> DetectiveResultScreen(
            detectiveName = detective.displayName,
            inspectedName = inspectedName,
            seesAs = result.seesAs,
            onAcknowledged = { stage = RevealStage.Hide },
            modifier = modifier,
        )

        RevealStage.Hide -> MafiaHideAndPassScreen(
            nextPlayerName = nextPlayerName,
            onTap = { onAction(MafiaAction.AcknowledgeDetectiveResult(detective.id)) },
            modifier = modifier,
        )
    }
}

// ========================================================================== Discussion ==

@Composable
private fun DiscussionSegment(
    state: MafiaState,
    phase: MafiaPhase.Discussion,
    onAction: (MafiaAction) -> Unit,
    isHost: Boolean,
    modifier: Modifier = Modifier,
) {
    val (aliveNames, deadNames) = remember(state.public.roster, state.public.droppedPlayers) {
        val (alive, dead) = state.public.roster
            .filter { it.playerId !in state.public.droppedPlayers }
            .partition { it.alive }
        alive.map { it.displayName } to dead.map { it.displayName }
    }

    DiscussionScreen(
        day = phase.day,
        aliveNames = aliveNames,
        deadNames = deadNames,
        timerLabel = null,
        isHost = isHost,
        onOpenVote = { onAction(MafiaAction.OpenVote) },
        modifier = modifier,
    )
}

// ============================================================================== Voting ==

private enum class VoteStage { Handoff, Gate, Cast, Hide }

@Composable
private fun VotingSegment(
    state: MafiaState,
    phase: MafiaPhase.Voting,
    displayNames: Map<PlayerId, String>,
    enabled: Boolean,
    privacyEpoch: Long,
    onAction: (MafiaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vote = state.public.activeVote
    if (vote == null || vote.day != phase.day) {
        MafiaLoadingScreen(modifier)
        return
    }
    val nextVoter = vote.ballot.firstOrNull { id ->
        id !in vote.castSoFar.keys && id !in vote.abstained
    }
    if (nextVoter == null) {
        LaunchedEffect(phase, enabled) {
            if (enabled) onAction(MafiaAction.CloseVote)
        }
        MafiaLoadingScreen(modifier)
        return
    }
    val voterName = displayNames[nextVoter] ?: nextVoter.raw

    var stage by remember(phase, nextVoter, privacyEpoch) { mutableStateOf(VoteStage.Handoff) }
    var pendingBallot by remember(phase, nextVoter, privacyEpoch) { mutableStateOf<PendingBallot?>(null) }
    InPlaceBackHandler(stage == VoteStage.Cast || stage == VoteStage.Gate) {
        stage = VoteStage.Handoff
    }

    val nextAfter = vote.ballot.firstOrNull { id ->
        id != nextVoter && id !in vote.castSoFar.keys && id !in vote.abstained
    }
    val candidates = remember(vote.candidates, state.public.settings.allowSelfVote, nextVoter, displayNames) {
        candidatesFor(state.public.settings.allowSelfVote, vote.candidates, nextVoter, displayNames)
    }
    val eliminatedNames = remember(state.public.roster, state.public.droppedPlayers) {
        state.public.roster
            .filter { !it.alive && it.playerId !in state.public.droppedPlayers }
            .map { it.displayName }
    }

    when (stage) {
        VoteStage.Handoff -> MafiaRoleRevealHandoffScreen(
            playerName = voterName,
            onContinue = { stage = VoteStage.Gate },
            modifier = modifier,
        )

        VoteStage.Gate -> MafiaRoleRevealGateScreen(
            playerName = voterName,
            eyebrow = if (phase.revoteRound > 0) {
                stringResource(Res.string.vote_revote_eyebrow_format, phase.revoteRound)
            } else {
                stringResource(Res.string.vote_eyebrow)
            },
            onRevealed = { stage = VoteStage.Cast },
            modifier = modifier,
        )

        VoteStage.Cast -> VoteCastScreen(
            voterName = voterName,
            candidates = candidates,
            revoteRound = phase.revoteRound,
            eliminated = eliminatedNames,
            onCast = { target ->
                pendingBallot = PendingBallot(target = target, abstain = false)
                stage = VoteStage.Hide
            },
            onAbstain = {
                pendingBallot = PendingBallot(target = null, abstain = true)
                stage = VoteStage.Hide
            },
            modifier = modifier,
        )

        VoteStage.Hide -> MafiaHideAndPassScreen(
            nextPlayerName = nextAfter?.let(displayNames::get),
            onTap = {
                val ballot = pendingBallot ?: return@MafiaHideAndPassScreen
                if (ballot.abstain || ballot.target == null) {
                    onAction(MafiaAction.AbstainVote(nextVoter))
                } else {
                    onAction(MafiaAction.CastVote(nextVoter, ballot.target))
                }
            },
            modifier = modifier,
        )
    }
}

private data class PendingBallot(val target: PlayerId?, val abstain: Boolean)

private fun candidatesFor(
    allowSelfVote: Boolean,
    candidates: List<PlayerId>,
    voter: PlayerId,
    displayNames: Map<PlayerId, String>,
): List<PickableTarget> = candidates
    .filter { allowSelfVote || it != voter }
    .map { id -> PickableTarget(id = id, name = displayNames[id] ?: id.raw) }

// ===================================================================== Vote announcement ==

@Composable
private fun VoteAnnouncementSegment(
    state: MafiaState,
    phase: MafiaPhase.VoteAnnouncement,
    displayNames: Map<PlayerId, String>,
    onAction: (MafiaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val announcement = state.public.lastVote
    if (announcement == null || announcement.day != phase.day) {
        MafiaLoadingScreen(modifier)
        return
    }
    val eliminated = announcement.eliminatedPlayerId
    val eliminatedName = eliminated?.let(displayNames::get)
    val eliminatedRole = eliminated
        ?.let { id -> state.public.roster.firstOrNull { it.playerId == id }?.revealedRole }
        ?.let { roleDisplayName(it) }
    val outcomeLine = outcomeLine(announcement.outcome)

    VoteAnnouncementScreen(
        day = phase.day,
        tally = announcement.tally,
        nameLookup = { id -> displayNames[id] ?: id.raw },
        eliminatedName = eliminatedName,
        eliminatedRole = eliminatedRole,
        outcomeLine = outcomeLine,
        onAcknowledged = { onAction(MafiaAction.AdvanceFromVoteAnnouncement) },
        modifier = modifier,
    )
}

@Composable
private fun outcomeLine(outcome: VoteOutcome): String = when (outcome) {
    VoteOutcome.Eliminated -> stringResource(Res.string.vote_outcome_eliminated)
    VoteOutcome.SkippedDueToTie -> stringResource(Res.string.vote_outcome_tied)
    VoteOutcome.MaxRevotesReached -> stringResource(Res.string.vote_outcome_max_revotes)
    VoteOutcome.AllAbstained -> stringResource(Res.string.vote_outcome_all_abstained)
}

// ============================================================================== Helpers ==

private fun aliveActivePlayers(state: MafiaState): List<Player> {
    val aliveSet = state.public.roster
        .filter { it.alive && it.playerId !in state.public.droppedPlayers }
        .map { it.playerId }
        .toSet()
    return state.players
        .filter { it.id in aliveSet }
        .sortedBy { it.seat }
}

/**
 * Canonical pass-and-play night queue.
 *
 * A Mafia/round-1 player disappears from this list only after the reducer
 * commits their action. During a round-2 Mafia coordination revote, every
 * living active seat stays in seat order using local [revoteVisited] tracking
 * for non-Mafia seats so pass-and-play handoffs never expose who is Mafia.
 */
internal fun pendingNightPlayers(
    state: MafiaState,
    phase: MafiaPhase.Night,
    revoteVisited: Set<PlayerId> = emptySet(),
): List<Player> {
    val eligible = aliveActivePlayers(state)
    return eligible.filter { player ->
        val private = state.privatePerPlayer[player.id] ?: return@filter true
        if (phase.mafiaCoordinationRound < 2 || private.role == Role.Mafia) {
            !private.nightChoiceSubmitted
        } else {
            player.id !in revoteVisited
        }
    }
}

private val PlayerIdSetSaver: Saver<Set<PlayerId>, Any> = listSaver<Set<PlayerId>, String>(
    save = { ids -> ids.map { it.raw } },
    restore = { saved -> saved.map(::PlayerId).toSet() },
)

private fun buildDisplayNameMap(state: MafiaState): Map<PlayerId, String> =
    buildMap(state.public.roster.size + state.players.size) {
        state.players.forEach { put(it.id, it.displayName) }
        state.public.roster.forEach { put(it.playerId, it.displayName) }
    }

private fun finalRoles(state: MafiaState): List<Pair<String, Role>> =
    state.players.mapNotNull { p ->
        val priv = state.privatePerPlayer[p.id] ?: return@mapNotNull null
        p.displayName to priv.role
    }
