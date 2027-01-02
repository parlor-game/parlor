package com.parlor.games.dominoes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.TablePill
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.dominoes.domain.DominoCompetition
import com.parlor.games.dominoes.domain.DominoScoring
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_player_tiles_count
import com.parlor.games.dominoes.resources.dom_score
import com.parlor.games.dominoes.resources.dom_team_name
import com.parlor.games.dominoes.resources.dom_team_summary
import com.parlor.games.dominoes.resources.dom_tiles_count
import com.parlor.games.dominoes.resources.dom_your_team
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun dominoSideColor(team: Int?): Color =
    if (team == 2) ParlorTheme.colors.semanticSuccess else ParlorTheme.colors.accentEmber

@Composable
internal fun dominoSideName(state: DominoState, player: PlayerId): String =
    DominoScoring.teamNumber(state, player)?.let { stringResource(Res.string.dom_team_name, it) } ?: state.name(player)

@Composable
internal fun DominoTeams(state: DominoState, self: PlayerId) {
    val teams = state.public.settings.competition == DominoCompetition.Teams
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    val shape = RoundedCornerShape(ParlorTheme.radii.card)
    val sides = remember(state.players, state.public.settings) {
        DominoScoring.sides(state.players, state.public.settings).entries.toList()
    }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        AdaptiveCardGrid(sides) { (side, members) ->
            val teamColor = dominoSideColor(DominoScoring.teamNumber(state, side))
            val isMyTeam = self in members
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (isMyTeam) colors.surfaceHero else colors.surfaceElevated)
                    .border(ParlorTheme.borders.hairline, teamColor.copy(alpha = if (isMyTeam) 0.65f else 0.35f), shape)
                    .padding(spacing.s),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                val title = if (!teams) state.name(side) else stringResource(
                    Res.string.dom_team_summary,
                    dominoSideName(state, side),
                    state.public.scores.getValue(side),
                )
                val label = if (teams && isMyTeam) stringResource(Res.string.dom_your_team, title) else title
                if (teams && LocalDensity.current.fontScale < 1.5f) {
                    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                        Text(dominoSideName(state, side), Modifier.weight(1f), color = teamColor, style = ParlorTheme.typography.labelLarge)
                        Text(state.public.scores.getValue(side).toString(), color = colors.textPrimary,
                            style = ParlorTheme.typography.headingMedium)
                    }
                } else {
                    Text(label, color = teamColor, style = ParlorTheme.typography.labelLarge)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    if (!teams) DominoBody(stringResource(Res.string.dom_score, state.public.scores.getValue(side)))
                    members.forEach { id ->
                        val count = state.public.handCounts.getValue(id)
                        val name = if (teams) state.name(id) else ""
                        val accessibleCount = if (teams) {
                            pluralStringResource(Res.plurals.dom_player_tiles_count, count, name, count)
                        } else {
                            pluralStringResource(Res.plurals.dom_tiles_count, count, count)
                        }
                        TablePill(
                            text = if (teams) "$name ▥ $count" else "▥ $count",
                            background = colors.surfaceInset,
                            ink = colors.textPrimary,
                            modifier = Modifier.clearAndSetSemantics { contentDescription = accessibleCount },
                        )
                    }
                }
            }
        }
    }
}
