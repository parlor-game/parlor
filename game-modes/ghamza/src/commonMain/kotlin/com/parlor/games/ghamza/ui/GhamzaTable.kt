package com.parlor.games.ghamza.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
    val compact = LocalDensity.current.fontScale >= 1.5f
    val leaveDescription = stringResource(Res.string.gh_leave)
    val helpDescription = stringResource(if (help) Res.string.gh_close_help else Res.string.gh_help)
    InPlaceBackHandler(help) { help = false }

    GhamzaFrame(modifier, "${state.phase.id}:${state.public.token}:$help") {
        GhamzaHeader(
            compact = compact,
            help = help,
            leaveDescription = leaveDescription,
            helpDescription = helpDescription,
            onLeave = onLeave,
            onToggleHelp = { help = !help },
        )

        Canvas(Modifier.fillMaxWidth().height(9.dp).clearAndSetSemantics {}) {
            val width = size.width / 18
            repeat(18) { index ->
                drawRoundRect(if (index % 2 == 0) Color(0xFF942D39) else Color(0xFFF6D6A0),
                    Offset(index * width, -4.dp.toPx()), Size(width + 1, size.height + 4.dp.toPx()), CornerRadius(3.dp.toPx()))
            }
        }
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
                onClick = { fullRules = !fullRules },
            )
            if (fullRules) {
                GhamzaPanel {
                    GhamzaBody(stringResource(Res.string.gh_rules))
                }
            }
        } else {
            when (state.phase) {
                GhamzaPhase.Reveal -> GhamzaRoleCard(state, self, enabled, privacyEpoch, true, onAction)
                GhamzaPhase.Social -> GhamzaSocial(state, self, enabled, privacyEpoch, onAction)
                GhamzaPhase.FinalGuess -> GhamzaFinalGuess(state, self, enabled, privacyEpoch, onAction)
                GhamzaPhase.RoundResult, GhamzaPhase.MatchResult -> GhamzaResults(
                    state = state,
                    host = isHost,
                    enabled = enabled,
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
private fun GhamzaHeader(
    compact: Boolean,
    help: Boolean,
    leaveDescription: String,
    helpDescription: String,
    onLeave: () -> Unit,
    onToggleHelp: () -> Unit,
) {
    if (!compact) {
        Box(modifier = Modifier.fillMaxWidth()) {
            GhamzaHeaderAction(
                label = leaveDescription,
                contentDescription = leaveDescription,
                onClick = onLeave,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            CatalogArtworkBadge(
                artwork = ParlorArtwork.Wink,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp)
                    .clip(RoundedCornerShape(ParlorTheme.radii.subtle))
                    .border(
                        ParlorTheme.borders.hairline,
                        ParlorTheme.colors.borderSubtle,
                        RoundedCornerShape(ParlorTheme.radii.subtle),
                    ),
            )
            GhamzaHeaderAction(
                label = helpDescription,
                contentDescription = helpDescription,
                onClick = onToggleHelp,
                accent = help,
                modifier = Modifier.align(Alignment.CenterEnd),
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
    InPlaceBackHandler(revealed) { revealed = false }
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
                GhamzaButton(stringResource(Res.string.gh_reveal), enabled, secondary = !readiness) { revealed = true }
            } else {
                val winker = state.privatePerPlayer[self]?.role == GhamzaRole.Winker
                GhamzaTitle(
                    text = stringResource(if (winker) Res.string.gh_winker else Res.string.gh_guest),
                    textAlign = TextAlign.Center,
                )
                GhamzaBody(
                    text = stringResource(if (winker) Res.string.gh_winker_hint else Res.string.gh_guest_hint),
                    textAlign = TextAlign.Center,
                )
                if (readiness && self !in state.public.ready) {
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
    onAction: (GhamzaAction) -> Unit,
) {
    var confirming by remember(state.public.token, privacyEpoch) { mutableStateOf(false) }
    InPlaceBackHandler(confirming) { confirming = false }
    val used = state.public.reports.getValue(self)
    if (confirming) {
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

    val isGuest = state.privatePerPlayer[self]?.role == GhamzaRole.Guest
    val canReport = isGuest && used < state.public.settings.attempts

    GhamzaPanel(hero = canReport) {
        GhamzaTitle(stringResource(Res.string.gh_social))
        GhamzaBody(stringResource(Res.string.gh_social_hint))
        if (isGuest) {
            if (used < state.public.settings.attempts) {
                GhamzaAttemptMarks(state.public.settings.attempts - used, state.public.settings.attempts)
                GhamzaStatusPill(
                    text = stringResource(Res.string.gh_attempts_left, state.public.settings.attempts - used),
                    accent = true,
                )
                GhamzaButton(stringResource(Res.string.gh_winked), enabled, report = true) { confirming = true }
            } else {
                GhamzaStatusPill(text = stringResource(Res.string.gh_out), accent = false)
            }
        }
    }

    GhamzaReportFeed(state)

    EyebrowLabel(text = stringResource(Res.string.gh_circle), accent = false)
    AdaptiveCardGrid(state.players) { player ->
        val remaining = GhamzaRules.livesRemaining(state, player.id)
        GhamzaCircleSeat(
            displayName = player.displayName,
            remaining = remaining,
        )
    }

    GhamzaRoleCard(state, self, enabled, privacyEpoch, false, onAction)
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
    ParlorCard(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = "$seatSummary, $statusLabel"
            },
        contentPadding = ParlorTheme.spacing.s,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PlayerAvatar(displayName, Modifier.size(34.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = displayName,
                    color = colors.textPrimary,
                    style = ParlorTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = livesLabel,
                    color = colors.textSecondary,
                    style = ParlorTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = statusLabel,
                    color = colors.textSecondary,
                    style = ParlorTheme.typography.bodySmall,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(colors.surfaceHigher, RoundedCornerShape(12.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun GhamzaFinalGuess(
    state: GhamzaState,
    self: PlayerId,
    enabled: Boolean,
    privacyEpoch: Long,
    onAction: (GhamzaAction) -> Unit,
) {
    var selected by remember(state.public.token, privacyEpoch) { mutableStateOf<PlayerId?>(null) }
    InPlaceBackHandler(selected != null) { selected = null }
    GhamzaTitle(stringResource(Res.string.gh_final))
    // Keep the report that triggered the final stage visible to every seat.
    GhamzaReportFeed(state)
    GhamzaPanel(hero = state.public.finalGuesser == self) {
        if (state.public.finalGuesser != self) {
            GhamzaBody(
                text = stringResource(Res.string.gh_final_wait, state.name(checkNotNull(state.public.finalGuesser))),
                emphasized = true,
            )
        } else {
            val target = selected
            GhamzaBody(stringResource(Res.string.gh_final_you), emphasized = true)
            state.players.filter { it.id != self }.forEach { player ->
                BallotSeat(player.displayName, target == player.id, { selected = player.id }, enabled)
            }
            if (target != null) {
                GhamzaTitle(stringResource(Res.string.gh_guess_confirm, state.name(target)))
                GhamzaButton(stringResource(Res.string.gh_guess_submit), enabled) {
                    onAction(GhamzaAction.Guess(self, state.public.token, target))
                }
                GhamzaButton(stringResource(Res.string.gh_cancel), secondary = true) { selected = null }
            }
        }
    }
}

@Composable
private fun GhamzaResults(
    state: GhamzaState,
    host: Boolean,
    enabled: Boolean,
    onAction: (GhamzaAction) -> Unit,
    onLeave: () -> Unit,
    isPartyMatch: Boolean,
) {
    val result = checkNotNull(state.public.result)
    val matchFinished = state.phase == GhamzaPhase.MatchResult
    ParlorResultsHero(
        title = stringResource(Res.string.gh_winner, state.name(result.winner)),
        subtitle = stringResource(if (matchFinished) Res.string.gh_match_complete else Res.string.gh_result),
    )
    ParlorSpotlight {
        GhamzaEye(open = true, modifier = Modifier.size(48.dp))
        GhamzaTitle(stringResource(Res.string.gh_revealed, state.name(result.winker)), textAlign = TextAlign.Center)
        GhamzaBody(
            stringResource(Res.string.gh_guess_result, state.name(result.guesser), state.name(result.guessed)),
            textAlign = TextAlign.Center,
        )
    }
    when {
        matchFinished && isPartyMatch -> GhamzaButton(stringResource(Res.string.gh_party_exit), onClick = onLeave)
        host -> GhamzaButton(stringResource(if (matchFinished) Res.string.gh_rematch else Res.string.gh_next), enabled) {
            onAction(
                if (matchFinished) GhamzaAction.Rematch(state.public.token)
                else GhamzaAction.NextRound(state.public.token),
            )
        }
        else -> GhamzaStatusPill(text = stringResource(Res.string.gh_wait_host), accent = false)
    }

    // Only the final duel has a winner. Earlier eliminations may be absent from the bounded feed.
    val order = listOf(result.winner, result.loser) + state.public.recentReports.asReversed()
        .filter { it.attempt == state.public.settings.attempts }.map { it.player }
    GhamzaPanel {
        val colors = ParlorTheme.colors
        (order + state.players.map { it.id }).distinct().forEachIndexed { index, id ->
            if (index > 0) SectionDivider()
            val rawName = state.players.first { it.id == id }.displayName
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayerAvatar(rawName, Modifier.size(36.dp))
                GhamzaBody(state.name(id), modifier = Modifier.weight(1f), emphasized = index == 0)
                val label = when (id) {
                    result.winner -> "★  1"
                    result.loser -> "2"
                    else -> stringResource(Res.string.gh_eliminated)
                }
                val rankDescription = when (id) {
                    result.winner -> stringResource(Res.string.gh_rank_winner)
                    result.loser -> stringResource(Res.string.gh_rank_second)
                    else -> null
                }
                TablePill(
                    text = label,
                    background = colors.surfaceInset,
                    ink = if (index == 0) colors.accentEmber else colors.textPrimary,
                    modifier = if (rankDescription != null) {
                        Modifier.clearAndSetSemantics { contentDescription = rankDescription }
                    } else {
                        Modifier
                    },
                )
            }
        }
        GhamzaBody(stringResource(Res.string.gh_loser, state.name(result.loser)))
        if (!matchFinished) GhamzaBody(stringResource(Res.string.gh_next_lives))
    }
    PublicMatchSummary(state.completedMatchOutcome())
}

private fun GhamzaState.name(id: PlayerId): String = players.first { it.id == id }.displayName.asBidiArgument()
