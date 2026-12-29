package com.parlor.app.shell.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.featured_next
import com.parlor.app.resources.featured_play
import com.parlor.app.resources.featured_previous
import com.parlor.app.resources.featured_select
import com.parlor.app.shell.game.GameShellBinding
import com.parlor.core.ids.GameId
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorIconButtonVariant
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.actionFill
import com.parlor.designsystem.tokens.actionInk
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FeaturedGames(games: List<GameShellBinding>, onPlay: (GameId) -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(games.lastIndex / 2) }
    val index = selected.coerceIn(0, games.lastIndex)
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(FeaturedCardRadius)
    var distance by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 40.dp.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun advance(delta: Int) { selected = (index + games.size + delta) % games.size }
    val launch: @Composable (Int) -> Unit = { position ->
        val game = games[position]
        val play = stringResource(Res.string.featured_play, game.catalogPresentation().title)
        val art = game.catalogPresentation().artwork
        val ink = colors.textPrimary
        Row(
            Modifier.fillMaxWidth().background(art.pigment.copy(alpha = 0.10f))
                .semantics { contentDescription = play }
                .clickable(role = Role.Button) { onPlay(game.definition.id) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(start = 18.dp, top = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LibraryText(play, ParlorTheme.typography.headingLarge, ink, preferredLines = 2)
                Box(Modifier.size(38.dp).background(colors.actionFill, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(ParlorIcons.Play, null, tint = colors.actionInk, modifier = Modifier.size(20.dp))
                }
            }
            CatalogCover(art, Modifier.fillMaxWidth(0.46f).padding(12.dp).height(104.dp).clip(RoundedCornerShape(16.dp)))
        }
    }
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceElevated)
        .draggable(rememberDraggableState { distance += it }, Orientation.Horizontal, reverseDirection = rtl,
            onDragStarted = { distance = 0f },
            onDragStopped = {
                if (distance > threshold) advance(-1)
                if (distance < -threshold) advance(1)
            })) {
        if (ParlorTheme.reducedMotion) launch(index)
        else Crossfade(index, label = "featured") { launch(it) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ParlorIconButton(ParlorIcons.Back, stringResource(Res.string.featured_previous),
                { advance(-1) }, variant = ParlorIconButtonVariant.Ghost)
            Row(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.Center) {
                games.forEachIndexed { position, game ->
                    val option = game.catalogPresentation()
                    val label = stringResource(Res.string.featured_select, option.title)
                    val active = index == position
                    Box(
                        Modifier.weight(1f).height(48.dp).selectable(active, role = Role.Tab) { selected = position }
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(if (active) 24.dp else 7.dp, 7.dp)
                            .background(if (active) colors.accentEmber else colors.borderElevated, CircleShape))
                    }
                }
            }
            ParlorIconButton(ParlorIcons.ChevronNext, stringResource(Res.string.featured_next),
                { advance(1) }, variant = ParlorIconButtonVariant.Ghost)
        }
    }
}

private val FeaturedCardRadius = 22.dp
