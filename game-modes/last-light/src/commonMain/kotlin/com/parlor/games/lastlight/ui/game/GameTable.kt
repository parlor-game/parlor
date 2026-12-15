// Adapted from PartyDeck Standard, commit df649e6c896203bdf93130f6497e229757d5da30.
package com.parlor.games.lastlight.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.games.lastlight.domain.model.GameView
import com.parlor.games.lastlight.domain.model.PlayerId
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.game_challenge_help
import com.parlor.games.lastlight.resources.game_challenge_help_body
import com.parlor.games.lastlight.resources.game_challenge_help_hide
import com.parlor.games.lastlight.resources.game_claim_facedown
import com.parlor.games.lastlight.resources.game_claim_sentence
import com.parlor.games.lastlight.resources.game_hide_previous_reveal
import com.parlor.games.lastlight.resources.game_latest_claim
import com.parlor.games.lastlight.resources.game_open_instruction
import com.parlor.games.lastlight.resources.game_open_instruction_compact
import com.parlor.games.lastlight.resources.game_open_round
import com.parlor.games.lastlight.resources.game_player_fallback
import com.parlor.games.lastlight.resources.game_player_numbered
import com.parlor.games.lastlight.resources.game_players_turn
import com.parlor.games.lastlight.resources.game_previous_reveal
import com.parlor.games.lastlight.resources.game_rank_table
import com.parlor.games.lastlight.resources.game_round_label
import com.parlor.games.lastlight.resources.game_watching_table
import com.parlor.games.lastlight.resources.game_your_turn
import com.parlor.games.lastlight.ui.theme.LastLightColors
import com.parlor.games.lastlight.ui.theme.SectionLabel
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun playerName(view: GameView, playerId: PlayerId?): String {
    val seat = view.players.indexOfFirst { it.id == playerId }
    if (seat < 0) return stringResource(Res.string.game_player_fallback)
    val name = view.players[seat].displayName
    return if (view.players.count { it.displayName.equals(name, ignoreCase = true) } > 1) {
        stringResource(Res.string.game_player_numbered, name.asBidiArgument(), seat + 1)
    } else name
}

@Composable
internal fun PublicGameTable(
    view: GameView,
    largeText: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    primaryContent: (@Composable () -> Unit)? = null,
) {
    Column(modifier) {
        TurnHeading(view, Modifier.padding(horizontal = 20.dp), compact, largeText)
        Spacer(Modifier.height(if (compact) 4.dp else 16.dp))
        // Keep every hand above the play area on phones. At large text sizes, prioritize
        // the reveal/action controls before the individually scrollable full-name seats.
        if (primaryContent != null) {
            LatestClaim(view, largeText, Modifier.padding(horizontal = 20.dp), compact)
            Spacer(Modifier.height(24.dp))
            primaryContent()
            Spacer(Modifier.height(16.dp))
            PublicPlayerHands(view, largeText, compact, Modifier.padding(horizontal = 20.dp))
        } else {
            PublicPlayerHands(view, largeText, compact, Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(if (compact) 4.dp else 20.dp))
            LatestClaim(view, largeText, Modifier.padding(horizontal = 20.dp), compact)
        }
        ChallengeHelp(Modifier.padding(horizontal = 20.dp))
        view.roundOutcome?.takeIf { it.roundNumber < view.roundNumber }?.let { outcome ->
            var showHistory by rememberSaveable(outcome.roundNumber) { mutableStateOf(false) }
            TextButton(
                onClick = { showHistory = !showHistory },
                modifier = Modifier.padding(horizontal = 20.dp).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(
                        if (showHistory) Res.string.game_hide_previous_reveal else Res.string.game_previous_reveal,
                        outcome.roundNumber,
                    ),
                    color = LastLightColors.Muted,
                )
            }
            if (showHistory) {
                ChallengeResult(
                    view,
                    outcome,
                    largeText,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    announceVerdict = false,
                )
            }
        }
    }
}

/** Public rules only: safe to open while a hand is concealed or on another player's turn. */
@Composable
private fun ChallengeHelp(modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.heightIn(min = 48.dp).testTag("game-challenge-help"),
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp),
        ) {
            Text(
                text = stringResource(
                    if (expanded) Res.string.game_challenge_help_hide else Res.string.game_challenge_help,
                ),
                color = LastLightColors.Copper,
            )
        }
        if (expanded) {
            Text(
                text = stringResource(Res.string.game_challenge_help_body),
                style = MaterialTheme.typography.bodyMedium,
                color = LastLightColors.Paper,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun TurnHeading(view: GameView, modifier: Modifier, compact: Boolean, largeText: Boolean) {
    val ownTurn = view.viewerId != null && view.turnPlayerId == view.viewerId
    val turn = when {
        ownTurn -> stringResource(Res.string.game_your_turn)
        view.turnPlayerId != null -> stringResource(
            Res.string.game_players_turn,
            playerName(view, view.turnPlayerId).asBidiArgument(),
        )
        else -> stringResource(Res.string.game_watching_table)
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = turn,
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    color = if (ownTurn) LastLightColors.Citron else LastLightColors.Muted,
                    modifier = Modifier.weight(1f).background(LastLightColors.Surface, RoundedCornerShape(9.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (compact) SectionLabel(
                    stringResource(Res.string.game_round_label, view.roundNumber),
                    Modifier.background(LastLightColors.Surface, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 1.dp),
                )
            }
            Text(
                text = stringResource(Res.string.game_rank_table, rankName(view.tableRank)),
                style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                color = LastLightColors.Paper,
                modifier = Modifier.semantics { heading() },
            )
            if (!compact) SectionLabel(stringResource(Res.string.game_round_label, view.roundNumber))
        }
        view.players.firstOrNull { it.id == view.turnPlayerId }?.let { player ->
            if (view.latestClaim == null && !largeText) {
                Icon(ParlorIcons.Lantern, null, Modifier.size(28.dp), tint = LastLightColors.Citron)
            }
            FlameFuse(player.penaltyAttempts, player.eliminated, Modifier.size(width = 76.dp, height = 24.dp))
        }
    }
}

@Composable
private fun LatestClaim(
    view: GameView,
    largeText: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val claim = view.latestClaim
    val roomyArtwork = !compact || view.players.size <= 3
    Row(
        modifier = modifier.fillMaxWidth().testTag("game-latest-claim")
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF4A2828), Color(0xFF2D1A22))))
            .border(
                width = 1.dp,
                color = if (claim != null) LastLightColors.Citron.copy(alpha = 0.35f) else LastLightColors.Divider,
                shape = RoundedCornerShape(20.dp),
            )
            .padding(if (compact) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact || largeText) 12.dp else 18.dp),
    ) {
        if (!largeText) Box(contentAlignment = Alignment.Center) {
            ClaimPile(
                claim?.cardCount ?: 0,
                Modifier.size(width = if (roomyArtwork && !compact) 102.dp else 56.dp, height = if (!compact) 96.dp else 48.dp),
            )
            TableRankSeal(view.tableRank, Modifier.size(if (compact) 26.dp else 36.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (claim == null) {
                // At large text, keep the full opening instruction and first action
                // in view instead of spending that space on a decorative heading.
                if (roomyArtwork && !largeText) Text(
                    text = stringResource(Res.string.game_open_round),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color(0xFFFFF3E3),
                )
                Text(
                    stringResource(if (compact) Res.string.game_open_instruction_compact else Res.string.game_open_instruction),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFF2CEBB),
                )
            } else {
                Text(stringResource(Res.string.game_latest_claim), color = Color(0xFFFFBD87), style = MaterialTheme.typography.labelMedium)
                Text(
                    text = stringResource(
                        Res.string.game_claim_sentence,
                        playerName(view, claim.playerId).asBidiArgument(),
                        rankClaim(view.tableRank, claim.cardCount),
                    ),
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.headlineSmall,
                    color = Color(0xFFFFF3E3),
                )
                if (!compact) {
                    Text(
                        stringResource(Res.string.game_claim_facedown),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFF2CEBB),
                    )
                }
            }
        }
    }
}
