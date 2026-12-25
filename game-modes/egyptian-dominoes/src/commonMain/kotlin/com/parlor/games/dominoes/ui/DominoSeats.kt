package com.parlor.games.dominoes.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.dominoes.domain.DominoScoring
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_score
import com.parlor.games.dominoes.resources.dom_seat
import com.parlor.games.dominoes.resources.dom_stock
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DominoOpponents(state: DominoState, self: PlayerId, motion: DominoMotion) {
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    val cardShape = RoundedCornerShape(ParlorTheme.radii.card)
    // Weighted FlowRow items wrap using their intrinsic word width before sharing each line.
    // A fixed three-way Row can split even ordinary names at the user's enlarged font size.
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        state.players.filter { it.id != self }.forEach { player ->
            val count = state.public.handCounts.getValue(player.id)
            val selected = state.public.turn == player.id
            val team = DominoScoring.teamNumber(state, player.id)
            val sideColor = dominoSideColor(team)
            val containerColor by animateColorAsState(
                targetValue = if (selected) colors.surfaceHero else colors.surfaceElevated,
                animationSpec = tween(if (ParlorTheme.reducedMotion) 0 else 250),
            )
            val borderColor = when {
                selected -> colors.accentEmber
                team != null -> sideColor.copy(alpha = 0.55f)
                else -> colors.borderSubtle
            }
            val label = stringResource(
                Res.string.dom_seat,
                player.displayName.asBidiArgument(),
                count,
                DominoScoring.scoreFor(state, player.id),
            ) + if (team == null) "" else " · " + dominoSideName(state, player.id)

            Column(
                Modifier
                    .weight(1f)
                    .clip(cardShape)
                    .background(containerColor)
                    .border(if (selected) ParlorTheme.borders.strong else ParlorTheme.borders.hairline, borderColor, cardShape)
                    .padding(horizontal = 4.dp, vertical = 12.dp)
                    .semantics(mergeDescendants = true) { contentDescription = label }
                    .onGloballyPositioned {
                        motion.seats[player.id] = DominoFlightPose(
                            it.localToRoot(Offset(it.size.width / 2f, it.size.height * .3f)),
                            it.size.height * .3f,
                            90f,
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DominoBackFan(count)
                Text(
                    text = player.displayName,
                    color = if (selected) colors.accentEmber else colors.textPrimary,
                    style = ParlorTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                if (team != null) {
                    Text(
                        text = dominoSideName(state, player.id),
                        color = sideColor,
                        style = ParlorTheme.typography.bodySmall,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                Text(
                    text = stringResource(Res.string.dom_score, DominoScoring.scoreFor(state, player.id)),
                    color = colors.textSecondary,
                    style = ParlorTheme.typography.bodySmall,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun DominoBackFan(count: Int) {
    val step = (52f / (count - 1).coerceAtLeast(1)).coerceAtMost(7f)
    Box(
        Modifier
            .width((18 + step * (count - 1).coerceAtLeast(0)).dp)
            .height(46.dp)
            .clearAndSetSemantics {},
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        repeat(count) { index ->
            DominoTileFace(
                left = 0,
                right = 0,
                modifier = Modifier
                    .size(18.dp, 36.dp)
                    .graphicsLayer {
                        translationX = (index * step).dp.toPx()
                        translationY = (kotlin.math.abs(index - (count - 1) / 2f) * .4f).dp.toPx()
                        rotationZ = (index - (count - 1) / 2f) * 1.3f
                    },
                covered = true,
                vertical = true,
            )
        }
    }
}

@Composable
internal fun DominoFeltSeat(
    state: DominoState,
    playerId: PlayerId,
    motion: DominoMotion,
    modifier: Modifier = Modifier,
) {
    val player = state.players.first { it.id == playerId }
    val count = state.public.handCounts.getValue(player.id)
    val selected = state.public.turn == player.id
    val team = DominoScoring.teamNumber(state, player.id)
    val pillShape = RoundedCornerShape(16.dp)
    val teamBadgeColor = if (team == 2) Color(0xFF6BE0B8) else Color(0xFFF3D58D)
    val label = stringResource(
        Res.string.dom_seat,
        player.displayName.asBidiArgument(),
        count,
        DominoScoring.scoreFor(state, player.id),
    ) + if (team == null) "" else " · " + dominoSideName(state, player.id)

    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) { contentDescription = label }
            .onGloballyPositioned {
                motion.seats[player.id] = DominoFlightPose(
                    it.localToRoot(Offset(it.size.width / 2f, it.size.height * .35f)),
                    it.size.height * .32f,
                    90f,
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DominoCompactBackFan(count)
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(if (selected) Color(0xE6183028) else Color(0xB8061B15))
                .border(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) Color(0xFFF3D58D) else teamBadgeColor.copy(alpha = 0.45f),
                    shape = pillShape,
                )
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (team != null) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(teamBadgeColor))
            }
            Text(
                text = player.displayName,
                color = if (selected) Color(0xFFF3D58D) else Color(0xFFF6F2E7),
                style = ParlorTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics {},
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x44FFFFFF))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = count.toString(),
                    color = Color(0xFFF6F2E7),
                    style = ParlorTheme.typography.labelSmall,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun DominoCompactBackFan(count: Int) {
    val shown = count.coerceAtMost(7)
    val step = (36f / (shown - 1).coerceAtLeast(1)).coerceAtMost(6f)
    Box(
        Modifier
            .width((14 + step * (shown - 1).coerceAtLeast(0)).dp)
            .height(30.dp)
            .clearAndSetSemantics {},
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        repeat(shown) { index ->
            DominoTileFace(
                left = 0,
                right = 0,
                modifier = Modifier
                    .size(14.dp, 26.dp)
                    .graphicsLayer {
                        translationX = (index * step).dp.toPx()
                        translationY = (kotlin.math.abs(index - (shown - 1) / 2f) * .35f).dp.toPx()
                        rotationZ = (index - (shown - 1) / 2f) * 1.6f
                    },
                covered = true,
                vertical = true,
            )
        }
    }
}

@Composable
internal fun DominoStock(count: Int, motion: DominoMotion, onFelt: Boolean = false) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(if (onFelt) ParlorTheme.radii.pill else ParlorTheme.radii.card)
    Row(
        Modifier
            .then(if (onFelt) Modifier else Modifier.fillMaxWidth())
            .clip(shape)
            .background(if (onFelt) Color(0xB8061B15) else colors.surfaceElevated)
            .border(ParlorTheme.borders.hairline, if (onFelt) Color(0x55D9B76E) else colors.borderSubtle, shape)
            .padding(horizontal = if (onFelt) 12.dp else ParlorTheme.spacing.m, vertical = ParlorTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(if (onFelt) 44.dp else 62.dp, if (onFelt) 28.dp else 40.dp)
                .onGloballyPositioned {
                    motion.stock = DominoFlightPose(
                        it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)),
                        it.size.width * .8f,
                        0f,
                    )
                }
                .clearAndSetSemantics {},
            contentAlignment = AbsoluteAlignment.TopLeft,
        ) {
            if (count > 0) {
                repeat(count.coerceAtMost(3)) { index ->
                    DominoTileFace(
                        left = 0,
                        right = 0,
                        modifier = Modifier
                            .size(if (onFelt) 34.dp else 48.dp, if (onFelt) 18.dp else 24.dp)
                            .graphicsLayer {
                                translationX = (index * 3).dp.toPx()
                                translationY = (index * 2).dp.toPx()
                                rotationZ = index * 4f
                            },
                        covered = true,
                    )
                }
            }
        }
        if (onFelt) {
            Text(
                text = stringResource(Res.string.dom_stock, count),
                color = Color(0xFFF6F2E7),
                style = ParlorTheme.typography.labelMedium,
            )
        } else {
            DominoBody(stringResource(Res.string.dom_stock, count))
        }
    }
}
