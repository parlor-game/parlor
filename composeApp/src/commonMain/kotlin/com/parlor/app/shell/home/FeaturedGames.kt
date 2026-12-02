package com.parlor.app.shell.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.featured_next
import com.parlor.app.resources.featured_play
import com.parlor.app.resources.featured_previous
import com.parlor.app.resources.featured_select
import com.parlor.app.resources.featured_top
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.app.shell.game.GameShellBinding
import com.parlor.core.ids.GameId
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.isLight
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FeaturedGames(games: List<GameShellBinding>, onPlay: (GameId) -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(games.lastIndex / 2) }
    val index = selected.coerceIn(0, games.lastIndex)
    val activeGame = games[index]
    val presentation = activeGame.catalogPresentation()
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(22.dp)

    Column(
        modifier = Modifier.fillMaxWidth().clip(shape).background(colors.surfaceElevated)
            .border(ParlorTheme.borders.hairline, colors.borderSubtle, shape),
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
    ) {
        val supportedPlayers = activeGame.multiplayerContract?.supportedPlayerCounts
            ?: activeGame.definition.supportedPlayerCounts
        val play = stringResource(Res.string.featured_play, presentation.title)
        FeaturedCover(presentation, supportedPlayers, play) { onPlay(activeGame.definition.id) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { selected = (index + games.size - 1) % games.size }) {
                Icon(ParlorIcons.Back, stringResource(Res.string.featured_previous), tint = colors.textSecondary)
            }
            Row(
                modifier = Modifier.weight(1f).selectableGroup().horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                games.forEachIndexed { position, game ->
                    val option = game.catalogPresentation()
                    val label = stringResource(Res.string.featured_select, option.title)
                    val active = position == index
                    val tile = RoundedCornerShape(ParlorTheme.radii.subtle)
                    Box(
                        modifier = Modifier.size(width = 48.dp, height = 48.dp).clip(tile)
                            .selectable(selected = active, role = Role.Tab) { selected = position }
                            .semantics { contentDescription = label },
                    ) {
                        CatalogCover(option.artwork, Modifier.fillMaxSize())
                        Box(
                            Modifier.fillMaxSize().border(
                                width = if (active) 2.dp else 1.dp,
                                color = if (active) colors.accentEmberGlow else colors.borderElevated,
                                shape = tile,
                            ),
                        )
                    }
                }
            }
            IconButton(onClick = { selected = (index + 1) % games.size }) {
                Icon(ParlorIcons.ChevronNext, stringResource(Res.string.featured_next), Modifier.size(18.dp), colors.textSecondary)
            }
        }
    }
}

@Composable
private fun FeaturedCover(presentation: GameCatalogPresentation, players: IntRange, play: String, onPlay: () -> Unit) {
    val colors = ParlorTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onPlay)
            .background(if (colors.isLight) presentation.artwork.pigment else colors.surfaceElevated),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(ParlorTheme.spacing.m)) {
            LibraryText(stringResource(Res.string.featured_top), ParlorTheme.typography.labelMedium, colors.coverScreenTextSecondary)
            LibraryText(play, ParlorTheme.typography.headingLarge, colors.coverScreenTextPrimary)
            LibraryText(playerRangeLabel(players), ParlorTheme.typography.bodySmall, colors.coverScreenTextPrimary)
        }
        CatalogCover(presentation.artwork, Modifier.weight(1f).height(106.dp))
    }
}
