package com.parlor.games.whodunit.ui.screens.round

import com.parlor.designsystem.components.AdaptiveCardGrid
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.ParlorSpotlight
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.TablePill
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.domain.state.PublicTimerState
import com.parlor.games.whodunit.domain.state.RevealedClue
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.case_dossier
import com.parlor.games.whodunit.resources.case_public_evidence
import com.parlor.games.whodunit.resources.case_sealed
import com.parlor.games.whodunit.resources.case_suspects
import com.parlor.games.whodunit.resources.round_begin_discussion
import com.parlor.games.whodunit.resources.round_begin_discussion_description
import com.parlor.games.whodunit.resources.round_clue_eyebrow_format
import com.parlor.games.whodunit.resources.round_context_public
import com.parlor.games.whodunit.resources.round_discussion_title
import com.parlor.games.whodunit.resources.round_eyebrow_format
import com.parlor.games.whodunit.resources.round_known_so_far
import com.parlor.games.whodunit.resources.round_move_on
import com.parlor.games.whodunit.resources.round_move_on_description
import com.parlor.games.whodunit.resources.round_reveal_clue_button
import com.parlor.games.whodunit.resources.round_reveal_clue_description
import com.parlor.games.whodunit.ui.components.ClueCard
import com.parlor.games.whodunit.ui.components.TimerRibbon
import com.parlor.games.whodunit.ui.components.WhodunitTable
import org.jetbrains.compose.resources.stringResource

@Composable
fun RoundTitleCardScreen(
    roundIndex: Int,
    title: String,
    tagline: String,
    authorityLabel: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    WhodunitTable(
        modifier = modifier,
        actions = {
            ParlorButton(
                label = stringResource(Res.string.round_reveal_clue_button),
                contentDescription = stringResource(Res.string.round_reveal_clue_description),
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        ContextRibbon(
            label = stringResource(Res.string.round_context_public),
            detail = authorityLabel,
            tone = ParlorContextTone.Public,
        )
        ParlorCard(modifier = Modifier.fillMaxWidth(), hero = true) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            ) {
                if (!compactTypography) {
                    CatalogArtworkBadge(
                        artwork = ParlorArtwork.CaseFile,
                        modifier = Modifier.size(ParlorTheme.spacing.xxxl),
                    )
                }
                EyebrowLabel(
                    text = stringResource(Res.string.round_eyebrow_format, roundIndex),
                    accent = true,
                )
                Text(
                    text = title,
                    style = ParlorTheme.typography.headingLarge,
                    color = ParlorTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = tagline,
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun ClueRevealScreen(
    clue: RevealedClue,
    authorityLabel: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WhodunitTable(
        modifier = modifier,
        actions = {
            ParlorButton(
                label = stringResource(Res.string.round_begin_discussion),
                contentDescription = stringResource(Res.string.round_begin_discussion_description),
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        ContextRibbon(
            label = stringResource(Res.string.round_context_public),
            detail = authorityLabel,
            tone = ParlorContextTone.Public,
        )
        EyebrowLabel(
            text = stringResource(Res.string.round_clue_eyebrow_format, clue.roundIndex),
            accent = false,
        )
        ClueCard(text = clue.text)
    }
}

@Composable
fun DiscussionScreen(
    timer: PublicTimerState?,
    revealedClues: List<RevealedClue>,
    authorityLabel: String,
    onAdvance: () -> Unit,
    modifier: Modifier = Modifier,
    suspects: List<String> = emptyList(),
) {
    WhodunitTable(
        modifier = modifier,
        actions = {
            if (timer != null) {
                TimerRibbon(
                    remainingSeconds = timer.remainingSeconds,
                    totalSeconds = timer.totalSeconds,
                    paused = timer.paused,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            ParlorButton(
                label = stringResource(Res.string.round_move_on),
                contentDescription = stringResource(Res.string.round_move_on_description),
                onClick = onAdvance,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.round_discussion_title), style = ParlorTheme.typography.headingLarge,
                color = ParlorTheme.colors.textPrimary, modifier = Modifier.semantics { heading() })
            revealedClues.lastOrNull()?.let {
                TablePill(stringResource(Res.string.round_eyebrow_format, it.roundIndex),
                    ParlorTheme.colors.surfaceHigher, ParlorTheme.colors.accentEmber)
            }
        }
        ContextRibbon(
            label = stringResource(Res.string.round_context_public),
            detail = authorityLabel,
            tone = ParlorContextTone.Public,
        )
        val newestFirst = revealedClues.asReversed()
        var folder by remember(suspects, newestFirst) { mutableStateOf(DiscussionFolder.Evidence) }
        if (suspects.isNotEmpty()) DiscussionFolders(folder) { folder = it }
        when (folder) {
            DiscussionFolder.Suspects -> AdaptiveCardGrid(suspects) { name ->
                ParlorCard(Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PlayerAvatar(name, Modifier.size(40.dp))
                        Text(name, color = ParlorTheme.colors.textPrimary, style = ParlorTheme.typography.headingMedium)
                    }
                }
            }
            DiscussionFolder.Dossier -> ParlorSpotlight {
                Icon(ParlorIcons.Lock, null, Modifier.size(32.dp), tint = ParlorTheme.colors.accentEmber)
                Text(
                    stringResource(Res.string.case_sealed),
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            DiscussionFolder.Evidence -> newestFirst.firstOrNull()?.let { clue ->
                ClueCard(
                    text = clue.text, eyebrow = stringResource(Res.string.round_clue_eyebrow_format, clue.roundIndex),
                    showTab = suspects.isEmpty(),
                )
            }
        }
        if (folder == DiscussionFolder.Evidence && newestFirst.size > 1) {
            EyebrowLabel(stringResource(Res.string.round_known_so_far))
            newestFirst.drop(1).forEach { clue ->
                ClueCard(
                    text = clue.text, eyebrow = stringResource(Res.string.round_clue_eyebrow_format, clue.roundIndex),
                    showTab = suspects.isEmpty(),
                )
            }
        }
    }
}

@Composable
private fun DiscussionFolders(folder: DiscussionFolder, onSelect: (DiscussionFolder) -> Unit) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(14.dp)
    FlowRow(
        Modifier.fillMaxWidth().background(colors.surfaceInset, shape)
            .border(1.dp, colors.borderSubtle, shape).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(DiscussionFolder.Evidence, DiscussionFolder.Suspects, DiscussionFolder.Dossier).forEach { tab ->
            val active = folder == tab
            val title = when (tab) {
                DiscussionFolder.Suspects -> Res.string.case_suspects
                DiscussionFolder.Dossier -> Res.string.case_dossier
                DiscussionFolder.Evidence -> Res.string.case_public_evidence
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) colors.accentEmber else colors.surfaceInset)
                    .selectable(active, role = Role.Tab) { onSelect(tab) }
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(title),
                    color = if (active) colors.textOnAccent else colors.textPrimary,
                    style = ParlorTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private enum class DiscussionFolder { Suspects, Dossier, Evidence }

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
