package com.parlor.app.shell.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.parlor.app.shell.game.GameShellBinding
import com.parlor.core.ids.GameId
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FeaturedGames(games: List<GameShellBinding>, onPlay: (GameId) -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(games.lastIndex / 2) }
    val index = selected.coerceIn(0, games.lastIndex)
    val activeGame = games[index]
    val presentation = activeGame.catalogPresentation()
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(FeaturedCardRadius)
    val play = stringResource(Res.string.featured_play, presentation.title)
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceElevated)) {
        Row(
            Modifier.fillMaxWidth().background(presentation.artwork.pigment).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ParlorIconButton(ParlorIcons.Back, stringResource(Res.string.featured_previous),
                { selected = (index + games.size - 1) % games.size })
            Column(
                Modifier.weight(1f).clip(shape).clickable(role = Role.Button) { onPlay(activeGame.definition.id) }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LibraryText(stringResource(Res.string.featured_top).uppercase(),
                    ParlorTheme.typography.labelSmall, colors.textOnPaper)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(ParlorIcons.Play, null, Modifier.size(20.dp), tint = colors.textOnPaper)
                    LibraryText(play, ParlorTheme.typography.headingMedium, colors.textOnPaper)
                }
            }
            ParlorIconButton(ParlorIcons.Forward, stringResource(Res.string.featured_next),
                { selected = (index + 1) % games.size })
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.Center) {
            games.forEachIndexed { position, game ->
                val option = game.catalogPresentation()
                val label = stringResource(Res.string.featured_select, option.title)
                val active = index == position
                Box(
                    Modifier.weight(1f).height(48.dp).selectable(active, role = Role.Tab) { selected = position }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(if (active) 34.dp else 12.dp, 12.dp)
                        .background(option.artwork.pigment, CircleShape))
                }
            }
        }
    }
}

private val FeaturedCardRadius = 22.dp
