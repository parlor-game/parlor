package com.parlor.app.shell.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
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
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FeaturedGames(games: List<GameShellBinding>, onPlay: (GameId) -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(games.lastIndex / 2) }
    val index = selected.coerceIn(0, games.lastIndex)
    val activeGame = games[index]
    val presentation = activeGame.catalogPresentation()
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(FeaturedCardRadius)
    val supportedPlayers = activeGame.multiplayerContract?.supportedPlayerCounts
        ?: activeGame.definition.supportedPlayerCounts
    val play = stringResource(Res.string.featured_play, presentation.title)
    val mode = catalogModeLabel(
        local = activeGame.capabilities.supportsLocalPlay(),
        nearby = activeGame.capabilities.supportsNearbyPlay(),
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
    ) {
        FeaturedHeader(
            onPrevious = { selected = (index + games.size - 1) % games.size },
            onNext = { selected = (index + 1) % games.size },
        )
        Column(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceElevated)) {
            FeaturedPoster(
                presentation = presentation,
                players = supportedPlayers,
                mode = mode,
                play = play,
                onPlay = { onPlay(activeGame.definition.id) },
            )
            FeaturedSelectorStrip(
                games = games,
                index = index,
                onSelect = { selected = it },
            )
        }
    }
}

@Composable
private fun FeaturedHeader(onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
    ) {
        EyebrowLabel(stringResource(Res.string.featured_top), Modifier.weight(1f))
        ParlorIconButton(ParlorIcons.Back, stringResource(Res.string.featured_previous), onPrevious)
        ParlorIconButton(ParlorIcons.Forward, stringResource(Res.string.featured_next), onNext)
    }
}

@Composable
private fun FeaturedPoster(
    presentation: GameCatalogPresentation,
    players: IntRange,
    mode: String,
    play: String,
    onPlay: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val art = presentation.artwork
    BoxWithConstraints(
        Modifier.fillMaxWidth().background(art.pigment)
            .clickable(role = Role.Button, onClick = onPlay),
    ) {
        val stack = maxWidth < 310.dp || LocalDensity.current.fontScale >= FEATURED_STACK_SCALE
        val artworkWidth = minOf(maxWidth * FEATURED_ART_FRACTION, 236.dp)
        val details: @Composable () -> Unit = {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        ParlorIcons.Play, null,
                        Modifier.size(26.dp).background(colors.textOnPaper, CircleShape).padding(3.dp),
                        tint = art.pigment,
                    )
                    presentation.genre?.let { LibraryText(it.uppercase(), ParlorTheme.typography.labelSmall, colors.textOnPaper) }
                }
                LibraryText(play, ParlorTheme.typography.headingLarge, colors.textOnPaper)
                LibraryText(playerRangeLabel(players), ParlorTheme.typography.labelMedium, colors.textOnPaper)
                LibraryText(mode, ParlorTheme.typography.bodySmall, colors.textOnPaper)
            }
        }
        if (stack) {
            Column {
                CatalogCover(art, Modifier.fillMaxWidth().height(116.dp))
                details()
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { details() }
                CatalogCover(art, Modifier.width(artworkWidth).height(minOf(artworkWidth, 144.dp)))
            }
        }
    }
}

@Composable
private fun FeaturedSelectorStrip(
    games: List<GameShellBinding>,
    index: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = ParlorTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceElevated)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val gap = if (games.size > 1 && maxWidth < (ThumbWidth + ThumbGap) * games.size - ThumbGap) {
                ((maxWidth - ThumbWidth * games.size) / (games.size - 1)).coerceAtLeast(MinThumbGap)
            } else {
                ThumbGap
            }
            val count = ((maxWidth + gap) / (ThumbWidth + gap)).toInt().coerceIn(1, games.size)
            val strip = rememberScrollState()
            val step = with(LocalDensity.current) { ThumbWidth.roundToPx() + gap.roundToPx() }
            LaunchedEffect(index, count, step) {
                val first = (strip.value.toFloat() / step).roundToInt()
                if (index !in first until first + count) {
                    strip.scrollTo((index - count / 2).coerceIn(0, games.size - count) * step)
                }
            }
            LaunchedEffect(strip.isScrollInProgress, step) {
                if (!strip.isScrollInProgress) strip.scrollTo((strip.value.toFloat() / step).roundToInt() * step)
            }
            Row(
                modifier = Modifier
                    .width((ThumbWidth + gap) * count - gap)
                    .horizontalScroll(strip)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                games.forEachIndexed { position, game ->
                    val option = game.catalogPresentation()
                    val label = stringResource(Res.string.featured_select, option.title)
                    val active = position == index
                    val tile = RoundedCornerShape(ParlorTheme.radii.subtle)
                    Box(
                        modifier = Modifier
                            .size(ThumbWidth)
                            .selectable(selected = active, role = Role.Tab) { onSelect(position) }
                            .semantics { contentDescription = label }
                            .padding(vertical = 4.dp)
                            .clip(tile),
                    ) {
                        CatalogCover(option.artwork, Modifier.fillMaxSize())
                        Box(
                            Modifier.fillMaxSize()
                                .background(if (active) colors.transparent else colors.overlayScrim.copy(alpha = INACTIVE_TINT))
                                .border(
                                    width = if (active) ParlorTheme.borders.strong else ParlorTheme.borders.hairline,
                                    color = if (active) colors.accentEmber else colors.borderSubtle,
                                    shape = tile,
                                ),
                        )
                    }
                }
            }
        }
    }
}

private val FeaturedCardRadius = 24.dp
private const val INACTIVE_TINT = 0.18f
private val ThumbWidth = 48.dp
private val ThumbGap = 6.dp
private val MinThumbGap = 4.dp
private const val FEATURED_STACK_SCALE = 1.3f
private const val FEATURED_ART_FRACTION = 0.44f
