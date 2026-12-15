package com.parlor.games.whodunit.ui.screens.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorOptionChipRow
import com.parlor.designsystem.components.ParlorSpotlight
import com.parlor.designsystem.components.parlorSafeContentPadding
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

    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ParlorIconButton(
                ParlorIcons.Back, stringResource(Res.string.setup_back_description), onBack,
                modifier = Modifier.align(Alignment.Start),
            )
            val counts = effectiveRange.toList()
            val only = counts.filter { it in caseSupportedRange }.singleOrNull()
            if (only != null) {
                ParlorSpotlight {
                    Icon(ParlorIcons.Check, null, Modifier.size(48.dp), tint = ParlorTheme.colors.accentEmber)
                    Text(
                        stringResource(Res.string.case_picker_players_format, only.toString()),
                        style = ParlorTheme.typography.displayMedium,
                        color = ParlorTheme.colors.textPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(Res.string.setup_player_count_fixed),
                        style = ParlorTheme.typography.bodyMedium,
                        color = ParlorTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
                val label = stringResource(Res.string.setup_intro_continue)
                ParlorButton(label, { onCountSelected(only) }, label, Modifier.fillMaxWidth())
            } else {
                EyebrowLabel(stringResource(Res.string.setup_player_count_eyebrow))
                Text(
                    stringResource(Res.string.setup_player_count_headline),
                    style = ParlorTheme.typography.displayMedium,
                    color = ParlorTheme.colors.textPrimary,
                )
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
                    color = ParlorTheme.colors.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }

        }
    }
}

enum class PlayerCountDisplayStrategy {
    HideUnsupported,
    ShowAndDisable,
}
