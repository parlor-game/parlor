package com.parlor.games.mafia.ui.flow.passandplay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.state.Player
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.setup_back
import com.parlor.games.mafia.resources.setup_back_description
import com.parlor.games.mafia.resources.setup_eyebrow
import com.parlor.games.mafia.resources.setup_loading
import com.parlor.games.mafia.resources.setup_player_count_button_description_format
import com.parlor.games.mafia.resources.setup_player_count_button_format
import com.parlor.games.mafia.resources.setup_player_count_headline
import com.parlor.games.mafia.resources.setup_player_count_range_format
import com.parlor.games.mafia.ui.screens.setup.MafiaPlayerEntryScreen
import org.jetbrains.compose.resources.stringResource

/**
 * Local pass-and-play pre-session setup flow (player count → player names).
 *
 * Emits the validated roster to the SDK local host, which creates and persists
 * the session and renders [MafiaPassAndPlayPhaseRouter].
 */
@Composable
internal fun MafiaLocalSetupFlow(
    supportedPlayerCounts: IntRange,
    onConfirmPlayers: (List<Player>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedPlayerCount by rememberSaveable { mutableStateOf<Int?>(null) }

    InPlaceBackHandler(selectedPlayerCount != null) {
        selectedPlayerCount = null
    }

    val count = selectedPlayerCount
    if (count == null) {
        MafiaPlayerCountScreen(
            range = supportedPlayerCounts,
            onCountSelected = { selectedPlayerCount = it },
            onBack = onBack,
            modifier = modifier,
        )
    } else {
        MafiaPlayerEntryScreen(
            playerCount = count,
            onConfirm = { names ->
                onConfirmPlayers(
                    names.mapIndexed { index, name ->
                        Player(
                            id = PlayerId("p${index + 1}"),
                            displayName = name.trim(),
                            seat = index,
                        )
                    },
                )
            },
            onBack = { selectedPlayerCount = null },
            modifier = modifier,
        )
    }
}

@Composable
private fun MafiaPlayerCountScreen(
    range: IntRange,
    onCountSelected: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    HeroBackdrop(modifier = modifier.fillMaxSize(), print = TablePrint.Skyline) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!compactTypography) {
                CatalogArtworkBadge(
                    artwork = ParlorArtwork.Moon,
                    modifier = Modifier.size(ParlorTheme.spacing.xxxl),
                )
            }
            EyebrowLabel(text = stringResource(Res.string.setup_eyebrow), textAlign = TextAlign.Center)
            Text(
                text = stringResource(Res.string.setup_player_count_headline),
                style = ParlorTheme.typography.displayMedium,
                color = ParlorTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(
                    Res.string.setup_player_count_range_format,
                    range.first,
                    range.last,
                ),
                style = ParlorTheme.typography.bodyLarge,
                color = ParlorTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )

            ParlorCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                ) {
                    range.forEach { n ->
                        ParlorButton(
                            label = stringResource(Res.string.setup_player_count_button_format, n),
                            contentDescription = stringResource(
                                Res.string.setup_player_count_button_description_format,
                                n,
                            ),
                            onClick = { onCountSelected(n) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            ParlorButton(
                label = stringResource(Res.string.setup_back),
                contentDescription = stringResource(Res.string.setup_back_description),
                onClick = onBack,
                variant = ParlorButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Loading screen used during transient local phase handoffs. */
@Composable
internal fun MafiaLoadingScreen(modifier: Modifier = Modifier) {
    HeroBackdrop(modifier = modifier.fillMaxSize(), print = TablePrint.Skyline) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(
                ParlorTheme.spacing.l,
                Alignment.CenterVertically,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EyebrowLabel(
                text = stringResource(Res.string.setup_loading),
                accent = false,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
