package com.parlor.games.ghamza.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.BallotSeat
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorResultsHero
import com.parlor.designsystem.components.ParlorSpotlight
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.QuickStartSteps
import com.parlor.designsystem.components.SectionDivider
import com.parlor.designsystem.components.TablePill
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.results.PublicMatchSummary
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.state.Player
import com.parlor.games.ghamza.domain.GhamzaAction
import com.parlor.games.ghamza.domain.GhamzaPhase
import com.parlor.games.ghamza.domain.GhamzaRole
import com.parlor.games.ghamza.domain.GhamzaRules
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.ghamza.resources.Res
import com.parlor.games.ghamza.resources.gh_active
import com.parlor.games.ghamza.resources.gh_attempts_left
import com.parlor.games.ghamza.resources.gh_cancel
import com.parlor.games.ghamza.resources.gh_circle
import com.parlor.games.ghamza.resources.gh_close_help
import com.parlor.games.ghamza.resources.gh_close_help_compact
import com.parlor.games.ghamza.resources.gh_confirm
import com.parlor.games.ghamza.resources.gh_confirm_body
import com.parlor.games.ghamza.resources.gh_confirm_title
import com.parlor.games.ghamza.resources.gh_eliminated
import com.parlor.games.ghamza.resources.gh_final
import com.parlor.games.ghamza.resources.gh_final_wait
import com.parlor.games.ghamza.resources.gh_final_you
import com.parlor.games.ghamza.resources.gh_full_rules
import com.parlor.games.ghamza.resources.gh_guess_confirm
import com.parlor.games.ghamza.resources.gh_guess_result
import com.parlor.games.ghamza.resources.gh_guess_submit
import com.parlor.games.ghamza.resources.gh_guest
import com.parlor.games.ghamza.resources.gh_guest_hint
import com.parlor.games.ghamza.resources.gh_help
import com.parlor.games.ghamza.resources.gh_help_compact
import com.parlor.games.ghamza.resources.gh_hide
import com.parlor.games.ghamza.resources.gh_hide_details
import com.parlor.games.ghamza.resources.gh_leave
import com.parlor.games.ghamza.resources.gh_leave_compact
import com.parlor.games.ghamza.resources.gh_loser
import com.parlor.games.ghamza.resources.gh_match_complete
import com.parlor.games.ghamza.resources.gh_next
import com.parlor.games.ghamza.resources.gh_next_lives
import com.parlor.games.ghamza.resources.gh_out
import com.parlor.games.ghamza.resources.gh_party_exit
import com.parlor.games.ghamza.resources.gh_quick_start
import com.parlor.games.ghamza.resources.gh_rank_badge_second
import com.parlor.games.ghamza.resources.gh_rank_badge_winner
import com.parlor.games.ghamza.resources.gh_rank_second
import com.parlor.games.ghamza.resources.gh_rank_winner
import com.parlor.games.ghamza.resources.gh_ready
import com.parlor.games.ghamza.resources.gh_ready_count
import com.parlor.games.ghamza.resources.gh_rematch
import com.parlor.games.ghamza.resources.gh_result
import com.parlor.games.ghamza.resources.gh_reveal
import com.parlor.games.ghamza.resources.gh_reveal_hint
import com.parlor.games.ghamza.resources.gh_reveal_title
import com.parlor.games.ghamza.resources.gh_revealed
import com.parlor.games.ghamza.resources.gh_round
import com.parlor.games.ghamza.resources.gh_rules
import com.parlor.games.ghamza.resources.gh_seat_summary
import com.parlor.games.ghamza.resources.gh_social
import com.parlor.games.ghamza.resources.gh_social_hint
import com.parlor.games.ghamza.resources.gh_status
import com.parlor.games.ghamza.resources.gh_step_one
import com.parlor.games.ghamza.resources.gh_step_three
import com.parlor.games.ghamza.resources.gh_step_two
import com.parlor.games.ghamza.resources.gh_title
import com.parlor.games.ghamza.resources.gh_wait_host
import com.parlor.games.ghamza.resources.gh_winked
import com.parlor.games.ghamza.resources.gh_winker
import com.parlor.games.ghamza.resources.gh_winker_hint
import com.parlor.games.ghamza.resources.gh_winker_no_report_body
import com.parlor.games.ghamza.resources.gh_winker_no_report_title
import com.parlor.games.ghamza.resources.gh_winner
import org.jetbrains.compose.resources.stringResource

@Composable
fun GhamzaTable(
    state: GhamzaState,
    self: PlayerId,
    isHost: Boolean,
    enabled: Boolean,
    privacyEpoch: Long,
    onAction: (GhamzaAction) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    isPartyMatch: Boolean = false,
) {
    var help by remember(state.public.token, privacyEpoch) { mutableStateOf(false) }
    var fullRules by remember(state.public.token, privacyEpoch, help) { mutableStateOf(false) }
    var selectedSuspect by remember(state.public.token, privacyEpoch, state.phase) { mutableStateOf<PlayerId?>(null) }
    val playersById = remember(state.players) { state.players.associateBy(Player::id) }
    val fontScale = LocalDensity.current.fontScale
    val compactHeader = fontScale >= 1.3f
    val compact = fontScale >= 1.5f
    val leaveDescription = stringResource(Res.string.gh_leave)
    val helpDescription = stringResource(if (help) Res.string.gh_close_help else Res.string.gh_help)
    val activeGuessTarget = selectedSuspect?.takeIf {
        !help && state.phase == GhamzaPhase.FinalGuess && state.public.finalGuesser == self && it != self
    }
    InPlaceBackHandler(activeGuessTarget != null) { selectedSuspect = null }
    InPlaceBackHandler(help) { help = false }

    GhamzaFrame(
        modifier = modifier,
        resetKey = "${state.phase.id}:${state.public.token}:$help",
        bottomActions = activeGuessTarget?.let { target ->
            {
                GhamzaBody(
                    text = stringResource(Res.string.gh_guess_confirm, playersById.displayNameFor(target)),
                    emphasized = true,
                )
                GhamzaButton(stringResource(Res.string.gh_guess_submit), enabled) {
                    onAction(GhamzaAction.Guess(self, state.public.token, target))
                }
                GhamzaButton(stringResource(Res.string.gh_cancel), secondary = true) { selectedSuspect = null }
            }
        },
    ) {
        GhamzaHeader(
            compact = compactHeader,
            help = help,
            leaveDescription = leaveDescription,
            helpDescription = helpDescription,
            onLeave = onLeave,
            onToggleHelp = { help = !help },
        )

        if (!compact) {
            GhamzaStatusPill(
                text = stringResource(Res.string.gh_round, state.public.round, state.public.settings.rounds),
            )
        } else {
            EyebrowLabel(
                text = stringResource(Res.string.gh_round, state.public.round, state.public.settings.rounds),
            )
        }

        if (help) {
            GhamzaHelpContent(fullRules = fullRules, onToggleFullRules = { fullRules = !fullRules })
        } else {
            when (state.phase) {
                GhamzaPhase.Reveal -> GhamzaRoleCard(state, self, enabled, privacyEpoch, true, onAction)
                GhamzaPhase.Social -> GhamzaSocial(state, self, enabled, privacyEpoch, playersById, onAction)
                GhamzaPhase.FinalGuess -> GhamzaFinalGuess(
                    state = state,
                    self = self,
                    enabled = enabled,
                    playersById = playersById,
                    selected = activeGuessTarget,
                    onSelect = { selectedSuspect = it },
                )
                GhamzaPhase.RoundResult, GhamzaPhase.MatchResult -> GhamzaResults(
                    state = state,
                    host = isHost,
                    enabled = enabled,
                    playersById = playersById,
                    onAction = onAction,
                    onLeave = onLeave,
                    isPartyMatch = isPartyMatch,
                )
                GhamzaPhase.Aborted -> Unit // The session shell replaces aborted games with a public-only terminal surface.
            }
        }
    }
}

@Composable
private fun GhamzaHelpContent(
    fullRules: Boolean,
    onToggleFullRules: () -> Unit,
) {
    GhamzaTitle(stringResource(Res.string.gh_title))
    ParlorCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = ParlorTheme.radii.elevated,
        contentPadding = ParlorTheme.spacing.m,
    ) {
        QuickStartSteps(
            title = stringResource(Res.string.gh_quick_start),
            steps = listOf(
                stringResource(Res.string.gh_step_one),
                stringResource(Res.string.gh_step_two),
                stringResource(Res.string.gh_step_three),
            ),
        )
    }
    GhamzaButton(
        text = stringResource(if (fullRules) Res.string.gh_hide_details else Res.string.gh_full_rules),
        secondary = true,
        onClick = onToggleFullRules,
    )
    if (fullRules) {
        GhamzaPanel {
            GhamzaBody(stringResource(Res.string.gh_rules))
        }
    }
}

@Composable
private fun GhamzaHeader(
    compact: Boolean,
    help: Boolean,
    leaveDescription: String,
    helpDescription: String,
    onLeave: () -> Unit,
    onToggleHelp: () -> Unit,
) {
    val subtleRadius = ParlorTheme.radii.subtle
    val badgeShape = remember(subtleRadius) { RoundedCornerShape(subtleRadius) }
    if (!compact) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GhamzaHeaderAction(
                label = leaveDescription,
                contentDescription = leaveDescription,
                onClick = onLeave,
            )
            CatalogArtworkBadge(
                artwork = ParlorArtwork.Wink,
                modifier = Modifier
                    .size(36.dp)
                    .clip(badgeShape)
                    .border(
                        ParlorTheme.borders.hairline,
                        ParlorTheme.colors.borderSubtle,
                        badgeShape,
                    ),
            )
            GhamzaHeaderAction(
                label = helpDescription,
                contentDescription = helpDescription,
                onClick = onToggleHelp,
                accent = help,
            )
        }
        return
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        GhamzaHeaderAction(
            label = stringResource(Res.string.gh_leave_compact),
            contentDescription = leaveDescription,
            onClick = onLeave,
        )
        GhamzaHeaderAction(
            label = stringResource(if (help) Res.string.gh_close_help_compact else Res.string.gh_help_compact),
            contentDescription = helpDescription,
            onClick = onToggleHelp,
            accent = help,
        )
    }
}

@Composable
private fun GhamzaRoleCard(
    state: GhamzaState,
    self: PlayerId,
    enabled: Boolean,
    privacyEpoch: Long,
    readiness: Boolean,
    onAction: (GhamzaAction) -> Unit,
) {
    var revealed by remember(state.public.token, privacyEpoch, state.phase) { mutableStateOf(false) }
    val role = state.privatePerPlayer[self]?.role
    val canReveal = enabled && role != null
    InPlaceBackHandler(revealed) { revealed = false }
    if (!readiness && !revealed) {
        GhamzaBody(stringResource(Res.string.gh_reveal_hint))
        GhamzaButton(stringResource(Res.string.gh_reveal), canReveal, secondary = true) { revealed = true }
        return
    }
    GhamzaPanel(hero = revealed) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (readiness) GhamzaEye(revealed)
            if (!revealed) {
                GhamzaTitle(stringResource(Res.string.gh_reveal_title), textAlign = TextAlign.Center)
                GhamzaBody(stringResource(Res.string.gh_reveal_hint), textAlign = TextAlign.Center)
                GhamzaButton(stringResource(Res.string.gh_reveal), canReveal, secondary = !readiness) { revealed = true }
            } else {
                when (role) {
                    GhamzaRole.Winker -> {
                        GhamzaTitle(stringResource(Res.string.gh_winker), textAlign = TextAlign.Center)
                        GhamzaBody(stringResource(Res.string.gh_winker_hint), textAlign = TextAlign.Center)
                    }
                    GhamzaRole.Guest -> {
                        GhamzaTitle(stringResource(Res.string.gh_guest), textAlign = TextAlign.Center)
                        GhamzaBody(stringResource(Res.string.gh_guest_hint), textAlign = TextAlign.Center)
                    }
                    null -> {
                        GhamzaBody(stringResource(Res.string.gh_wait_host), textAlign = TextAlign.Center)
                    }
                }
                if (readiness && role != null && self !in state.public.ready) {
                    GhamzaButton(stringResource(Res.string.gh_ready), enabled) {
                        revealed = false
                        onAction(GhamzaAction.Ready(self, state.public.token))
                    }
                }
                // Concealing local private content never waits for a host acknowledgement.
                GhamzaButton(stringResource(Res.string.gh_hide), secondary = true) { revealed = false }
            }
            if (readiness) {
                GhamzaStatusPill(
                    text = stringResource(Res.string.gh_ready_count, state.public.ready.size, state.players.size),
                    accent = false,
                )
            }
        }
    }
}

@Composable
private fun GhamzaSocial(
    state: GhamzaState,
    self: PlayerId,
    enabled: Boolean,
    privacyEpoch: Long,
    playersById: Map<PlayerId, Player>,
    onAction: (GhamzaAction) -> Unit,
) {
    var confirming by remember(state.public.token, privacyEpoch) { mutableStateOf(false) }
    var winkerNotice by remember(state.public.token, privacyEpoch) { mutableStateOf(false) }
    val role = state.privatePerPlayer[self]?.role
    val used = state.public.reports[self] ?: 0
    val attempts = state.public.settings.attempts
    InPlaceBackHandler(confirming) { confirming = false }
    InPlaceBackHandler(winkerNotice) { winkerNotice = false }

    if (confirming && role == GhamzaRole.Guest) {
        GhamzaPanel(hero = true) {
            GhamzaTitle(stringResource(Res.string.gh_confirm_title))
            GhamzaBody(stringResource(Res.string.gh_confirm_body))
            GhamzaButton(stringResource(Res.string.gh_confirm), enabled) {
                confirming = false
                onAction(GhamzaAction.Winked(self, state.public.token, used + 1))
            }
            GhamzaButton(stringResource(Res.string.gh_cancel), secondary = true) { confirming = false }
        }
        return
    }
    if (winkerNotice && role == GhamzaRole.Winker) {
        GhamzaPanel(hero = true) {
            GhamzaTitle(stringResource(Res.string.gh_winker_no_report_title))
            GhamzaBody(stringResource(Res.string.gh_winker_no_report_body))
            GhamzaButton(stringResource(Res.string.gh_cancel), secondary = true) { winkerNotice = false }
        }
        return
    }

    val isActive = used < attempts
    val remaining = (attempts - used).coerceAtLeast(0)

    GhamzaTitle(stringResource(Res.string.gh_social))
    GhamzaBody(stringResource(Res.string.gh_social_hint))
    // Active seats (both Guests and Winker) share the exact same hero card and CTA silhouette
    // so the Winker's phone cannot be identified across the table from shoulder-surfing.
    GhamzaPanel(hero = isActive) {
        if (isActive) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                GhamzaStatusPill(stringResource(Res.string.gh_attempts_left, remaining))
                GhamzaAttemptMarks(remaining, attempts)
            }
            GhamzaButton(
                text = stringResource(Res.string.gh_winked),
                enabled = enabled && role != null,
                report = true,
            ) {
                when (role) {
                    GhamzaRole.Guest -> confirming = true
                    GhamzaRole.Winker -> winkerNotice = true
                    null -> Unit
                }
            }
        } else {
            GhamzaStatusPill(text = stringResource(Res.string.gh_out), accent = false)
        }
    }

    GhamzaRoleCard(state, self, enabled, privacyEpoch, false, onAction)
    GhamzaReportFeed(state.public.recentReports, playersById)
    EyebrowLabel(text = stringResource(Res.string.gh_circle), accent = false)
    AdaptiveCardGrid(state.players, columns = if (LocalDensity.current.fontScale > 1.1f) 2 else 3) { player ->
        val seatLives = GhamzaRules.livesRemaining(state, player.id)
        GhamzaCircleSeat(
            displayName = player.displayName,
            remaining = seatLives,
        )
    }
}

@Composable
private fun GhamzaCircleSeat(
    displayName: String,
    remaining: Int,
) {
    val colors = ParlorTheme.colors
    val seatSummary = stringResource(Res.string.gh_status, displayName.asBidiArgument(), remaining)
    val livesLabel = stringResource(Res.string.gh_attempts_left, remaining)
    val statusLabel = stringResource(if (remaining > 0) Res.string.gh_active else Res.string.gh_eliminated)
    val description = stringResource(Res.string.gh_seat_summary, seatSummary, statusLabel)
    Column(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description }
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val ring = if (remaining > 0) colors.accentEmber else colors.textTertiary
        Box(Modifier.border(2.dp, ring.copy(alpha = 0.6f), CircleShape).padding(5.dp)) {
            PlayerAvatar(displayName, Modifier.size(44.dp))
        }
        Text(
            text = displayName,
            style = ParlorTheme.typography.labelLarge,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = livesLabel,
            style = ParlorTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = statusLabel,
            style = ParlorTheme.typography.labelMedium,
            color = if (remaining > 0) colors.accentEmber else colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun GhamzaFinalGuess(
    state: GhamzaState,
    self: PlayerId,
    enabled: Boolean,
    playersById: Map<PlayerId, Player>,
    selected: PlayerId?,
    onSelect: (PlayerId) -> Unit,
) {
    val guesser = state.public.finalGuesser ?: return
    val isGuesser = guesser == self
    val candidates = remember(state.players, self) { state.players.filter { it.id != self } }
    GhamzaTitle(stringResource(Res.string.gh_final))
    // Keep the report that triggered the final stage visible to every seat.
    GhamzaReportFeed(state.public.recentReports, playersById)
    GhamzaPanel(hero = isGuesser) {
        if (!isGuesser) {
            GhamzaBody(
                text = stringResource(Res.string.gh_final_wait, playersById.displayNameFor(guesser)),
                emphasized = true,
            )
        } else {
            GhamzaBody(stringResource(Res.string.gh_final_you), emphasized = true)
            AdaptiveCardGrid(candidates) { player ->
                BallotSeat(player.displayName, selected == player.id, { onSelect(player.id) }, enabled)
            }
        }
    }
}

@Composable
private fun GhamzaResults(
    state: GhamzaState,
    host: Boolean,
    enabled: Boolean,
    playersById: Map<PlayerId, Player>,
    onAction: (GhamzaAction) -> Unit,
    onLeave: () -> Unit,
    isPartyMatch: Boolean,
) {
    val result = state.public.result ?: return
    val matchFinished = state.phase == GhamzaPhase.MatchResult
    val compact = LocalDensity.current.fontScale >= 1.5f
    ParlorResultsHero(
        title = stringResource(Res.string.gh_winner, playersById.displayNameFor(result.winner)),
        subtitle = stringResource(if (matchFinished) Res.string.gh_match_complete else Res.string.gh_result),
    )
    ParlorSpotlight {
        GhamzaEye(open = true, artworkSize = 48.dp)
        GhamzaTitle(stringResource(Res.string.gh_revealed, playersById.displayNameFor(result.winker)), textAlign = TextAlign.Center)
        GhamzaBody(
            stringResource(
                Res.string.gh_guess_result,
                playersById.displayNameFor(result.guesser),
                playersById.displayNameFor(result.guessed),
            ),
            textAlign = TextAlign.Center,
        )
    }
    when {
        matchFinished && isPartyMatch -> GhamzaButton(stringResource(Res.string.gh_party_exit), enabled, onClick = onLeave)
        host -> GhamzaButton(stringResource(if (matchFinished) Res.string.gh_rematch else Res.string.gh_next), enabled) {
            onAction(
                if (matchFinished) GhamzaAction.Rematch(state.public.token)
                else GhamzaAction.NextRound(state.public.token),
            )
        }
        else -> GhamzaStatusPill(text = stringResource(Res.string.gh_wait_host), accent = false)
    }

    // Only the final duel has a winner. Earlier eliminations may be absent from the bounded feed.
    val standings = remember(state.players, result, state.public.recentReports, state.public.settings.attempts) {
        val order = listOf(result.winner, result.loser) + state.public.recentReports.asReversed()
            .filter { it.attempt == state.public.settings.attempts }
            .map { it.player }
        (order + state.players.map { it.id }).distinct()
    }
    GhamzaPanel {
        standings.forEachIndexed { index, id ->
            if (index > 0) SectionDivider()
            val player = playersById[id]
            val rawName = player?.displayName.orEmpty()
            val badgeLabel = when (id) {
                result.winner -> stringResource(Res.string.gh_rank_badge_winner)
                result.loser -> stringResource(Res.string.gh_rank_badge_second)
                else -> stringResource(Res.string.gh_eliminated)
            }
            val rankDescription = when (id) {
                result.winner -> stringResource(Res.string.gh_rank_winner)
                result.loser -> stringResource(Res.string.gh_rank_second)
                else -> null
            }
            GhamzaStandingRow(
                rawName = rawName,
                displayName = rawName.asBidiArgument(),
                badgeLabel = badgeLabel,
                rankDescription = rankDescription,
                emphasized = index == 0,
                compact = compact,
            )
        }
        GhamzaBody(stringResource(Res.string.gh_loser, playersById.displayNameFor(result.loser)))
        if (!matchFinished) GhamzaBody(stringResource(Res.string.gh_next_lives))
    }
    PublicMatchSummary(state.completedMatchOutcome())
}

@Composable
private fun GhamzaStandingRow(
    rawName: String,
    displayName: String,
    badgeLabel: String,
    rankDescription: String?,
    emphasized: Boolean,
    compact: Boolean,
) {
    val colors = ParlorTheme.colors
    val pillModifier = if (rankDescription != null) {
        Modifier.clearAndSetSemantics { contentDescription = rankDescription }
    } else {
        Modifier
    }
    val pillInk = if (emphasized) colors.accentEmber else colors.textPrimary
    if (compact) {
        Column(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayerAvatar(rawName, Modifier.size(36.dp))
                GhamzaBody(displayName, modifier = Modifier.weight(1f), emphasized = emphasized)
            }
            TablePill(
                text = badgeLabel,
                background = colors.surfaceInset,
                ink = pillInk,
                modifier = pillModifier,
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlayerAvatar(rawName, Modifier.size(36.dp))
            GhamzaBody(displayName, modifier = Modifier.weight(1f), emphasized = emphasized)
            TablePill(
                text = badgeLabel,
                background = colors.surfaceInset,
                ink = pillInk,
                modifier = pillModifier,
            )
        }
    }
}

private fun Map<PlayerId, Player>.displayNameFor(id: PlayerId): String =
    this[id]?.displayName?.asBidiArgument().orEmpty()
