package com.parlor.games.whodunit.ui.screens.vote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.BallotSeat
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.private_player_only_format
import com.parlor.games.whodunit.resources.private_screen_label
import com.parlor.games.whodunit.resources.reveal_handoff_self_subtitle
import com.parlor.games.whodunit.resources.reveal_handoff_subtitle
import com.parlor.games.whodunit.resources.reveal_handoff_title_format
import com.parlor.games.whodunit.resources.vote_ballot_headline_format
import com.parlor.games.whodunit.resources.vote_ballot_instruction
import com.parlor.games.whodunit.resources.vote_ballot_refuse
import com.parlor.games.whodunit.resources.vote_ballot_refuse_description
import com.parlor.games.whodunit.resources.vote_handoff_self_title_format
import com.parlor.games.whodunit.resources.vote_lock
import com.parlor.games.whodunit.resources.vote_tied_begin_revote
import com.parlor.games.whodunit.resources.vote_tied_begin_revote_description
import com.parlor.games.whodunit.resources.vote_tied_body
import com.parlor.games.whodunit.resources.vote_tied_eyebrow
import com.parlor.games.whodunit.resources.whodunit_list_separator
import com.parlor.games.whodunit.ui.components.CandlelitCover
import com.parlor.games.whodunit.ui.components.WhodunitTable
import org.jetbrains.compose.resources.stringResource

/**
 * Vote ballot. [onRefuse] is the explicit refuse-to-vote affordance: tally-
 * equivalent to abstain but UI-distinct, so players who actively decline to
 * participate aren't conflated with players who simply have no opinion.
 */
@Composable
fun VoteBallotScreen(
    currentVoterName: String,
    candidates: List<Pair<PlayerId, String>>,
    onVote: (PlayerId) -> Unit,
    onRefuse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember(currentVoterName, candidates) { mutableStateOf<PlayerId?>(null) }
    InPlaceBackHandler(selected != null) { selected = null }
    WhodunitTable(
        modifier = modifier,
        actions = {
            if (selected != null) {
                val confirm = stringResource(Res.string.vote_lock)
                ParlorButton(
                    label = confirm,
                    contentDescription = confirm,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        selected?.let { target ->
                            selected = null
                            onVote(target)
                        }
                    },
                )
            }
            ParlorButton(
                label = stringResource(Res.string.vote_ballot_refuse),
                contentDescription = stringResource(Res.string.vote_ballot_refuse_description),
                onClick = onRefuse,
                modifier = Modifier.fillMaxWidth(),
                variant = ParlorButtonVariant.Ghost,
            )
        },
    ) {
        val isolatedVoterName = currentVoterName.asBidiArgument()
        Text(
            text = stringResource(Res.string.vote_ballot_headline_format, isolatedVoterName),
            style = ParlorTheme.typography.headingLarge,
            color = ParlorTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(Res.string.vote_ballot_instruction),
            style = ParlorTheme.typography.bodyLarge,
            color = ParlorTheme.colors.textSecondary,
        )
        ContextRibbon(
            label = stringResource(Res.string.private_screen_label),
            detail = stringResource(
                Res.string.private_player_only_format,
                isolatedVoterName,
            ),
            tone = ParlorContextTone.Private,
        )
        candidates.forEach { (id, name) ->
            BallotSeat(name, selected == id, onSelect = { selected = id })
        }
    }
}

@Composable
fun VoteHandoffScreen(
    nextVoterName: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    isMultiDevice: Boolean = false,
) {
    val isolatedName = nextVoterName.asBidiArgument()
    CandlelitCover(
        title = stringResource(
            if (isMultiDevice) {
                Res.string.vote_handoff_self_title_format
            } else {
                Res.string.reveal_handoff_title_format
            },
            isolatedName,
        ),
        subtitle = stringResource(
            if (isMultiDevice) {
                Res.string.reveal_handoff_self_subtitle
            } else {
                Res.string.reveal_handoff_subtitle
            },
        ),
        onDismiss = onContinue,
        modifier = modifier,
    )
}

@Composable
fun TiedRevoteScreen(
    tiedNames: List<String>,
    onBeginRevote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ParlorCard(modifier = Modifier.fillMaxWidth(), hero = true) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EyebrowLabel(text = stringResource(Res.string.vote_tied_eyebrow))
                    val compactHeading = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
                    Text(
                        text = tiedNames.joinToString(
                            separator = stringResource(Res.string.whodunit_list_separator),
                        ) { it.asBidiArgument() },
                        style = if (compactHeading) {
                            ParlorTheme.typography.headingLarge
                        } else {
                            ParlorTheme.typography.displayLarge
                        },
                        color = ParlorTheme.colors.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(Res.string.vote_tied_body),
                        style = ParlorTheme.typography.bodyLarge,
                        color = ParlorTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(ParlorTheme.spacing.l))
            ParlorButton(
                label = stringResource(Res.string.vote_tied_begin_revote),
                contentDescription = stringResource(Res.string.vote_tied_begin_revote_description),
                onClick = onBeginRevote,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
