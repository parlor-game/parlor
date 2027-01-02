package com.parlor.app.shell.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.parlor.designsystem.components.CatalogBanner
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorIconButtonVariant
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.stringResource

private class DragAccumulator(var value: Float = 0f)

@Composable
internal fun FeaturedGames(games: List<GameShellBinding>, onPlay: (GameId) -> Unit) {
    if (games.isEmpty()) return
    var selected by rememberSaveable { mutableIntStateOf(games.lastIndex / 2) }
    val index = selected.coerceIn(0, games.lastIndex)
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(FeaturedCardRadius)
    val drag = remember { DragAccumulator() }
    val threshold = with(LocalDensity.current) { FeaturedDragThreshold.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val presentations = games.map { it.catalogPresentation() }
    fun advance(delta: Int) { selected = (index + games.size + delta) % games.size }
    val launch: @Composable (Int) -> Unit = { position ->
        val game = games[position]
        val presentation = presentations[position]
        val play = stringResource(Res.string.featured_play, presentation.title)
        val art = presentation.artwork
        CatalogBanner(
            art,
            Modifier.semantics { contentDescription = play }
                .clickable(role = Role.Button) { onPlay(game.definition.id) },
            minHeight = FeaturedBannerMinHeight,
        ) { ink ->
            Column(Modifier.padding(start = 18.dp, top = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LibraryText(play, ParlorTheme.typography.headingLarge, ink, preferredLines = 2)
                Box(Modifier.size(38.dp).background(ink, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(ParlorIcons.Play, null, tint = art.pigment, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceElevated)
        .draggable(rememberDraggableState { drag.value += it }, Orientation.Horizontal, reverseDirection = rtl,
            onDragStarted = { drag.value = 0f },
            onDragStopped = {
                if (drag.value > threshold) advance(-1)
                if (drag.value < -threshold) advance(1)
            })) {
        if (ParlorTheme.reducedMotion) launch(index)
        else Crossfade(index, label = "featured") { launch(it) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ParlorTheme.spacing.s, vertical = FeaturedControlsVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
        ) {
            ParlorIconButton(ParlorIcons.Back, stringResource(Res.string.featured_previous),
                { advance(-1) }, variant = ParlorIconButtonVariant.Ghost)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    presentations.forEachIndexed { position, option ->
                        val label = stringResource(Res.string.featured_select, option.title)
                        val active = index == position
                        Box(
                            Modifier.widthIn(min = FeaturedDotTouchTarget).height(FeaturedDotTouchTarget)
                                .selectable(active, role = Role.Tab) { selected = position }
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(if (active) FeaturedDotActiveWidth else FeaturedDotSize, FeaturedDotSize)
                                .background(option.artwork.pigment, CircleShape))
                        }
                    }
                }
            }
            ParlorIconButton(ParlorIcons.ChevronNext, stringResource(Res.string.featured_next),
                { advance(1) }, variant = ParlorIconButtonVariant.Ghost)
        }
    }
}

private val FeaturedCardRadius = 22.dp
private val FeaturedControlsVerticalPadding = 6.dp
private val FeaturedDragThreshold = 40.dp
private val FeaturedBannerMinHeight = 140.dp
private val FeaturedDotTouchTarget = 48.dp
private val FeaturedDotActiveWidth = 24.dp
private val FeaturedDotSize = 7.dp
