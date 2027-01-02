package com.parlor.games.whodunit.ui.screens.reveal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.content.Character
import com.parlor.games.whodunit.domain.state.PlayerRole
import com.parlor.core.ids.CharacterId
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.private_do_not_pass
import com.parlor.games.whodunit.resources.private_player_only_format
import com.parlor.games.whodunit.resources.private_screen_label
import com.parlor.games.whodunit.resources.reveal_gate_headline_format
import com.parlor.games.whodunit.resources.reveal_gate_hold_hint
import com.parlor.games.whodunit.resources.reveal_gate_instruction
import com.parlor.games.whodunit.resources.reveal_handoff_self_subtitle
import com.parlor.games.whodunit.resources.reveal_handoff_self_title_format
import com.parlor.games.whodunit.resources.reveal_handoff_subtitle
import com.parlor.games.whodunit.resources.reveal_handoff_title_format
import com.parlor.games.whodunit.resources.reveal_hide_end
import com.parlor.games.whodunit.resources.reveal_hide_next_format
import com.parlor.games.whodunit.resources.reveal_hide_self
import com.parlor.games.whodunit.resources.reveal_waiting_eyebrow
import com.parlor.games.whodunit.resources.reveal_waiting_finishing
import com.parlor.games.whodunit.resources.reveal_waiting_subtitle
import com.parlor.games.whodunit.resources.reveal_waiting_title_format
import com.parlor.games.whodunit.ui.components.CandlelitCover
import com.parlor.games.whodunit.ui.components.DossierCard
import com.parlor.games.whodunit.ui.components.HideScreen
import com.parlor.games.whodunit.ui.components.WaxSealReveal
import org.jetbrains.compose.resources.stringResource

@Composable
fun CharacterRevealHandoffScreen(
    playerName: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    isMultiDevice: Boolean = false,
) {
    val isolatedName = playerName.asBidiArgument()
    CandlelitCover(
        title = stringResource(
            if (isMultiDevice) {
                Res.string.reveal_handoff_self_title_format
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
        footer = footer,
    )
}

/**
 * Multi-device waiting surface shown after this device has confirmed its own
 * dossier while another active player is still completing the simultaneous
 * reveal ceremony. There is no action affordance: the screen clears from the
 * next authoritative snapshot once all required confirmations arrive.
 */
@Composable
fun CharacterRevealWaitingScreen(
    activePlayerName: String?,
    modifier: Modifier = Modifier,
) {
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            EyebrowLabel(
                text = stringResource(Res.string.reveal_waiting_eyebrow),
                textAlign = TextAlign.Center,
            )
            val title = if (activePlayerName != null) {
                stringResource(Res.string.reveal_waiting_title_format, activePlayerName.asBidiArgument())
            } else {
                stringResource(Res.string.reveal_waiting_finishing)
            }
            Text(
                text = title,
                style = ParlorTheme.typography.displayMedium,
                color = ParlorTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = ParlorTheme.spacing.m)
                    .semantics { heading() },
            )
            Text(
                text = stringResource(Res.string.reveal_waiting_subtitle),
                style = ParlorTheme.typography.bodyLarge,
                color = ParlorTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = ParlorTheme.spacing.s),
            )
        }
    }
}

@Composable
fun CharacterRevealGateScreen(
    playerName: String,
    onRevealed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.l, Alignment.CenterVertically),
        ) {
            val isolatedName = playerName.asBidiArgument()
            ContextRibbon(
                label = stringResource(Res.string.private_screen_label),
                detail = stringResource(Res.string.private_player_only_format, isolatedName),
                tone = ParlorContextTone.Private,
            )
            Text(
                text = stringResource(Res.string.reveal_gate_headline_format, isolatedName),
                style = ParlorTheme.typography.displayMedium,
                color = ParlorTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
            )
            Text(
                text = stringResource(Res.string.reveal_gate_instruction),
                style = ParlorTheme.typography.bodyLarge,
                color = ParlorTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            WaxSealReveal(
                label = stringResource(Res.string.reveal_gate_hold_hint),
                onRevealed = onRevealed,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun DossierRevealScreen(
    character: Character,
    role: PlayerRole,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    allCharacters: List<Character> = emptyList(),
    deflectionTargets: List<CharacterId> = emptyList(),
    caseDirection: TextDirection = TextDirection.Content,
    isMultiDevice: Boolean = false,
) {
    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .parlorSafeContentPadding(ParlorTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        ) {
            ContextRibbon(
                label = stringResource(Res.string.private_screen_label),
                detail = stringResource(Res.string.private_do_not_pass),
                tone = ParlorContextTone.Private,
            )
            DossierCard(
                character = character,
                role = role,
                onDone = onDone,
                modifier = Modifier.weight(1f),
                allCharacters = allCharacters,
                deflectionTargets = deflectionTargets,
                caseDirection = caseDirection,
                isMultiDevice = isMultiDevice,
            )
        }
    }
}

@Composable
fun HideAndPassScreen(
    nextPlayerName: String?,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    isMultiDevice: Boolean = false,
) {
    val text = when {
        isMultiDevice -> stringResource(Res.string.reveal_hide_self)
        nextPlayerName != null -> stringResource(Res.string.reveal_hide_next_format, nextPlayerName.asBidiArgument())
        else -> stringResource(Res.string.reveal_hide_end)
    }
    HideScreen(line = text, onTap = onTap, modifier = modifier, footer = footer)
}
