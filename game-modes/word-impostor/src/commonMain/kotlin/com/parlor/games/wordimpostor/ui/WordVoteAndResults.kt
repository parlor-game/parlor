package com.parlor.games.wordimpostor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.BallotSeat
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorResultsHero
import com.parlor.designsystem.components.ParlorSpotlight
import com.parlor.designsystem.components.ParlorTabs
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.results.PublicMatchSummary
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorPhase
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.domain.WordRole
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_cancel
import com.parlor.games.wordimpostor.resources.wi_champions
import com.parlor.games.wordimpostor.resources.wi_correct_voters
import com.parlor.games.wordimpostor.resources.wi_guess_confirm
import com.parlor.games.wordimpostor.resources.wi_guess_count
import com.parlor.games.wordimpostor.resources.wi_guess_hint
import com.parlor.games.wordimpostor.resources.wi_guess_recorded
import com.parlor.games.wordimpostor.resources.wi_guess_result
import com.parlor.games.wordimpostor.resources.wi_guess_wait
import com.parlor.games.wordimpostor.resources.wi_guessing
import com.parlor.games.wordimpostor.resources.wi_hide
import com.parlor.games.wordimpostor.resources.wi_impostors_were
import com.parlor.games.wordimpostor.resources.wi_lock_guess
import com.parlor.games.wordimpostor.resources.wi_lock_vote
import com.parlor.games.wordimpostor.resources.wi_next
import com.parlor.games.wordimpostor.resources.wi_no_correct_voters
import com.parlor.games.wordimpostor.resources.wi_party_exit
import com.parlor.games.wordimpostor.resources.wi_phase_results
import com.parlor.games.wordimpostor.resources.wi_rematch
import com.parlor.games.wordimpostor.resources.wi_result
import com.parlor.games.wordimpostor.resources.wi_reveal
import com.parlor.games.wordimpostor.resources.wi_reveal_hint
import com.parlor.games.wordimpostor.resources.wi_round
import com.parlor.games.wordimpostor.resources.wi_score
import com.parlor.games.wordimpostor.resources.wi_scoreboard
import com.parlor.games.wordimpostor.resources.wi_vote_confirm
import com.parlor.games.wordimpostor.resources.wi_vote_count
import com.parlor.games.wordimpostor.resources.wi_vote_counts
import com.parlor.games.wordimpostor.resources.wi_vote_recorded
import com.parlor.games.wordimpostor.resources.wi_voted_count
import com.parlor.games.wordimpostor.resources.wi_votes_tab
import com.parlor.games.wordimpostor.resources.wi_voting
import com.parlor.games.wordimpostor.resources.wi_voting_hint
import com.parlor.games.wordimpostor.resources.wi_wait_host
import com.parlor.games.wordimpostor.resources.wi_word_was
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun WordVoting(
    state: WordImpostorState,
    self: PlayerId,
    enabled: Boolean,
    selected: PlayerId?,
    onSelect: (PlayerId) -> Unit,
) {
    WordTitle(stringResource(Res.string.wi_voting))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        WordBody(
            text = stringResource(Res.string.wi_voted_count, state.public.voted.size, state.players.size),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    if (self in state.public.voted) {
        WordPanel { WordBody(stringResource(Res.string.wi_vote_recorded), emphasized = true) }
    } else {
        WordBody(stringResource(Res.string.wi_voting_hint))
        AdaptiveCardGrid(state.players.filter { it.id != self }, columns = 2) { player ->
            BallotSeat(player.displayName, player.id == selected, { onSelect(player.id) }, enabled)
        }
    }
}

@Composable
internal fun WordBallotAction(name: String, enabled: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val cancelLabel = stringResource(Res.string.wi_cancel)
    val confirmation = stringResource(Res.string.wi_vote_confirm, name)
    val stacked = LocalDensity.current.fontScale >= LARGE_BALLOT_STACK_SCALE
    val cancelButton: @Composable () -> Unit = {
        ParlorButton(
            label = cancelLabel,
            contentDescription = cancelLabel,
            onClick = onCancel,
            modifier = if (stacked) Modifier.fillMaxWidth() else Modifier,
            variant = ParlorButtonVariant.Ghost,
        )
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
    ) {
        if (stacked) {
            Text(
                confirmation,
                color = ParlorTheme.colors.textPrimary,
                style = ParlorTheme.typography.labelLarge,
            )
            cancelButton()
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    confirmation,
                    Modifier.weight(1f),
                    color = ParlorTheme.colors.textPrimary,
                    style = ParlorTheme.typography.labelLarge,
                )
                cancelButton()
            }
        }
        WordButton(stringResource(Res.string.wi_lock_vote), enabled, onClick = onConfirm)
    }
}

@Composable
internal fun WordGuessing(
    state: WordImpostorState,
    self: PlayerId,
    enabled: Boolean,
    privacyEpoch: Long,
    onAction: (WordImpostorAction) -> Unit,
) {
    val own = state.privatePerPlayer.getValue(self)
    // Guesses/role screens do not survive recovery or an interrupted app surface.
    var revealed by remember(state.public.token, privacyEpoch) { mutableStateOf(false) }
    var selected by remember(state.public.token, privacyEpoch) { mutableStateOf<String?>(null) }
    InPlaceBackHandler(revealed || selected != null) {
        if (selected != null) selected = null else revealed = false
    }
    ParlorSpotlight {
        Icon(ParlorIcons.Eye, null, Modifier.size(44.dp), tint = ParlorTheme.colors.accentEmber)
        WordTitle(stringResource(Res.string.wi_guessing), textAlign = TextAlign.Center)
        WordStatusPill(stringResource(Res.string.wi_guess_count, state.public.guessCount, state.public.settings.impostors))
        when {
            !revealed -> {
                WordBody(stringResource(Res.string.wi_reveal_hint), textAlign = TextAlign.Center)
                WordButton(stringResource(Res.string.wi_reveal), enabled) { revealed = true }
            }
            own.role != WordRole.Impostor -> WordBody(stringResource(Res.string.wi_guess_wait), textAlign = TextAlign.Center)
            own.guess != null -> WordBody(stringResource(Res.string.wi_guess_recorded), emphasized = true, textAlign = TextAlign.Center)
            else -> {
                val choice = selected
                WordBody(stringResource(Res.string.wi_guess_hint), textAlign = TextAlign.Center)
                if (choice == null) {
                    own.choices.forEach { id ->
                        WordButton(stringResource(WordContentResources.word(id)), enabled, true) { selected = id }
                    }
                } else {
                    WordTitle(
                        stringResource(Res.string.wi_guess_confirm, stringResource(WordContentResources.word(choice))),
                        textAlign = TextAlign.Center,
                    )
                    WordButton(stringResource(Res.string.wi_lock_guess), enabled) {
                        onAction(WordImpostorAction.Guess(self, state.public.token, choice))
                        revealed = false
                        selected = null
                    }
                    WordButton(stringResource(Res.string.wi_cancel), secondary = true) { selected = null }
                }
            }
        }
        if (revealed) WordButton(stringResource(Res.string.wi_hide), secondary = true) { revealed = false; selected = null }
    }
    // Keep the next action ahead of a potentially twelve-seat poll recap.
    WordVoteCounts(state)
}

@Composable
private fun WordVoteCounts(state: WordImpostorState) {
    val counts = checkNotNull(state.public.voteCounts)
    WordPanel {
        EyebrowLabel(text = stringResource(Res.string.wi_vote_counts), accent = false)
        Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
            state.players.sortedByDescending { counts.getValue(it.id) }.forEach { player ->
                WordScoreBar(
                    label = stringResource(Res.string.wi_vote_count, player.displayName.asBidiArgument(), counts.getValue(player.id)),
                    score = counts.getValue(player.id),
                    maximum = state.players.size,
                )
            }
        }
    }
}

@Composable
internal fun WordResults(
    state: WordImpostorState,
    host: Boolean,
    enabled: Boolean,
    onAction: (WordImpostorAction) -> Unit,
    onLeave: () -> Unit = {},
    isPartyMatch: Boolean = false,
) {
    val result = checkNotNull(state.public.result)
    val matchFinished = state.phase == WordImpostorPhase.MatchResult
    val winners = state.matchWinners()?.takeIf { ids ->
        ids.any { state.public.scores.getValue(it) > 0 }
    }
    ParlorResultsHero(
        title = if (winners != null) stringResource(Res.string.wi_champions, state.names(winners))
            else stringResource(Res.string.wi_result),
        subtitle = stringResource(Res.string.wi_round, state.public.round, state.public.settings.rounds),
    )
    val compactWord = LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        EyebrowLabel(text = stringResource(Res.string.wi_word_was), accent = true)
        Text(
            text = stringResource(WordContentResources.word(result.wordId)),
            style = if (compactWord) ParlorTheme.typography.headingLarge else ParlorTheme.typography.displayLarge,
            color = ParlorTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        WordBody(
            text = stringResource(Res.string.wi_impostors_were, state.names(result.impostors)),
            emphasized = true,
            textAlign = TextAlign.Center,
        )
    }

    when {
        matchFinished && isPartyMatch -> WordButton(stringResource(Res.string.wi_party_exit), enabled, onClick = onLeave)
        host -> WordButton(stringResource(if (matchFinished) Res.string.wi_rematch else Res.string.wi_next), enabled) {
            onAction(
                if (matchFinished) WordImpostorAction.Rematch(state.public.token)
                else WordImpostorAction.NextRound(state.public.token),
            )
        }
        else -> WordStatusPill(text = stringResource(Res.string.wi_wait_host), accent = false)
    }

    var section by remember(state.public.token) { mutableStateOf(0) }
    ParlorTabs(
        options = listOf(
            stringResource(Res.string.wi_scoreboard),
            stringResource(Res.string.wi_phase_results),
            stringResource(Res.string.wi_votes_tab),
        ),
        selectedIndex = section,
        onSelect = { section = it },
    )
    when (section) {
        0 -> {
            WordPanel {
                Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
                    state.players.sortedByDescending { state.public.scores.getValue(it.id) }.forEach { player ->
                        val playerScore = state.public.scores.getValue(player.id)
                        WordScoreBar(
                            label = stringResource(
                                Res.string.wi_score,
                                player.displayName.asBidiArgument(),
                                playerScore,
                                result.awarded.getValue(player.id),
                            ),
                            score = playerScore,
                            maximum = state.public.settings.rounds,
                            highlight = playerScore > 0 && winners?.contains(player.id) == true,
                        )
                    }
                }
            }
        }
        1 -> {
            WordPanel {
                WordBody(
                    text = if (result.correctVoters.isEmpty()) stringResource(Res.string.wi_no_correct_voters)
                        else stringResource(Res.string.wi_correct_voters, state.names(result.correctVoters)),
                    emphasized = result.correctVoters.isNotEmpty(),
                )
                state.players.filter { it.id in result.impostors }.forEach { player ->
                    WordBody(
                        stringResource(
                            Res.string.wi_guess_result,
                            player.displayName.asBidiArgument(),
                            stringResource(WordContentResources.word(result.guesses.getValue(player.id))),
                            result.awarded.getValue(player.id),
                        ),
                    )
                }
            }
        }
        else -> WordVoteCounts(state)
    }
    PublicMatchSummary(state.completedMatchOutcome())
}

private const val LARGE_BALLOT_STACK_SCALE = 1.5f
