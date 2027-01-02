package com.parlor.games.whodunit.ui.screens.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorIconButtonVariant
import com.parlor.designsystem.components.ParlorOptionChipRow
import com.parlor.designsystem.components.SectionDivider
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.case_picker_players_format
import com.parlor.games.whodunit.resources.setup_back_description
import com.parlor.games.whodunit.resources.setup_intro_continue
import com.parlor.games.whodunit.resources.setup_player_count_case_cap_format
import com.parlor.games.whodunit.resources.setup_player_count_eyebrow
import com.parlor.games.whodunit.resources.setup_player_count_fixed
import com.parlor.games.whodunit.resources.setup_player_count_headline
import com.parlor.games.whodunit.resources.setup_player_count_seat_format
import org.jetbrains.compose.resources.stringResource

/**
 * Player-count selection intersects the module and selected-case ranges.
 * The default hides unsupported values; callers may instead render the full
 * module range with unsupported counts disabled.
 */
@Composable
fun PlayerCountScreen(
    moduleRange: IntRange,
    caseSupportedRange: IntRange,
    displayStrategy: PlayerCountDisplayStrategy = PlayerCountDisplayStrategy.HideUnsupported,
    onCountSelected: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val effectiveRange = when (displayStrategy) {
        PlayerCountDisplayStrategy.HideUnsupported -> maxOf(moduleRange.first, caseSupportedRange.first)..
            minOf(moduleRange.last, caseSupportedRange.last)
        PlayerCountDisplayStrategy.ShowAndDisable -> moduleRange
    }
    val colors = ParlorTheme.colors
    val compact = LocalDensity.current.fontScale >= COMPACT_SETUP_SCALE

    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.l),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ParlorIconButton(
                    icon = ParlorIcons.Back,
                    contentDescription = stringResource(Res.string.setup_back_description),
                    onClick = onBack,
                    variant = ParlorIconButtonVariant.Ghost,
                    tint = colors.textPrimary,
                )
                EyebrowLabel(stringResource(Res.string.setup_player_count_eyebrow))
            }

            val counts = effectiveRange.toList()
            val only = counts.filter { it in caseSupportedRange }.singleOrNull()
            if (only != null) {
                FixedPlayerCountDossier(count = only, compact = compact)
                val label = stringResource(Res.string.setup_intro_continue)
                ParlorButton(
                    label = label,
                    onClick = { onCountSelected(only) },
                    contentDescription = label,
                    modifier = Modifier.fillMaxWidth(),
                    illuminated = true,
                )
            } else {
                Text(
                    stringResource(Res.string.setup_player_count_headline),
                    style = ParlorTheme.typography.displayMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                if (!compact) {
                    CatalogCover(
                        artwork = ParlorArtwork.CaseFile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = MAX_DOSSIER_COVER_HEIGHT)
                            .aspectRatio(DOSSIER_COVER_RATIO)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, colors.borderAccent.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                    )
                }
                ParlorOptionChipRow(
                    options = counts.map { it.toString() },
                    selectedIndex = -1,
                    optionEnabled = { counts[it] in caseSupportedRange },
                    onSelect = { onCountSelected(counts[it]) },
                )
            }
            if (displayStrategy == PlayerCountDisplayStrategy.ShowAndDisable &&
                caseSupportedRange.last < moduleRange.last
            ) {
                Text(
                    text = stringResource(
                        Res.string.setup_player_count_case_cap_format,
                        caseSupportedRange.last,
                    ),
                    style = ParlorTheme.typography.bodyMedium,
                    color = colors.textTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun FixedPlayerCountDossier(count: Int, compact: Boolean) {
    val colors = ParlorTheme.colors
    val wash = Brush.verticalGradient(listOf(colors.accentEmber.copy(alpha = 0.14f), colors.transparent))
    ParlorCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp, hero = true) {
        Column(modifier = Modifier.fillMaxWidth().background(wash)) {
            if (!compact) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp)
                        .heightIn(max = MAX_DOSSIER_COVER_HEIGHT)
                        .aspectRatio(DOSSIER_COVER_RATIO)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, colors.borderAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                ) {
                    CatalogCover(ParlorArtwork.CaseFile, Modifier.fillMaxSize())
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.accentEmber.copy(alpha = 0.14f))
                        .border(1.dp, colors.accentEmber.copy(alpha = 0.45f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(ParlorIcons.Check, null, Modifier.size(14.dp), tint = colors.accentEmber)
                    Text(
                        text = stringResource(Res.string.setup_player_count_eyebrow),
                        style = ParlorTheme.typography.labelSmall,
                        color = colors.accentEmber,
                    )
                }
                Text(
                    text = stringResource(Res.string.case_picker_players_format, count.toString()),
                    style = ParlorTheme.typography.displayMedium,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(Res.string.setup_player_count_fixed),
                    style = ParlorTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
                if (!compact && count in 2..8) {
                    SectionDivider(Modifier.padding(top = 4.dp))
                    SuspectSeatGrid(count)
                }
            }
        }
    }
}

@Composable
private fun SuspectSeatGrid(count: Int) {
    val colors = ParlorTheme.colors
    val seatShape = RoundedCornerShape(14.dp)
    val columns = if (count <= 4) 2 else 3
    val rows = (1..count).chunked(columns)
    Column(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { rowSeats ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowSeats.forEach { seatNumber ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(seatShape)
                            .background(colors.surfaceInset)
                            .border(1.dp, colors.borderSubtle, seatShape)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(colors.accentEmber.copy(alpha = 0.16f))
                                .border(1.dp, colors.accentEmber.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(ParlorIcons.Profile, null, Modifier.size(14.dp), tint = colors.accentEmber)
                        }
                        Text(
                            text = stringResource(Res.string.setup_player_count_seat_format, seatNumber),
                            style = ParlorTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }
    }
}

enum class PlayerCountDisplayStrategy {
    HideUnsupported,
    ShowAndDisable,
}

private const val COMPACT_SETUP_SCALE = 1.4f
private const val DOSSIER_COVER_RATIO = 2.25f
private val MAX_DOSSIER_COVER_HEIGHT = 220.dp
