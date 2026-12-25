package com.parlor.app.shell.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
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
import com.parlor.app.resources.featured_top
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.app.shell.game.GameShellBinding
import com.parlor.core.ids.GameId
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.LibraryText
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surfaceElevated)
                .background(Brush.radialGradient(listOf(presentation.artwork.pigment.copy(alpha = POSTER_GLOW),
                    colors.transparent)))
                .border(ParlorTheme.borders.hairline, colors.borderAccent.copy(alpha = FEATURED_RIM_ALPHA), shape),
        ) {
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
    val colors = ParlorTheme.colors
    val previousLabel = stringResource(Res.string.featured_previous)
    val nextLabel = stringResource(Res.string.featured_next)
    val pillShape = RoundedCornerShape(ParlorTheme.radii.pill)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EyebrowLabel(stringResource(Res.string.featured_top))
        Box(
            Modifier.weight(1f).padding(start = 14.dp, end = ParlorTheme.spacing.xs)
                .height(ParlorTheme.borders.hairline).background(colors.borderGlow),
        )
        Box(
            modifier = Modifier
                .heightIn(min = ParlorTheme.spacing.xxl)
                .widthIn(min = ParlorTheme.spacing.xxl)
                .clip(pillShape)
                .clickable(role = Role.Button, onClick = onPrevious)
                .semantics { contentDescription = previousLabel },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(colors.surfaceElevated)
                    .border(ParlorTheme.borders.hairline, colors.borderSubtle, pillShape)
                    .padding(horizontal = FeaturedPillHorizontalPadding, vertical = FeaturedPillVerticalPadding),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(ParlorTheme.iconSize.m), contentAlignment = Alignment.Center) {
                    FeaturedChevron(label = null, forward = false)
                }
            }
        }
        Row(
            modifier = Modifier
                .heightIn(min = ParlorTheme.spacing.xxl)
                .clip(pillShape)
                .clickable(role = Role.Button, onClick = onNext)
                .semantics { contentDescription = nextLabel }
                .padding(horizontal = ParlorTheme.spacing.s),
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(colors.surfaceElevated)
                    .border(ParlorTheme.borders.hairline, colors.borderSubtle, pillShape)
                    .padding(horizontal = FeaturedPillHorizontalPadding, vertical = FeaturedPillVerticalPadding),
            ) {
                Icon(ParlorIcons.Shuffle, null, Modifier.size(ParlorTheme.iconSize.m), tint = colors.accentEmber)
            }
        }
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
    val frame = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onPlay),
    ) {
        CatalogCover(
            artwork = presentation.artwork,
            modifier = Modifier.fillMaxWidth().padding(6.dp).height(FeaturedArtworkHeight)
                .clip(frame).border(1.dp, colors.borderGlow, frame),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(colors.surfaceHero, colors.surfaceElevated)))
                .padding(horizontal = ParlorTheme.spacing.m, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xxs),
                ) {
                    presentation.genre?.let { genre ->
                        EyebrowLabel(genre)
                    }
                    LibraryText(play, ParlorTheme.typography.headingLarge, colors.textPrimary)
                }
                Box(
                    modifier = Modifier
                        .size(FeaturedActionOrb)
                        .clip(CircleShape)
                        .background(colors.accentEmber),
                    contentAlignment = Alignment.Center,
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Icon(
                            imageVector = ParlorIcons.Play,
                            contentDescription = null,
                            tint = colors.textOnAccent,
                            modifier = Modifier.size(ParlorTheme.iconSize.s),
                        )
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CatalogBadge(playerRangeLabel(players))
                CatalogBadge(mode)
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
            .background(colors.surfaceInset)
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
                            .padding(vertical = 7.dp)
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

@Composable
private fun FeaturedChevron(
    label: String?,
    forward: Boolean,
    tint: androidx.compose.ui.graphics.Color = ParlorTheme.colors.textSecondary,
) {
    val pointsRight = forward == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Icon(
            ParlorIcons.ChevronNext,
            label,
            Modifier.size(18.dp).scale(if (pointsRight) 1f else -1f, 1f),
            tint = tint,
        )
    }
}

private const val POSTER_GLOW = 0.14f
private const val FEATURED_RIM_ALPHA = 0.38f
private val FeaturedCardRadius = 22.dp
private val FeaturedArtworkHeight = 164.dp
private val FeaturedActionOrb = 44.dp
private const val INACTIVE_TINT = 0.22f
private val ThumbWidth = 48.dp
private val ThumbGap = 6.dp
private val MinThumbGap = 4.dp
private val FeaturedPillHorizontalPadding = 10.dp
private val FeaturedPillVerticalPadding = 5.dp
