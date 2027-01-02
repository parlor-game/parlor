// Adapted from PartyDeck Standard, commit df649e6c896203bdf93130f6497e229757d5da30.
package com.parlor.games.lastlight.ui.game

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.ParlorResultsHero
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.results.PublicMatchSummary
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.isLight
import com.parlor.games.lastlight.domain.model.CardRank
import com.parlor.games.lastlight.domain.model.GameView
import com.parlor.games.lastlight.domain.model.RoundOutcome
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.game_bluff_detail
import com.parlor.games.lastlight.resources.game_bluff_title
import com.parlor.games.lastlight.resources.game_card_matches
import com.parlor.games.lastlight.resources.game_card_mismatch
import com.parlor.games.lastlight.resources.game_challenged_sentence
import com.parlor.games.lastlight.resources.game_claimed_sentence
import com.parlor.games.lastlight.resources.game_dealing
import com.parlor.games.lastlight.resources.game_final_reveal
import com.parlor.games.lastlight.resources.game_fuse_burnout
import com.parlor.games.lastlight.resources.game_fuse_label
import com.parlor.games.lastlight.resources.game_fuse_out
import com.parlor.games.lastlight.resources.game_fuse_out_detail
import com.parlor.games.lastlight.resources.game_fuse_safe
import com.parlor.games.lastlight.resources.game_fuse_safe_test
import com.parlor.games.lastlight.resources.game_fuse_tests
import com.parlor.games.lastlight.resources.game_hide_final_reveal
import com.parlor.games.lastlight.resources.game_next_round
import com.parlor.games.lastlight.resources.game_rank_table
import com.parlor.games.lastlight.resources.game_result_out_summary
import com.parlor.games.lastlight.resources.game_result_safe_summary
import com.parlor.games.lastlight.resources.game_result_unavailable
import com.parlor.games.lastlight.resources.game_return_lobby
import com.parlor.games.lastlight.resources.game_return_party
import com.parlor.games.lastlight.resources.game_returning
import com.parlor.games.lastlight.resources.game_revealed_card_description
import com.parlor.games.lastlight.resources.game_revealed_cards
import com.parlor.games.lastlight.resources.game_round_label
import com.parlor.games.lastlight.resources.game_truth_detail
import com.parlor.games.lastlight.resources.game_truth_title
import com.parlor.games.lastlight.resources.game_waiting_host
import com.parlor.games.lastlight.resources.game_wild_match_detail
import com.parlor.games.lastlight.resources.game_winner_badge
import com.parlor.games.lastlight.resources.game_winner_eyebrow
import com.parlor.games.lastlight.resources.game_winner_name
import com.parlor.games.lastlight.resources.game_winner_support
import com.parlor.games.lastlight.resources.game_you_won
import com.parlor.games.lastlight.resources.local_seats
import com.parlor.games.lastlight.ui.PendingAction
import com.parlor.games.lastlight.ui.theme.DeckButton
import com.parlor.games.lastlight.ui.theme.LastLightColors
import com.parlor.games.lastlight.ui.theme.LocalReduceMotion
import com.parlor.games.lastlight.ui.theme.SectionLabel
import kotlin.math.cos
import kotlin.math.sin
import org.jetbrains.compose.resources.stringResource

private val VerdictBannerShape = RoundedCornerShape(20.dp)
private val SummaryCardShape = RoundedCornerShape(14.dp)
private val RevealedCardShadowShape = RoundedCornerShape(8.dp)
private val FuseCardShape = RoundedCornerShape(16.dp)
private val PillBadgeShape = RoundedCornerShape(999.dp)
private val WaitingPillShape = RoundedCornerShape(24.dp)

@Composable
internal fun RoundResultScreen(
    view: GameView,
    isHost: Boolean,
    canSendAction: Boolean,
    canAdvanceRound: Boolean,
    pendingAction: PendingAction?,
    largeText: Boolean,
    onNextRound: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp).testTag("game-round-result"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val outcome = view.roundOutcome
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (outcome != null) {
                ChallengeResult(view, outcome, largeText)
            } else {
                Text(stringResource(Res.string.game_result_unavailable), style = MaterialTheme.typography.headlineSmall)
            }
        }
        if (isHost) {
            DeckButton(
                text = stringResource(
                    if (pendingAction == PendingAction.NEXT_ROUND) Res.string.game_dealing
                    else Res.string.game_next_round,
                ),
                onClick = onNextRound,
                enabled = canAdvanceRound && canSendAction && outcome != null,
                modifier = Modifier.fillMaxWidth().testTag("game-next-round"),
            )
        } else {
            WaitingForHost()
        }
    }
}

@Composable
internal fun ChallengeResult(
    view: GameView,
    outcome: RoundOutcome,
    largeText: Boolean,
    modifier: Modifier = Modifier,
    announceVerdict: Boolean = true,
) {
    val claimant = playerName(view, outcome.claimantId).asBidiArgument()
    val challenger = playerName(view, outcome.challengerId).asBidiArgument()
    val penalized = playerName(view, outcome.penalizedPlayerId).asBidiArgument()
    val verdict = stringResource(if (outcome.truthful) Res.string.game_truth_title else Res.string.game_bluff_title)
    val accent = if (outcome.truthful) LastLightColors.Safe else LastLightColors.Copper
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (largeText) 14.dp else 6.dp)) {
        Column(
            Modifier.fillMaxWidth().background(accent.copy(alpha = .10f), VerdictBannerShape).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SectionLabel(stringResource(Res.string.game_round_label, outcome.roundNumber))
            Text(
                verdict,
                // Keep long translated words intact without clamping the user's font scale.
                style = if (largeText) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                color = accent,
                modifier = Modifier.semantics {
                    heading()
                    if (announceVerdict) liveRegion = LiveRegionMode.Polite
                },
            )
            Text(
                text = stringResource(
                    if (outcome.burnedOut) Res.string.game_result_out_summary else Res.string.game_result_safe_summary,
                    penalized,
                    outcome.penaltyAttempt,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = LastLightColors.Paper,
            )
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!largeText) TableRankSeal(outcome.tableRank, Modifier.size(28.dp))
                if (largeText) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SectionLabel(stringResource(Res.string.game_revealed_cards))
                        Text(
                            stringResource(Res.string.game_rank_table, rankName(outcome.tableRank)),
                            style = MaterialTheme.typography.titleSmall,
                            color = LastLightColors.Paper,
                        )
                    }
                } else {
                    SectionLabel(stringResource(Res.string.game_revealed_cards))
                    Text("·", style = MaterialTheme.typography.labelSmall, color = LastLightColors.Muted)
                    Text(
                        stringResource(Res.string.game_rank_table, rankName(outcome.tableRank)),
                        style = MaterialTheme.typography.labelMedium,
                        color = LastLightColors.Paper,
                    )
                }
            }
            RevealedCards(outcome, largeText)
            val summaryBg = if (ParlorTheme.colors.isLight) ParlorTheme.colors.surfaceElevated else Color(0xFF30203E)
            val summaryBorder = if (ParlorTheme.colors.isLight) ParlorTheme.colors.borderElevated else Color(0x38FFA289)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(summaryBg, SummaryCardShape)
                    .border(1.dp, summaryBorder, SummaryCardShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    stringResource(Res.string.game_challenged_sentence, challenger, claimant),
                    style = MaterialTheme.typography.bodySmall,
                    color = LastLightColors.Paper,
                )
                Text(
                    stringResource(Res.string.game_claimed_sentence, claimant, rankClaim(outcome.tableRank, outcome.revealedCards.size)),
                    style = MaterialTheme.typography.labelSmall,
                    color = LastLightColors.Muted,
                )
                Text(
                    stringResource(if (outcome.truthful) Res.string.game_truth_detail else Res.string.game_bluff_detail, penalized),
                    style = MaterialTheme.typography.bodySmall,
                    color = LastLightColors.Paper,
                )
            }
        }
        FuseResult(outcome, penalized, largeText)
    }
}

@Composable
private fun RevealedCards(outcome: RoundOutcome, largeText: Boolean) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (largeText) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                outcome.revealedCards.forEach { card ->
                    key(card.id) {
                        val matches = card.rank == outcome.tableRank || card.rank == CardRank.WILD
                        val status = revealStatus(card.rank, matches)
                        val description = stringResource(Res.string.game_revealed_card_description, rankName(card.rank), status)
                        Surface(
                            shape = SummaryCardShape,
                            color = LastLightColors.CardPaper,
                            contentColor = LastLightColors.CardInk,
                            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                RankSymbol(card.rank, Modifier.size(42.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(rankName(card.rank), style = MaterialTheme.typography.titleSmall)
                                    Text(status, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cardCount = outcome.revealedCards.size.coerceAtLeast(1)
                val cardWidth = minOf(66.dp, (maxWidth - 12.dp * (cardCount - 1)) / cardCount)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    outcome.revealedCards.forEachIndexed { index, card ->
                        key(card.id) {
                            val matches = card.rank == outcome.tableRank || card.rank == CardRank.WILD
                            val status = revealStatus(card.rank, matches)
                            val description = stringResource(Res.string.game_revealed_card_description, rankName(card.rank), status)
                            Column(
                                modifier = Modifier.width(cardWidth).clearAndSetSemantics { contentDescription = description },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CardFace(
                                    card.rank,
                                    Modifier.size(width = cardWidth, height = cardWidth * 1.44f)
                                        .rotate((index - (cardCount - 1) / 2f) * 7f * direction)
                                        .shadow(4.dp, RevealedCardShadowShape),
                                )
                                Text(
                                    status,
                                    modifier = Modifier.background(
                                        (if (matches) LastLightColors.Safe else LastLightColors.Copper).copy(alpha = .14f),
                                        RevealedCardShadowShape,
                                    ).padding(horizontal = 6.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (matches) LastLightColors.Safe else LastLightColors.Copper,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun revealStatus(rank: CardRank, matches: Boolean): String = stringResource(
    when {
        rank == CardRank.WILD -> Res.string.game_wild_match_detail
        matches -> Res.string.game_card_matches
        else -> Res.string.game_card_mismatch
    },
)

@Composable
private fun FuseResult(outcome: RoundOutcome, penalized: String, largeText: Boolean) {
    val accent = if (outcome.burnedOut) LastLightColors.Copper else LastLightColors.Safe
    val fuseBg = if (ParlorTheme.colors.isLight) ParlorTheme.colors.surfaceElevated else Color(0xFF2D1D3E)
    val fuseBorder = accent.copy(alpha = if (ParlorTheme.colors.isLight) 0.45f else 0.36f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(fuseBg, FuseCardShape)
            .border(1.dp, fuseBorder, FuseCardShape)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("game-fuse-result"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(stringResource(Res.string.game_fuse_label), color = accent)
            Text(
                text = stringResource(if (outcome.burnedOut) Res.string.game_fuse_burnout else Res.string.game_fuse_safe_test),
                modifier = Modifier
                    .background(accent.copy(alpha = 0.14f), PillBadgeShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )
        }
        val result: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = stringResource(
                        if (outcome.burnedOut) Res.string.game_fuse_out else Res.string.game_fuse_safe,
                        penalized,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = LastLightColors.Paper,
                )
                Text(
                    text = stringResource(Res.string.game_fuse_tests, outcome.penaltyAttempt),
                    style = MaterialTheme.typography.bodySmall,
                    color = LastLightColors.Paper,
                )
                if (outcome.burnedOut) {
                    Text(
                        stringResource(Res.string.game_fuse_out_detail),
                        style = MaterialTheme.typography.labelSmall,
                        color = LastLightColors.Muted,
                    )
                }
            }
        }
        if (largeText) {
            FuseCylinder(outcome.penaltyAttempt, outcome.burnedOut, Modifier.size(72.dp).align(Alignment.CenterHorizontally))
            result()
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FuseCylinder(outcome.penaltyAttempt, outcome.burnedOut, Modifier.size(56.dp))
                Box(Modifier.weight(1f)) { result() }
            }
        }
        FuseLegend(compact = !largeText)
        FuseExplanation(compact = !largeText)
    }
}

@Composable
internal fun MatchResultScreen(
    view: GameView,
    isHost: Boolean,
    canSendAction: Boolean,
    canReturnToLobby: Boolean,
    pendingAction: PendingAction?,
    largeText: Boolean,
    onReturnToLobby: () -> Unit,
    isPartyMatch: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var showReveal by rememberSaveable(view.winnerId, view.roundNumber) { mutableStateOf(false) }
    val continuation: @Composable () -> Unit = {
        if (isHost) {
            val returnLabel = when {
                pendingAction == PendingAction.RETURN_TO_LOBBY -> Res.string.game_returning
                isPartyMatch -> Res.string.game_return_party
                else -> Res.string.game_return_lobby
            }
            DeckButton(
                text = stringResource(returnLabel),
                onClick = onReturnToLobby,
                enabled = canReturnToLobby && canSendAction,
                modifier = Modifier.fillMaxWidth().testTag("game-rematch"),
            )
        } else {
            WaitingForHost()
        }
        ParlorSettingSection(stringResource(Res.string.local_seats)) {
            val winnerBadge = stringResource(Res.string.game_winner_badge)
            view.players.forEach { player ->
                key(player.id) {
                    Row(
                        modifier = Modifier.semantics(mergeDescendants = true) { },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PlayerAvatar(player.displayName, Modifier.size(36.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                playerName(view, player.id),
                                color = ParlorTheme.colors.textPrimary,
                                style = ParlorTheme.typography.labelLarge,
                            )
                            Text(
                                stringResource(Res.string.game_fuse_tests, player.penaltyAttempts),
                                color = ParlorTheme.colors.textSecondary,
                                style = ParlorTheme.typography.bodySmall,
                            )
                        }
                        if (player.id == view.winnerId) {
                            Icon(
                                ParlorIcons.Lantern,
                                contentDescription = winnerBadge,
                                tint = ParlorTheme.colors.accentEmber,
                            )
                        }
                    }
                }
            }
        }
        PublicMatchSummary(view.completedMatchOutcome())
        view.roundOutcome?.let { outcome ->
            DeckButton(
                text = stringResource(if (showReveal) Res.string.game_hide_final_reveal else Res.string.game_final_reveal),
                onClick = { showReveal = !showReveal },
                modifier = Modifier.fillMaxWidth().testTag("game-final-reveal"),
                secondary = true,
            )
            if (showReveal) ChallengeResult(view, outcome, largeText, Modifier.fillMaxWidth(), announceVerdict = false)
        }
    }
    BoxWithConstraints(
        modifier = modifier.fillMaxSize().testTag("game-winner"),
        contentAlignment = Alignment.TopCenter,
    ) {
        val shortLandscape = maxWidth >= 680.dp && maxHeight < 480.dp && !largeText
        if (shortLandscape) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TablePanel(modifier = Modifier.width(188.dp), accent = LastLightColors.Citron.copy(alpha = 0.4f)) {
                    SectionLabel(stringResource(Res.string.game_winner_eyebrow), color = LastLightColors.Citron)
                    WinnerEmblem(view.winnerId, diameter = 132.dp)
                }
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WinnerSummary(view, largeText = false, shortLandscape = true)
                    continuation()
                }
            }
        } else {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = if (largeText) 16.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (largeText) 16.dp else 20.dp),
            ) {
                ParlorResultsHero(
                    title = stringResource(Res.string.game_winner_name, playerName(view, view.winnerId).asBidiArgument()),
                    subtitle = stringResource(
                        if (view.winnerId == view.viewerId) Res.string.game_you_won else Res.string.game_winner_support,
                    ),
                    eyebrow = stringResource(Res.string.game_winner_eyebrow),
                    stats = listOf(stringResource(Res.string.game_round_label, view.roundNumber)),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                continuation()
            }
        }
    }
}

@Composable
private fun WinnerSummary(view: GameView, largeText: Boolean, shortLandscape: Boolean) {
    val textAlign = if (shortLandscape) TextAlign.Start else TextAlign.Center
    Column(
        horizontalAlignment = if (shortLandscape) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (shortLandscape) 8.dp else 12.dp),
    ) {
        Text(
            stringResource(Res.string.game_winner_name, playerName(view, view.winnerId).asBidiArgument()),
            // Use a readable base style while preserving the user's complete system font scale.
            style = if (largeText) MaterialTheme.typography.titleLarge else MaterialTheme.typography.displaySmall,
            color = LastLightColors.Paper,
            textAlign = textAlign,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        )
        if (!largeText) {
            Text(
                stringResource(
                    if (view.winnerId == view.viewerId) Res.string.game_you_won else Res.string.game_winner_support,
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = LastLightColors.Muted,
                textAlign = textAlign,
            )
        }
        SectionLabel(stringResource(Res.string.game_round_label, view.roundNumber))
    }
}

@Composable
private fun WaitingForHost() {
    Surface(
        color = LastLightColors.Surface.copy(alpha = 0.7f),
        shape = WaitingPillShape,
        border = BorderStroke(1.dp, LastLightColors.Divider),
    ) {
        Text(
            stringResource(Res.string.game_waiting_host),
            style = MaterialTheme.typography.bodyMedium,
            color = LastLightColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
    }
}

@Composable
private fun WinnerEmblem(winnerId: String?, diameter: Dp = 152.dp) {
    val reduceMotion = LocalReduceMotion.current
    var entered by remember(winnerId) { mutableStateOf(false) }
    LaunchedEffect(winnerId) { entered = true }
    val entrance by animateFloatAsState(
        targetValue = if (entered || reduceMotion) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 240),
        label = "winner-ornament",
    )
    val citron = LastLightColors.Citron
    val copper = LastLightColors.Copper
    val onAccent = LastLightColors.OnAccent
    Box(
        modifier = Modifier.size(diameter).clearAndSetSemantics { }
            .graphicsLayer { alpha = if (reduceMotion) 1f else 0.7f + entrance * 0.3f },
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val ringColor = citron.copy(alpha = 0.35f)
                    val ringRadius = size.minDimension * 0.4f
                    val ringStroke = Stroke(1.dp.toPx())
                    val spokeStroke = 2.dp.toPx()
                    val inner = size.minDimension * 0.43f
                    val outer = size.minDimension * 0.48f
                    val starts = Array(12) { index ->
                        val angle = index * kotlin.math.PI / 6
                        center + Offset((cos(angle) * inner).toFloat(), (sin(angle) * inner).toFloat())
                    }
                    val ends = Array(12) { index ->
                        val angle = index * kotlin.math.PI / 6
                        center + Offset((cos(angle) * outer).toFloat(), (sin(angle) * outer).toFloat())
                    }
                    onDrawBehind {
                        drawCircle(ringColor, ringRadius, style = ringStroke)
                        for (index in 0 until 12) {
                            drawLine(
                                color = if (index % 3 == 0) copper else citron,
                                start = starts[index],
                                end = ends[index],
                                strokeWidth = spokeStroke,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                },
        )
        Box(
            Modifier.size(diameter * (112f / 152f)).background(citron, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            RankSymbol(CardRank.CROWN, Modifier.size(diameter * 0.5f), tint = onAccent)
        }
    }
}
