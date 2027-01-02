package com.parlor.games.whodunit.ui.screens.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorSpotlight
import com.parlor.designsystem.components.TablePill
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.setup_briefing_begin
import com.parlor.games.whodunit.resources.setup_briefing_begin_description
import com.parlor.games.whodunit.resources.setup_briefing_card_1
import com.parlor.games.whodunit.resources.setup_briefing_card_2
import com.parlor.games.whodunit.resources.setup_briefing_card_3
import com.parlor.games.whodunit.resources.setup_briefing_card_4
import com.parlor.games.whodunit.resources.setup_briefing_continue
import com.parlor.games.whodunit.resources.setup_briefing_continue_description
import com.parlor.games.whodunit.resources.setup_briefing_eyebrow
import com.parlor.games.whodunit.ui.components.WhodunitTable
import org.jetbrains.compose.resources.stringResource

@Composable
fun RulesBriefingScreen(
    cardIndex: Int,
    onAdvance: (Int) -> Unit,
    modifier: Modifier = Modifier,
    waitingMessage: String? = null,
    continueEnabled: Boolean = true,
) {
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    val cards = listOf(
        stringResource(Res.string.setup_briefing_card_1),
        stringResource(Res.string.setup_briefing_card_2),
        stringResource(Res.string.setup_briefing_card_3),
        stringResource(Res.string.setup_briefing_card_4),
    )
    val safeIndex = cardIndex.coerceIn(0, cards.size - 1)
    val isLast = safeIndex == cards.size - 1
    val buttonLabel = if (isLast) {
        stringResource(Res.string.setup_briefing_begin)
    } else {
        stringResource(Res.string.setup_briefing_continue)
    }
    val buttonDescription = if (isLast) {
        stringResource(Res.string.setup_briefing_begin_description)
    } else {
        stringResource(Res.string.setup_briefing_continue_description)
    }
    WhodunitTable(
        modifier = modifier,
        actions = {
            if (isLast && waitingMessage != null) {
                Text(
                    text = waitingMessage,
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            ParlorButton(
                label = buttonLabel,
                contentDescription = buttonDescription,
                onClick = { onAdvance(safeIndex + 1) },
                enabled = !isLast || continueEnabled,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        EyebrowLabel(text = stringResource(Res.string.setup_briefing_eyebrow))
        Row(
            modifier = Modifier.fillMaxWidth().semantics {
                progressBarRangeInfo = ProgressBarRangeInfo((safeIndex + 1).toFloat(), 1f..cards.size.toFloat())
            },
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
        ) {
            repeat(cards.size) { index ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(ParlorTheme.spacing.xxs)
                        .clip(RoundedCornerShape(ParlorTheme.radii.pill))
                        .background(
                            if (index <= safeIndex) {
                                ParlorTheme.colors.accentEmber
                            } else {
                                ParlorTheme.colors.borderElevated
                            },
                        ),
                )
            }
        }
        ParlorSpotlight {
            if (!compactTypography) {
                CatalogArtworkBadge(artwork = ParlorArtwork.CaseFile, modifier = Modifier.size(80.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cards.indices.forEach { index ->
                    val current = index == safeIndex
                    val colors = ParlorTheme.colors
                    TablePill(
                        (index + 1).toString().padStart(2, '0'),
                        if (current) colors.accentEmber else colors.surfaceInset,
                        if (current) colors.textOnAccent else colors.textSecondary,
                    )
                }
            }
            Text(
                modifier = Modifier.padding(vertical = 20.dp),
                text = cards[safeIndex],
                style = ParlorTheme.typography.headingLarge,
                color = ParlorTheme.colors.textPrimary,
            )
        }
    }
}

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
