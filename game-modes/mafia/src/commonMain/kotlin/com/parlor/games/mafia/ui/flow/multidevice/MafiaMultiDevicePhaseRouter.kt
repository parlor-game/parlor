package com.parlor.games.mafia.ui.flow.multidevice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.state.Player
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.settings.MafiaSettings
import com.parlor.games.mafia.domain.state.MafiaPrivate
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.mafia.domain.state.PublicPlayerSlot
import com.parlor.games.mafia.domain.state.Role
import com.parlor.games.mafia.domain.state.VoteOutcome
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.reveal_eyebrow_your_role
import com.parlor.games.mafia.resources.vote_outcome_all_abstained
import com.parlor.games.mafia.resources.vote_outcome_eliminated
import com.parlor.games.mafia.resources.vote_outcome_max_revotes
import com.parlor.games.mafia.resources.vote_outcome_tied
import com.parlor.games.mafia.resources.waiting_day_eyebrow_format
import com.parlor.games.mafia.resources.waiting_day_others_body
import com.parlor.games.mafia.resources.waiting_day_vote_eyebrow_format
import com.parlor.games.mafia.resources.waiting_eliminated_body
import com.parlor.games.mafia.resources.waiting_eliminated_headline
import com.parlor.games.mafia.resources.waiting_host_configuring_body
import com.parlor.games.mafia.resources.waiting_host_configuring_headline
import com.parlor.games.mafia.resources.waiting_night_eyebrow
import com.parlor.games.mafia.resources.waiting_night_pending_body
import com.parlor.games.mafia.resources.waiting_night_pending_headline
import com.parlor.games.mafia.resources.waiting_night_submitted_body
import com.parlor.games.mafia.resources.waiting_night_submitted_headline
import com.parlor.games.mafia.resources.waiting_not_voting_headline
import com.parlor.games.mafia.resources.waiting_role_others_body
import com.parlor.games.mafia.resources.waiting_role_others_headline
import com.parlor.games.mafia.resources.waiting_role_pending_headline
import com.parlor.games.mafia.resources.waiting_roles_eyebrow
import com.parlor.games.mafia.resources.waiting_setup_eyebrow
import com.parlor.games.mafia.resources.waiting_vote_cast_body
import com.parlor.games.mafia.resources.waiting_vote_cast_headline
import com.parlor.games.mafia.resources.waiting_vote_eyebrow
import com.parlor.games.mafia.resources.waiting_vote_pending_headline
import com.parlor.games.mafia.ui.completedMatchOutcome
import com.parlor.games.mafia.ui.screens.announce.NightAnnouncementScreen
import com.parlor.games.mafia.ui.screens.discussion.DiscussionScreen
import com.parlor.games.mafia.ui.screens.handoff.MafiaRoleRevealGateScreen
import com.parlor.games.mafia.ui.screens.night.CivilianSuspectScreen
import com.parlor.games.mafia.ui.screens.night.DetectiveInspectScreen
import com.parlor.games.mafia.ui.screens.night.DetectiveResultScreen
import com.parlor.games.mafia.ui.screens.night.DoctorProtectScreen
import com.parlor.games.mafia.ui.screens.night.MafiaKillVoteScreen
import com.parlor.games.mafia.ui.screens.night.PickableTarget
import com.parlor.games.mafia.ui.screens.night.isDoctorTargetEligible
import com.parlor.games.mafia.ui.screens.postgame.PostGameScreen
import com.parlor.games.mafia.ui.screens.reveal.PrivateRoleCardScreen
import com.parlor.games.mafia.ui.screens.reveal.roleDisplayName
import com.parlor.games.mafia.ui.screens.setup.MafiaSetupScreen
import com.parlor.games.mafia.ui.screens.vote.VoteAnnouncementScreen
import com.parlor.games.mafia.ui.screens.vote.VoteCastScreen
import org.jetbrains.compose.resources.stringResource

/**
 * Multi-device phase router. Renders the right screen for [selfPlayerId]
 * given the current public phase. Both the host and peers use this router —
 * the projection policy already stripped state correctly per device, so the
 * router treats them identically.
 *
 * The router is **structurally** privacy-safe: a peer never sees another
 * peer's MafiaPrivate because the wire codec never transmits it.
 *
 * Gated host advances (including night resolution and vote closure) remain
 * owned by the retained host progression driver rather than by UI buttons.
 */
@Composable
internal fun MafiaMultiDevicePhaseRouter(
    state: MafiaState,
    selfPlayerId: PlayerId,
    isHost: Boolean,
    onAction: (MafiaAction) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    privacyEpoch: Long = 0L,
    returnToParty: Boolean = false,
) {
    val dispatchAction: (MafiaAction) -> Unit = { action ->
        if (enabled) onAction(action)
    }
    val displayNames = remember(state.public.roster, state.players) {
        buildDisplayNameMap(state)
    }

    Box(modifier = modifier.fillMaxSize()) {
        val phase = state.phase
        val self = state.players.firstOrNull { it.id == selfPlayerId }
        val selfPrivate = state.privatePerPlayer[selfPlayerId]
        val selfSlot = state.public.roster.firstOrNull { it.playerId == selfPlayerId }

        when (phase) {
            MafiaPhase.Setup -> SetupSegment(
                state = state,
                isHost = isHost,
                onAction = dispatchAction,
            )

            MafiaPhase.RoleAssignment -> RoleAssignmentSegment(
                self = self,
                priv = selfPrivate,
                displayNames = displayNames,
                privacyEpoch = privacyEpoch,
                onAction = dispatchAction,
            )

            is MafiaPhase.Night -> NightSegment(
                phase = phase,
                state = state,
                self = self,
                selfSlot = selfSlot,
                priv = selfPrivate,
                displayNames = displayNames,
                enabled = enabled,
                privacyEpoch = privacyEpoch,
                onAction = dispatchAction,
            )

            is MafiaPhase.NightAnnouncement -> NightAnnouncementSegment(
                day = phase.day,
                state = state,
                selfPlayerId = selfPlayerId,
                priv = selfPrivate,
                displayNames = displayNames,
                onAction = dispatchAction,
            )

            is MafiaPhase.Discussion -> {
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
                    onOpenVote = { dispatchAction(MafiaAction.OpenVote) },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            is MafiaPhase.Voting -> VotingSegment(
                phase = phase,
                state = state,
                self = self,
                selfSlot = selfSlot,
                displayNames = displayNames,
                onAction = dispatchAction,
            )

            is MafiaPhase.VoteAnnouncement -> VoteAnnouncementSegment(
                day = phase.day,
                state = state,
                selfPlayerId = selfPlayerId,
                priv = selfPrivate,
                displayNames = displayNames,
                onAction = dispatchAction,
            )

            MafiaPhase.PostGame -> {
                val finalRoleList = remember(state.public.roster) { finalRoles(state) }
                PostGameScreen(
                    winner = state.public.winner,
                    finalRoles = finalRoleList,
                    summary = state.completedMatchOutcome(),
                    onExit = onLeave,
                    modifier = Modifier.fillMaxSize(),
                    returnToParty = returnToParty,
                )
            }
        }
    }
}

// =============================================================================== Setup ==

@Composable
private fun SetupSegment(
    state: MafiaState,
    isHost: Boolean,
    onAction: (MafiaAction) -> Unit,
) {
    if (isHost) {
        MafiaSetupScreen(
            playerCount = state.players.size,
            initialSettings = state.public.settings,
            onStart = { chosen -> onAction(MafiaAction.ConfigureAndStart(chosen)) },
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_setup_eyebrow),
            headline = stringResource(Res.string.waiting_host_configuring_headline),
            body = stringResource(Res.string.waiting_host_configuring_body),
        )
    }
}

// ====================================================================== Role assignment ==

@Composable
private fun RoleAssignmentSegment(
    self: Player?,
    priv: MafiaPrivate?,
    displayNames: Map<PlayerId, String>,
    privacyEpoch: Long,
    onAction: (MafiaAction) -> Unit,
) {
    if (self == null || priv == null) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_roles_eyebrow),
            headline = stringResource(Res.string.waiting_role_pending_headline),
        )
        return
    }
    if (priv.roleAcknowledged) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_roles_eyebrow),
            headline = stringResource(Res.string.waiting_role_others_headline),
            body = stringResource(Res.string.waiting_role_others_body),
        )
        return
    }
    val knownTeammateNames = remember(priv.knownTeammates, displayNames) {
        priv.knownTeammates.mapNotNull(displayNames::get)
    }
    MafiaPrivateAcknowledgement(
        player = self,
        eyebrow = stringResource(Res.string.reveal_eyebrow_your_role),
        onAcknowledged = { onAction(MafiaAction.AcknowledgeRoleViewed(self.id)) },
        privacyEpoch = privacyEpoch,
    ) { onHidden ->
        PrivateRoleCardScreen(
            playerName = self.displayName,
            role = priv.role,
            team = priv.team,
            knownTeammateNames = knownTeammateNames,
            onAcknowledged = onHidden,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// =============================================================================== Night ==

@Composable
private fun NightSegment(
    phase: MafiaPhase.Night,
    state: MafiaState,
    self: Player?,
    selfSlot: PublicPlayerSlot?,
    priv: MafiaPrivate?,
    displayNames: Map<PlayerId, String>,
    enabled: Boolean,
    privacyEpoch: Long,
    onAction: (MafiaAction) -> Unit,
) {
    if (self == null || priv == null) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_night_eyebrow),
            headline = stringResource(Res.string.waiting_night_pending_headline),
            body = stringResource(Res.string.waiting_night_pending_body),
        )
        return
    }
    val alive = selfSlot?.alive == true
    if (!alive) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_night_eyebrow),
            headline = stringResource(Res.string.waiting_eliminated_headline),
            body = stringResource(Res.string.waiting_eliminated_body),
        )
        return
    }

    var inlineDetectiveResult by remember(phase, self.id, privacyEpoch) { mutableStateOf(false) }

    // Detective who already inspected this night: show the private result first.
    val detectiveResult = priv.pendingDetectiveResult
    if (detectiveResult != null && !priv.detectiveResultAcknowledged) {
        MafiaPrivateAcknowledgement(
            player = self,
            eyebrow = stringResource(Res.string.waiting_night_eyebrow),
            onAcknowledged = {
                inlineDetectiveResult = false
                onAction(MafiaAction.AcknowledgeDetectiveResult(self.id))
            },
            privacyEpoch = privacyEpoch,
            initialRevealed = inlineDetectiveResult,
            onCovered = { inlineDetectiveResult = false },
        ) { onHidden ->
            DetectiveResultScreen(
                detectiveName = self.displayName,
                inspectedName = displayNames[detectiveResult.target] ?: detectiveResult.target.raw,
                seesAs = detectiveResult.seesAs,
                onAcknowledged = onHidden,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    // Gate on nightChoiceSubmitted (not pendingNightChoice): Civilians and any
    // role that Skips leave pendingNightChoice null yet have submitted.
    if (priv.nightChoiceSubmitted) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_night_eyebrow),
            headline = stringResource(Res.string.waiting_night_submitted_headline),
            body = stringResource(Res.string.waiting_night_submitted_body),
        )
        return
    }

    var revealed by remember(phase, self.id, privacyEpoch) { mutableStateOf(false) }
    InPlaceBackHandler(revealed) {
        revealed = false
        inlineDetectiveResult = false
    }
    if (!revealed) {
        MafiaRoleRevealGateScreen(
            playerName = self.displayName,
            eyebrow = stringResource(Res.string.waiting_night_eyebrow),
            onRevealed = { revealed = true },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }

    val targets = remember(
        state.public.roster,
        state.public.droppedPlayers,
        state.public.settings,
        self.id,
        priv.role,
        priv.knownTeammates,
        priv.previousDoctorProtect,
    ) {
        buildTargets(
            state = state,
            selfPlayerId = self.id,
            role = priv.role,
            settings = state.public.settings,
        )
    }
    when (priv.role) {
        Role.Mafia -> MafiaKillVoteScreen(
            voterName = self.displayName,
            targets = targets,
            coordinationRound = phase.mafiaCoordinationRound,
            previousRoundTally = priv.mafiaCoordination?.previousRoundTally,
            targetNameLookup = { id -> displayNames[id] ?: id.raw },
            onSubmit = { picked -> onAction(MafiaAction.SubmitMafiaKillVote(self.id, picked)) },
            modifier = Modifier.fillMaxSize(),
        )

        Role.Doctor -> DoctorProtectScreen(
            doctorName = self.displayName,
            targets = targets,
            onSubmit = { picked -> onAction(MafiaAction.SubmitDoctorProtect(self.id, picked)) },
            modifier = Modifier.fillMaxSize(),
        )

        Role.Detective -> DetectiveInspectScreen(
            detectiveName = self.displayName,
            targets = targets,
            onSubmit = { picked ->
                if (enabled && picked != null) inlineDetectiveResult = true
                onAction(MafiaAction.SubmitDetectiveInspect(self.id, picked))
            },
            modifier = Modifier.fillMaxSize(),
        )

        Role.Civilian -> CivilianSuspectScreen(
            civilianName = self.displayName,
            targets = targets,
            onSubmit = { picked -> onAction(MafiaAction.SubmitCivilianSuspicion(self.id, picked)) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// ===================================================================== Night announce ==

@Composable
private fun NightAnnouncementSegment(
    day: Int,
    state: MafiaState,
    selfPlayerId: PlayerId,
    priv: MafiaPrivate?,
    displayNames: Map<PlayerId, String>,
    onAction: (MafiaAction) -> Unit,
) {
    val mayAcknowledge = canAcknowledgeAnnouncement(state, selfPlayerId)
    val announcement = state.public.lastNight
    val killedName = announcement?.killedPlayerId?.let(displayNames::get)
    val killedSlot = announcement?.killedPlayerId?.let { id ->
        state.public.roster.firstOrNull { it.playerId == id }
    }
    if (mayAcknowledge && priv?.nightAcknowledged == true) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_day_eyebrow_format, day),
            headline = stringResource(Res.string.waiting_role_others_headline),
            body = stringResource(Res.string.waiting_day_others_body),
        )
        return
    }
    NightAnnouncementScreen(
        day = day,
        killedPlayerName = killedName,
        revealedRole = killedSlot?.revealedRole,
        wasSaved = announcement?.wasSaved == true,
        onAcknowledged = if (mayAcknowledge) {
            { onAction(MafiaAction.AcknowledgeNightAnnouncement(selfPlayerId)) }
        } else {
            null
        },
        waitingLabel = if (mayAcknowledge) {
            null
        } else {
            stringResource(Res.string.waiting_eliminated_body)
        },
        modifier = Modifier.fillMaxSize(),
    )
}

// =============================================================================== Voting ==

@Composable
private fun VotingSegment(
    phase: MafiaPhase.Voting,
    state: MafiaState,
    self: Player?,
    selfSlot: PublicPlayerSlot?,
    displayNames: Map<PlayerId, String>,
    onAction: (MafiaAction) -> Unit,
) {
    val activeVote = state.public.activeVote
    if (self == null || activeVote == null || selfSlot?.alive != true) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_vote_eyebrow),
            headline = stringResource(Res.string.waiting_vote_pending_headline),
        )
        return
    }
    if (self.id !in activeVote.ballot) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_day_vote_eyebrow_format, phase.day),
            headline = stringResource(Res.string.waiting_not_voting_headline),
        )
        return
    }
    if (self.id in activeVote.castSoFar || self.id in activeVote.abstained) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_day_vote_eyebrow_format, phase.day),
            headline = stringResource(Res.string.waiting_vote_cast_headline),
            body = stringResource(Res.string.waiting_vote_cast_body),
        )
        return
    }
    val candidates = remember(
        activeVote.candidates,
        state.public.settings.allowSelfVote,
        self.id,
        displayNames,
    ) {
        activeVote.candidates
            .filter { state.public.settings.allowSelfVote || it != self.id }
            .map { id ->
                PickableTarget(
                    id = id,
                    name = displayNames[id] ?: id.raw,
                )
            }
    }
    val eliminatedNames = remember(state.public.roster, state.public.droppedPlayers) {
        state.public.roster
            .filter { !it.alive && it.playerId !in state.public.droppedPlayers }
            .map { it.displayName }
    }
    VoteCastScreen(
        voterName = self.displayName,
        candidates = candidates,
        revoteRound = phase.revoteRound,
        eliminated = eliminatedNames,
        onCast = { target -> onAction(MafiaAction.CastVote(self.id, target)) },
        onAbstain = { onAction(MafiaAction.AbstainVote(self.id)) },
        modifier = Modifier.fillMaxSize(),
    )
}

// ===================================================================== Vote announce ==

@Composable
private fun VoteAnnouncementSegment(
    day: Int,
    state: MafiaState,
    selfPlayerId: PlayerId,
    priv: MafiaPrivate?,
    displayNames: Map<PlayerId, String>,
    onAction: (MafiaAction) -> Unit,
) {
    val mayAcknowledge = canAcknowledgeAnnouncement(state, selfPlayerId)
    val announcement = state.public.lastVote
    val eliminatedSlot = announcement?.eliminatedPlayerId?.let { id ->
        state.public.roster.firstOrNull { it.playerId == id }
    }
    if (mayAcknowledge && priv?.voteAcknowledged == true) {
        WaitingScreen(
            eyebrow = stringResource(Res.string.waiting_day_eyebrow_format, day),
            headline = stringResource(Res.string.waiting_role_others_headline),
        )
        return
    }
    val eliminatedRoleLabel = eliminatedSlot?.revealedRole?.let { roleDisplayName(it) }
    val outcomeText = announcement?.outcome?.let { outcomeLine(it) } ?: ""
    VoteAnnouncementScreen(
        day = day,
        tally = announcement?.tally.orEmpty(),
        nameLookup = { id -> displayNames[id] ?: id.raw },
        eliminatedName = eliminatedSlot?.displayName,
        eliminatedRole = eliminatedRoleLabel,
        outcomeLine = outcomeText,
        onAcknowledged = if (mayAcknowledge) {
            { onAction(MafiaAction.AcknowledgeVoteAnnouncement(selfPlayerId)) }
        } else {
            null
        },
        waitingLabel = if (mayAcknowledge) {
            null
        } else {
            stringResource(Res.string.waiting_eliminated_body)
        },
        modifier = Modifier.fillMaxSize(),
    )
}

// ============================================================================ Helpers ==

@Composable
private fun WaitingScreen(
    eyebrow: String,
    headline: String,
    body: String? = null,
) {
    HeroBackdrop(modifier = Modifier.fillMaxSize()) {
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
            EyebrowLabel(text = eyebrow, textAlign = TextAlign.Center)
            Text(
                text = headline,
                style = ParlorTheme.typography.displayMedium,
                color = ParlorTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (body != null) {
                Text(
                    text = body,
                    style = ParlorTheme.typography.bodyLarge,
                    color = ParlorTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun buildTargets(
    state: MafiaState,
    selfPlayerId: PlayerId,
    role: Role,
    settings: MafiaSettings,
): List<PickableTarget> {
    val alive = state.public.roster.filter {
        it.alive && it.playerId !in state.public.droppedPlayers
    }
    return alive
        .filter { slot ->
            when (role) {
                Role.Mafia -> {
                    if (slot.playerId == selfPlayerId) {
                        false
                    } else if (settings.mafiaCanTargetMafia) {
                        true
                    } else {
                        slot.playerId !in
                            state.privatePerPlayer[selfPlayerId]?.knownTeammates.orEmpty()
                    }
                }

                Role.Doctor -> {
                    val previousTarget = state.privatePerPlayer[selfPlayerId]?.previousDoctorProtect
                    isDoctorTargetEligible(slot.playerId, selfPlayerId, previousTarget, settings)
                }

                Role.Detective -> if (settings.detectiveCanInspectSelf) true else slot.playerId != selfPlayerId
                Role.Civilian -> slot.playerId != selfPlayerId
            }
        }
        .map { slot ->
            PickableTarget(
                id = slot.playerId,
                name = slot.displayName,
            )
        }
}

@Composable
private fun outcomeLine(outcome: VoteOutcome): String = when (outcome) {
    VoteOutcome.Eliminated -> stringResource(Res.string.vote_outcome_eliminated)
    VoteOutcome.SkippedDueToTie -> stringResource(Res.string.vote_outcome_tied)
    VoteOutcome.MaxRevotesReached -> stringResource(Res.string.vote_outcome_max_revotes)
    VoteOutcome.AllAbstained -> stringResource(Res.string.vote_outcome_all_abstained)
}

private fun buildDisplayNameMap(state: MafiaState): Map<PlayerId, String> =
    buildMap(state.public.roster.size + state.players.size) {
        state.players.forEach { put(it.id, it.displayName) }
        state.public.roster.forEach { put(it.playerId, it.displayName) }
    }

internal fun displayNameOf(state: MafiaState, id: PlayerId): String? =
    state.public.roster.firstOrNull { it.playerId == id }?.displayName
        ?: state.players.firstOrNull { it.id == id }?.displayName

/** Only living, active seats with their own private bucket can acknowledge. */
internal fun canAcknowledgeAnnouncement(state: MafiaState, id: PlayerId): Boolean =
    id in state.privatePerPlayer &&
        id !in state.public.droppedPlayers &&
        state.public.roster.firstOrNull { it.playerId == id }?.alive == true

private fun finalRoles(state: MafiaState): List<Pair<String, Role>> =
    state.public.roster.mapNotNull { slot ->
        val role = slot.revealedRole ?: return@mapNotNull null
        slot.displayName to role
    }
