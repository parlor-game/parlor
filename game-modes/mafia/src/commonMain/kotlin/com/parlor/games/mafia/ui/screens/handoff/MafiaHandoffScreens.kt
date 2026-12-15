package com.parlor.games.mafia.ui.screens.handoff

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.handoff_hide_screen
import com.parlor.games.mafia.resources.handoff_keep_hidden
import com.parlor.games.mafia.resources.handoff_pass_to_format
import com.parlor.games.mafia.resources.handoff_player_only_format
import com.parlor.games.mafia.resources.handoff_private_turn
import com.parlor.games.mafia.resources.handoff_reveal
import com.parlor.games.mafia.resources.handoff_reveal_description_format
import com.parlor.games.mafia.resources.waiting_active_player_taking_turn_format
import com.parlor.games.mafia.resources.waiting_night_eyebrow
import com.parlor.games.mafia.resources.waiting_wait_quietly
import com.parlor.games.mafia.ui.components.MafiaCandlelitCover
import com.parlor.games.mafia.ui.components.MafiaHideScreen
import org.jetbrains.compose.resources.stringResource

/**
 * Pass-the-phone cover: shows the next player's name and asks the device
 * to be handed over. Tapping dismisses and reveals the [MafiaRoleRevealGateScreen].
 */
@Composable
fun MafiaHideAndPassScreen(
    nextPlayerName: String?,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val line = if (nextPlayerName != null) {
        stringResource(Res.string.handoff_pass_to_format, nextPlayerName)
    } else {
        stringResource(Res.string.handoff_hide_screen)
    }
    MafiaHideScreen(line = line, onTap = onTap, modifier = modifier)
}

/**
 * Greets the named player and prompts them to confirm they are holding the
 * device alone before revealing private content.
 */
@Composable
fun MafiaRoleRevealHandoffScreen(
    playerName: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MafiaCandlelitCover(
        playerName = playerName,
        onDismiss = onContinue,
        modifier = modifier,
    )
}

/**
 * Final confirmation before private content is shown. Mafia uses a plain
 * "Reveal" button rather than the press-and-hold wax seal Whodunit uses,
 * keeping the night-themed flow simpler.
 */
@Composable
fun MafiaRoleRevealGateScreen(
    playerName: String,
    eyebrow: String,
    onRevealed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ParlorTheme.colors
    val cardShape = RoundedCornerShape(24.dp)
    val largeText = LocalDensity.current.fontScale >= 1.4f
    val glow = Brush.verticalGradient(
        listOf(colors.accentEmber.copy(alpha = 0.16f), SealedMafiaCardSurface, SealedMafiaCardSurface),
    )
    Box(
        modifier = modifier.fillMaxSize().background(colors.coverScreen),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(glow)
                    .border(1.5.dp, colors.accentEmber.copy(alpha = 0.55f), cardShape)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accentEmber.copy(alpha = 0.16f))
                            .border(1.dp, colors.accentEmber.copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(ParlorIcons.Lock, null, Modifier.size(14.dp), tint = colors.coverScreenTextPrimary)
                        Text(
                            text = stringResource(Res.string.handoff_private_turn).uppercase(),
                            style = ParlorTheme.typography.labelSmall,
                            color = colors.coverScreenTextPrimary,
                        )
                    }
                    if (!largeText) {
                        CatalogArtworkBadge(artwork = ParlorArtwork.Moon, modifier = Modifier.size(36.dp))
                    }
                }

                if (!largeText) {
                    PlayerAvatar(
                        name = playerName,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .size(68.dp)
                            .border(1.dp, colors.accentEmber.copy(alpha = 0.35f), CircleShape)
                            .padding(4.dp)
                            .border(2.dp, colors.accentEmber, CircleShape)
                            .clip(CircleShape),
                    )
                }

                Text(
                    text = eyebrow.uppercase(),
                    style = ParlorTheme.typography.labelMedium,
                    color = colors.accentEmber,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = playerName,
                    style = ParlorTheme.typography.displayMedium,
                    color = colors.coverScreenTextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(Res.string.handoff_keep_hidden),
                    style = ParlorTheme.typography.bodyMedium,
                    color = colors.coverScreenTextSecondary,
                    textAlign = TextAlign.Center,
                )
                ParlorButton(
                    label = stringResource(Res.string.handoff_reveal),
                    onClick = onRevealed,
                    contentDescription = stringResource(Res.string.handoff_reveal_description_format, playerName),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    illuminated = true,
                )
                Text(
                    text = stringResource(Res.string.handoff_player_only_format, playerName),
                    style = ParlorTheme.typography.labelSmall,
                    color = colors.coverScreenTextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SealedMafiaFooterPill)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
    }
}

private val SealedMafiaCardSurface = Color(0xFF141318)
private val SealedMafiaFooterPill = Color(0xFF1E1C24)

/**
 * Multi-device waiting screen — peers see this when the active private
 * segment belongs to another player. No action affordance: cleared when
 * the host advances state.
 */
@Composable
fun MafiaPrivateWaitingScreen(
    activePlayerName: String,
    modifier: Modifier = Modifier,
) {
    val largeText = LocalDensity.current.fontScale >= 1.3f
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ParlorCard(modifier = Modifier.fillMaxWidth(), hero = true) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
                ) {
                    if (!largeText) {
                        CatalogArtworkBadge(artwork = ParlorArtwork.Moon, modifier = Modifier.size(56.dp))
                    }
                    EyebrowLabel(text = stringResource(Res.string.waiting_night_eyebrow), textAlign = TextAlign.Center)
                    Text(
                        text = stringResource(Res.string.waiting_active_player_taking_turn_format, activePlayerName),
                        style = ParlorTheme.typography.displayMedium,
                        color = ParlorTheme.colors.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(Res.string.waiting_wait_quietly),
                        style = ParlorTheme.typography.bodyLarge,
                        color = ParlorTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = ParlorTheme.spacing.xs),
                    )
                }
            }
        }
    }
}
