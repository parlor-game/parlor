package com.parlor.games.whodunit.ui.screens.round

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.ParlorSpotlight
import com.parlor.designsystem.components.ParlorTabs
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.SectionDivider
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
    caseDirection: TextDirection = TextDirection.Content,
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
        ClueCard(text = clue.text, caseDirection = caseDirection)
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
    caseDirection: TextDirection = TextDirection.Content,
) {
    DiscussionScreen(
        timerProvider = { timer },
        revealedClues = revealedClues,
        authorityLabel = authorityLabel,
        onAdvance = onAdvance,
        modifier = modifier,
        suspects = suspects,
        caseDirection = caseDirection,
    )
}

@Composable
internal fun DiscussionScreen(
    timerProvider: () -> PublicTimerState?,
    revealedClues: List<RevealedClue>,
    authorityLabel: String,
    onAdvance: () -> Unit,
    modifier: Modifier = Modifier,
    suspects: List<String> = emptyList(),
    caseDirection: TextDirection = TextDirection.Content,
) {
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    val newestFirst = remember(revealedClues) { revealedClues.asReversed() }
    WhodunitTable(
        modifier = modifier,
        actions = {
            if (!compactTypography) {
                DiscussionTimerSlot(
                    timerProvider = timerProvider,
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
            Text(
                stringResource(Res.string.round_discussion_title),
                style = ParlorTheme.typography.headingLarge,
                color = ParlorTheme.colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            revealedClues.lastOrNull()?.let {
                TablePill(
                    stringResource(Res.string.round_eyebrow_format, it.roundIndex),
                    ParlorTheme.colors.surfaceHigher,
                    ParlorTheme.colors.accentEmber,
                )
            }
        }
        if (compactTypography) {
            DiscussionTimerSlot(
                timerProvider = timerProvider,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!compactTypography) {
            ContextRibbon(
                label = stringResource(Res.string.round_context_public),
                detail = authorityLabel,
                tone = ParlorContextTone.Public,
            )
        }
        var folder by remember(suspects, newestFirst) { mutableStateOf(DiscussionFolder.Evidence) }
        if (suspects.isNotEmpty()) DiscussionFolders(folder) { folder = it }
        when (folder) {
            DiscussionFolder.Suspects -> AdaptiveCardGrid(suspects) { name ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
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
                    text = clue.text,
                    eyebrow = stringResource(Res.string.round_clue_eyebrow_format, clue.roundIndex),
                    showTab = suspects.isEmpty(),
                    caseDirection = caseDirection,
                )
            }
        }
        if (compactTypography) {
            ContextRibbon(
                label = stringResource(Res.string.round_context_public),
                detail = authorityLabel,
                tone = ParlorContextTone.Public,
            )
        }
        if (folder == DiscussionFolder.Evidence && newestFirst.size > 1) {
            EyebrowLabel(stringResource(Res.string.round_known_so_far))
            newestFirst.drop(1).forEach { clue ->
                SectionDivider(label = stringResource(Res.string.round_clue_eyebrow_format, clue.roundIndex))
                Text(
                    text = clue.text,
                    style = ParlorTheme.typography.bodyLarge.copy(textDirection = caseDirection),
                    color = ParlorTheme.colors.textPrimary,
                )
            }
        }
    }
}

@Composable
private fun DiscussionTimerSlot(
    timerProvider: () -> PublicTimerState?,
    modifier: Modifier = Modifier,
) {
    val timer = timerProvider() ?: return
    TimerRibbon(
        remainingSeconds = timer.remainingSeconds,
        totalSeconds = timer.totalSeconds,
        paused = timer.paused,
        modifier = modifier,
    )
}

@Composable
private fun DiscussionFolders(folder: DiscussionFolder, onSelect: (DiscussionFolder) -> Unit) {
    val evidenceLabel = stringResource(Res.string.case_public_evidence)
    val suspectsLabel = stringResource(Res.string.case_suspects)
    val dossierLabel = stringResource(Res.string.case_dossier)
    val options = remember(evidenceLabel, suspectsLabel, dossierLabel) {
        listOf(evidenceLabel, suspectsLabel, dossierLabel)
    }
    ParlorTabs(
        options = options,
        selectedIndex = DISCUSSION_FOLDERS.indexOf(folder),
        onSelect = { onSelect(DISCUSSION_FOLDERS[it]) },
    )
}

private enum class DiscussionFolder { Suspects, Dossier, Evidence }

private val DISCUSSION_FOLDERS = listOf(
    DiscussionFolder.Evidence,
    DiscussionFolder.Suspects,
    DiscussionFolder.Dossier,
)

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
