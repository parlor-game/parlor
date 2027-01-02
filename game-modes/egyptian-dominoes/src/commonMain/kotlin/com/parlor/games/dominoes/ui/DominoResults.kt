package com.parlor.games.dominoes.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorResultsHero
import com.parlor.designsystem.components.SectionDivider
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.results.PublicMatchSummary
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.dominoes.domain.DominoAction
import com.parlor.games.dominoes.domain.DominoPhase
import com.parlor.games.dominoes.domain.DominoScoring
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_award
import com.parlor.games.dominoes.resources.dom_blocked
import com.parlor.games.dominoes.resources.dom_match_result
import com.parlor.games.dominoes.resources.dom_next
import com.parlor.games.dominoes.resources.dom_party_exit
import com.parlor.games.dominoes.resources.dom_remaining
import com.parlor.games.dominoes.resources.dom_rematch
import com.parlor.games.dominoes.resources.dom_round_winner
import com.parlor.games.dominoes.resources.dom_score
import com.parlor.games.dominoes.resources.dom_shutout
import com.parlor.games.dominoes.resources.dom_tie
import com.parlor.games.dominoes.resources.dom_wait_host
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DominoResults(
    state: DominoState,
    host: Boolean,
    enabled: Boolean,
    onAction: (DominoAction) -> Unit,
    onLeave: () -> Unit = {},
    isPartyMatch: Boolean = false,
) {
    val result = checkNotNull(state.public.result)
    val match = state.phase == DominoPhase.MatchResult
    val showAwardArt = LocalDensity.current.fontScale < 1.5f
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.m),
    ) {
        if (match) {
            val winners = state.players.filter { it.id in state.public.matchWinners }
                .joinToString(" · ") { it.displayName.asBidiArgument() }
            val title = stringResource(Res.string.dom_match_result)
            ParlorResultsHero(
                title = if (showAwardArt) winners else title,
                subtitle = if (showAwardArt) title else winners,
                stats = listOf(stringResource(Res.string.dom_award, result.points)),
            )
        } else {
            ParlorCard(Modifier.fillMaxWidth(), hero = true) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.s),
                ) {
                    DominoTitle(
                        result.winner?.let { stringResource(Res.string.dom_round_winner, dominoSideName(state, it)) }
                            ?: stringResource(Res.string.dom_tie),
                    )
                    val award = stringResource(Res.string.dom_award, result.points)
                    if (showAwardArt) {
                        DominoAwardSeal(award, state.public.token)
                    } else {
                        Text(award, color = colors.accentEmber, style = ParlorTheme.typography.headingMedium)
                    }
                }
            }
        }
        if (result.blocked) DominoBody(stringResource(Res.string.dom_blocked))
        if (match && DominoScoring.isShutout(state.public.settings, state.public.scores)) {
            DominoBody(stringResource(Res.string.dom_shutout))
        }
        when {
            match && isPartyMatch -> DominoButton(stringResource(Res.string.dom_party_exit), enabled, onClick = onLeave)
            host -> DominoButton(stringResource(if (match) Res.string.dom_rematch else Res.string.dom_next), enabled) {
                onAction(if (match) DominoAction.Rematch(state.public.token) else DominoAction.NextRound(state.public.token))
            }
            else -> DominoBody(stringResource(Res.string.dom_wait_host))
        }

        val rankedSides = remember(state.players, state.public.settings, state.public.scores) {
            DominoScoring.sides(state.players, state.public.settings).entries.sortedByDescending {
                state.public.scores.getValue(it.key)
            }
        }
        val leaderWash = remember(colors.accentEmber, colors.transparent) {
            Brush.horizontalGradient(listOf(colors.accentEmber.copy(alpha = 0.12f), colors.transparent))
        }
        ParlorCard(Modifier.fillMaxWidth(), contentPadding = 0.dp) {
            Column(Modifier.fillMaxWidth()) {
                rankedSides.forEachIndexed { index, (side, members) ->
                    val score = state.public.scores.getValue(side)
                    val rank = rankedSides.indexOfFirst { state.public.scores.getValue(it.key) == score } + 1
                    val leader = rank == 1
                    val sideAccent = if (leader) colors.accentEmber else dominoSideColor(DominoScoring.teamNumber(state, side))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (leader) Modifier.background(leaderWash) else Modifier)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(if (leader) colors.accentEmber else colors.surfaceHigher)
                                        .border(
                                            1.dp,
                                            if (leader) colors.accentEmber else colors.borderSubtle,
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "$rank",
                                        style = ParlorTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (leader) colors.textOnAccent else colors.textSecondary,
                                    )
                                }
                                Text(
                                    text = dominoSideName(state, side),
                                    color = colors.textPrimary,
                                    style = ParlorTheme.typography.headingMedium,
                                )
                            }
                            Text(
                                text = stringResource(Res.string.dom_score, score),
                                color = if (leader) colors.accentEmber else colors.textSecondary,
                                style = ParlorTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            )
                        }

                        val barShape = RoundedCornerShape(ParlorTheme.radii.pill)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(barShape)
                                .background(colors.surfaceInset),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth((score.toFloat() / state.public.settings.target).coerceIn(0f, 1f))
                                    .height(4.dp)
                                    .clip(barShape)
                                    .background(if (leader) colors.accentEmber else sideAccent.copy(alpha = 0.65f)),
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            members.forEach { id ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(sideAccent.copy(alpha = if (leader) 0.9f else 0.55f)),
                                    )
                                    Text(
                                        text = stringResource(
                                            Res.string.dom_remaining,
                                            state.name(id),
                                            result.remainingPips.getValue(id),
                                        ),
                                        color = colors.textSecondary,
                                        style = ParlorTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                    if (index < rankedSides.lastIndex) {
                        SectionDivider()
                    }
                }
            }
        }
    }
    PublicMatchSummary(state.completedMatchOutcome())
}

@Composable
private fun DominoAwardSeal(award: String, token: Long) {
    val appear = remember(token) { Animatable(0f) }
    val reducedMotion = ParlorTheme.reducedMotion
    val accent = ParlorTheme.colors.accentEmber
    LaunchedEffect(appear, reducedMotion) { appear.animateTo(1f, tween(if (reducedMotion) 0 else 700)) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Spacer(
            Modifier
                .size(92.dp)
                .clearAndSetSemantics {}
                .drawWithCache {
                    val radius = size.minDimension * 0.36f
                    val ringStroke = Stroke(1.dp.toPx())
                    val rayWidth = 2.dp.toPx()
                    val rayLength = 5.dp.toPx()
                    val ringColor = accent.copy(alpha = 0.25f)
                    onDrawBehind {
                        val progress = appear.value
                        drawCircle(ringColor, radius, style = ringStroke)
                        val rayColor = accent.copy(alpha = progress)
                        val r = radius * (1f + 0.2f * progress)
                        repeat(16) { index ->
                            rotate(index * 22.5f) {
                                drawLine(
                                    rayColor,
                                    center + Offset(0f, r),
                                    center + Offset(0f, r + rayLength),
                                    rayWidth,
                                )
                            }
                        }
                    }
                },
        )
        Text(
            text = award,
            color = accent,
            style = ParlorTheme.typography.headingMedium,
            textAlign = TextAlign.Center,
        )
    }
}
