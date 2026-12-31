package com.parlor.games.mafia.ui.screens.handoff

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.designsystem.components.ParlorPrivacyCover
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.handoff_hide_screen
import com.parlor.games.mafia.resources.handoff_keep_hidden
import com.parlor.games.mafia.resources.handoff_pass_to_format
import com.parlor.games.mafia.resources.handoff_player_only_format
import com.parlor.games.mafia.resources.handoff_private_turn
import com.parlor.games.mafia.resources.handoff_reveal
import com.parlor.games.mafia.resources.handoff_reveal_description_format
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
        stringResource(Res.string.handoff_pass_to_format, nextPlayerName.asBidiArgument())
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
    val isolatedName = playerName.asBidiArgument()
    ParlorPrivacyCover(
        label = stringResource(Res.string.handoff_private_turn),
        artwork = ParlorArtwork.Moon,
        scrollModifier = Modifier.verticalScroll(rememberScrollState()),
        eyebrow = eyebrow,
        title = playerName,
        subtitle = stringResource(Res.string.handoff_keep_hidden),
        revealLabel = stringResource(Res.string.handoff_reveal),
        revealDescription = stringResource(Res.string.handoff_reveal_description_format, isolatedName),
        detail = stringResource(Res.string.handoff_player_only_format, isolatedName),
        onReveal = onRevealed,
        modifier = modifier,
    )
}
