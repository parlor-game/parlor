package com.parlor.app.shell.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.app.LocalShellOwnsBottomBarSpace
import com.parlor.app.resources.Res
import com.parlor.app.resources.app_name
import com.parlor.app.resources.catalog_any_size
import com.parlor.app.resources.catalog_empty_body
import com.parlor.app.resources.catalog_empty_title
import com.parlor.app.resources.catalog_filtered_games
import com.parlor.app.resources.catalog_mode_one_phone_wifi
import com.parlor.app.resources.catalog_mode_wifi_only
import com.parlor.app.resources.catalog_nearby_only_meta
import com.parlor.app.resources.catalog_party_size
import com.parlor.app.resources.home_all_games
import com.parlor.app.resources.home_continue_label
import com.parlor.app.resources.home_games_count
import com.parlor.app.resources.home_guest
import com.parlor.app.resources.home_local_lan_meta
import com.parlor.app.resources.home_local_meta
import com.parlor.app.resources.home_players_exact_format
import com.parlor.app.resources.home_players_range_format
import com.parlor.app.resources.home_recovery_checking
import com.parlor.app.resources.home_recovery_retry
import com.parlor.app.resources.home_recovery_retry_description
import com.parlor.app.resources.home_recovery_unavailable_body
import com.parlor.app.resources.home_recovery_unavailable_title
import com.parlor.app.resources.home_resume_multiplayer_description
import com.parlor.app.resources.home_resume_multiplayer_subtitle
import com.parlor.app.resources.home_resume_multiplayer_title
import com.parlor.app.resources.home_resume_tile_description
import com.parlor.app.resources.home_resume_tile_game_description
import com.parlor.app.resources.home_resume_tile_game_title
import com.parlor.app.resources.home_resume_tile_position
import com.parlor.app.resources.home_resume_tile_subtitle
import com.parlor.app.resources.home_resume_tile_title
import com.parlor.app.resources.home_resume_tile_unknown_description
import com.parlor.app.resources.home_title
import com.parlor.app.resources.resume_delete_description
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.app.shell.game.GameShellBinding
import com.parlor.app.shell.profile.LocalPreferredDisplayName
import com.parlor.app.shell.profile.OpenProfileButton
import com.parlor.app.shell.profile.ProfileGreeting
import com.parlor.core.ids.GameId
import com.parlor.core.ids.SessionId
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.EmptyState
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.LibraryText
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorDeleteButton
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.components.parlorSafeContentPaddingValues
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import io.github.nativra.ui.gesture.adaptiveClickable
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The game library leads with recovery actions when a saved game or seat is available. */
@Composable
internal fun HomeScreen(
    games: List<GameShellBinding>,
    onGameSelected: (GameId) -> Unit,
    modifier: Modifier = Modifier,
    unfinishedSessions: List<LocalRecoveryEntry> = emptyList(),
    onResume: (SessionId) -> Unit = {},
    hasResumableMultiplayer: Boolean = false,
    resumableMultiplayerGameId: GameId? = null,
    onResumeMultiplayer: () -> Unit = {},
    recoveryLoading: Boolean = false,
    recoveryUnavailable: Boolean = false,
    onRetryRecovery: () -> Unit = {},
    onDiscardLocal: (SessionId, String) -> Unit = { _, _ -> },
    onDiscardMultiplayer: (String) -> Unit = {},
    recoveryActionsEnabled: Boolean = true,
    catalogScrollState: HomeCatalogScrollState = rememberHomeCatalogScrollState(),
    onOpenProfile: (() -> Unit)? = null,
) {
    var selectedFilter by rememberSaveable { mutableStateOf(HomeCatalogFilter.All) }
    var returnFocusKey by rememberSaveable { mutableStateOf<String?>(null) }
    var partySize by rememberSaveable { mutableStateOf<Int?>(null) }
    val sizedGames = games.filter { game -> partySize?.let { it in game.groupSizes() } ?: true }
    val filteredGames = sizedGames.filter { selectedFilter.accepts(it.capabilities) }
    val itemKeys = homeCatalogItemKeys(
        filteredGames, unfinishedSessions, hasResumableMultiplayer, recoveryLoading, recoveryUnavailable,
    )
    LaunchedEffect(catalogScrollState, recoveryLoading, itemKeys) {
        if (!recoveryLoading) catalogScrollState.restoreAfterRecovery(itemKeys)
    }
    LibrarySurface(
        modifier = modifier.fillMaxSize(),
        litHeader = false,
        drawNavigationBarScrim = !LocalShellOwnsBottomBarSpace.current,
    ) {
        val bottomClearance = if (LocalShellOwnsBottomBarSpace.current) ParlorTheme.spacing.m else HomeFloatingDockClearance
        val showFeatured = LocalDensity.current.fontScale < HOME_COMPACT_INTRODUCTION_FONT_SCALE && filteredGames.size > 1
        val pinQuickPlay = showFeatured && maxHeight >= 620.dp && LocalDensity.current.fontScale < 1.25f
        val padding = parlorSafeContentPaddingValues(
            horizontal = ParlorTheme.spacing.m, top = ParlorTheme.spacing.m,
            bottom = if (pinQuickPlay) 8.dp else bottomClearance,
        )
        val columns = libraryColumns(maxWidth, padding)
        Column(Modifier.widthIn(max = if (columns == 1) ReadingWidth else LibraryWidth).fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = catalogScrollState.listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = padding,
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "home-top-bar") { HomeTopBar(onOpenProfile) }

                if (unfinishedSessions.isNotEmpty() || hasResumableMultiplayer) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "continue-label") { RecoveryHeading() }
                    itemsIndexed(
                        items = unfinishedSessions,
                        span = { _, _ -> GridItemSpan(maxLineSpan) },
                        key = { _, entry -> "local:${entry.sessionId.raw}" },
                    ) { index, entry ->
                        LocalResumeTile(
                            entry = entry,
                            position = index + 1,
                            total = unfinishedSessions.size,
                            games = games,
                            onResume = onResume,
                            onDiscard = onDiscardLocal,
                            enabled = recoveryActionsEnabled,
                        )
                    }
                    if (hasResumableMultiplayer) {
                        multiplayerResumeItem(
                            games = games,
                            gameId = resumableMultiplayerGameId,
                            enabled = recoveryActionsEnabled,
                            onResume = onResumeMultiplayer,
                            onDiscard = onDiscardMultiplayer,
                        )
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "home-lead") {
                    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
                        CatalogFilters(selectedFilter, sizedGames) {
                            catalogScrollState.cancelPendingRestoration()
                            selectedFilter = it
                            if (it == HomeCatalogFilter.All) partySize = null
                        }
                        if (showFeatured && !pinQuickPlay) {
                            androidx.compose.runtime.key(selectedFilter, partySize) { FeaturedGames(filteredGames, onGameSelected) }
                        }
                    }
                }
                recoveryStatus(recoveryLoading, recoveryUnavailable, onRetryRecovery)
                item(span = { GridItemSpan(maxLineSpan) }, key = "games-label") {
                    CatalogHeading(catalogGameCount(filteredGames.size), selectedFilter, partySize, games) {
                        catalogScrollState.cancelPendingRestoration()
                        partySize = it
                    }
                }
                if (filteredGames.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "catalog-empty") {
                        EmptyState(
                            title = stringResource(Res.string.catalog_empty_title),
                            body = stringResource(Res.string.catalog_empty_body),
                        )
                    }
                }
                items(
                    items = filteredGames,
                    key = { game -> "game:${game.definition.id.raw}" },
                ) { game ->
                    val presentation = game.catalogPresentation()
                    GameLibraryEntry(
                        presentation = presentation,
                        compact = LocalDensity.current.fontScale >= HOME_COMPACT_INTRODUCTION_FONT_SCALE,
                        restoreFocus = returnFocusKey == game.definition.id.raw,
                        onFocusRestored = { returnFocusKey = null },
                        supportedPlayerCounts = game.multiplayerContract
                            ?.supportedPlayerCounts
                            ?: game.definition.supportedPlayerCounts,
                        supportsLan = game.capabilities.supportsNearbyPlay(),
                        supportsLocal = game.capabilities.supportsLocalPlay(),
                        onOpen = { focused ->
                            returnFocusKey = game.definition.id.raw.takeIf { focused }
                            catalogScrollState.cancelPendingRestoration()
                            onGameSelected(game.definition.id)
                        },
                    )
                }
            }
            if (pinQuickPlay) {
                Box(Modifier.fillMaxWidth().padding(horizontal = ParlorTheme.spacing.m).padding(bottom = bottomClearance)) {
                    androidx.compose.runtime.key(selectedFilter, partySize) { FeaturedGames(filteredGames, onGameSelected) }
                }
            }
        }
    }
}

@Composable
private fun libraryColumns(width: Dp, padding: PaddingValues): Int {
    val direction = LocalLayoutDirection.current
    val fontScale = LocalDensity.current.fontScale
    val available = minOf(width, LibraryWidth) - padding.calculateLeftPadding(direction) - padding.calculateRightPadding(direction)
    return when {
        fontScale >= HOME_COMPACT_INTRODUCTION_FONT_SCALE || available / fontScale < TwoColumnWidth -> 1
        else -> 2
    }
}

@Composable
private fun catalogGameCount(count: Int): String = pluralStringResource(Res.plurals.home_games_count, count, count)

private fun LazyGridScope.multiplayerResumeItem(
    games: List<GameShellBinding>,
    gameId: GameId?,
    enabled: Boolean,
    onResume: () -> Unit,
    onDiscard: (String) -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }, key = "multiplayer-resume") {
        ResumeTile(
            title = stringResource(Res.string.home_resume_multiplayer_title),
            subtitle = stringResource(Res.string.home_resume_multiplayer_subtitle),
            contentDescription = stringResource(Res.string.home_resume_multiplayer_description),
            artwork = games.firstOrNull { it.definition.id == gameId }?.catalogPresentation()?.artwork,
            onTap = onResume,
            onDiscard = onDiscard,
            enabled = enabled,
        )
    }
}

private fun LazyGridScope.recoveryStatus(
    loading: Boolean,
    unavailable: Boolean,
    onRetry: () -> Unit,
) {
    when {
        loading -> item(span = { GridItemSpan(maxLineSpan) }, key = "recovery-loading") { RecoveryLoadingCard() }
        unavailable -> item(span = { GridItemSpan(maxLineSpan) }, key = "recovery-unavailable") {
            RecoveryUnavailableCard(onRetry)
        }
    }
}

@Composable
private fun HomeTopBar(onOpenProfile: (() -> Unit)?) {
    val name = LocalPreferredDisplayName.current ?: stringResource(Res.string.home_guest)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            LibraryText(stringResource(Res.string.home_title), ParlorTheme.typography.labelSmall,
                ParlorTheme.colors.textSecondary, modifier = Modifier.semantics { heading() })
            ProfileGreeting(name, Modifier.testTag(HOME_BRAND_TEST_TAG))
        }
        if (onOpenProfile != null) {
            OpenProfileButton(onOpenProfile)
        } else {
            LibraryText(
                text = stringResource(Res.string.app_name),
                style = ParlorTheme.typography.labelLarge,
                color = ParlorTheme.colors.accentEmber,
            )
        }
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun CatalogHeading(
    detail: String,
    filter: HomeCatalogFilter,
    partySize: Int?,
    games: List<GameShellBinding>,
    onGroup: (Int?) -> Unit,
) {
    val all = filter == HomeCatalogFilter.All && partySize == null
    val title = if (all) Res.string.home_all_games else Res.string.catalog_filtered_games
    var open by remember { mutableStateOf(false) }
    val sizeLabel = stringResource(Res.string.catalog_party_size)
    if (open) {
        AdaptiveBottomSheet(
            onDismissRequest = { open = false },
            adaptiveSheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = true),
            containerColor = ParlorTheme.colors.surfaceCanvas,
            contentColor = ParlorTheme.colors.textPrimary,
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LibraryText(sizeLabel, ParlorTheme.typography.headingLarge, ParlorTheme.colors.textPrimary)
                val any = stringResource(Res.string.catalog_any_size)
                ParlorButton(any, { onGroup(null); open = false }, any, Modifier.fillMaxWidth(),
                    variant = if (partySize == null) ParlorButtonVariant.Primary else ParlorButtonVariant.Secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    games.flatMap { it.groupSizes() }.distinct().sorted().forEach { count ->
                        ParlorButton(count.toString(), { onGroup(count); open = false }, playerRangeLabel(count..count),
                            variant = if (count == partySize) ParlorButtonVariant.Primary else ParlorButtonVariant.Secondary)
                    }
                }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).semantics { heading() }) {
            LibraryText(stringResource(title), ParlorTheme.typography.headingLarge, ParlorTheme.colors.textPrimary)
        }
        Row(Modifier.catalogPress(RoundedCornerShape(18.dp), sizeLabel) {
            open = true
        }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CatalogBadge(detail)
            Icon(ParlorIcons.Profile, sizeLabel, Modifier.size(18.dp), tint = ParlorTheme.colors.accentEmber)
            if (partySize != null || LocalDensity.current.fontScale < 1.3f) {
                LibraryText(partySize?.toString() ?: sizeLabel, ParlorTheme.typography.labelMedium, ParlorTheme.colors.accentEmber)
            }
        }
    }
}

@Composable
private fun RecoveryHeading() {
    LibraryText(
        text = stringResource(Res.string.home_continue_label),
        style = ParlorTheme.typography.headingMedium,
        color = ParlorTheme.colors.accentEmber,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun RecoveryLoadingCard() {
    ParlorCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        contentPadding = ParlorTheme.spacing.m,
    ) {
        LibraryText(
            text = stringResource(Res.string.home_recovery_checking),
            style = ParlorTheme.typography.bodyMedium,
            color = ParlorTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun RecoveryUnavailableCard(onRetry: () -> Unit) {
    ParlorCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        contentPadding = ParlorTheme.spacing.m,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m)) {
            LibraryText(
                text = stringResource(Res.string.home_recovery_unavailable_title),
                style = ParlorTheme.typography.headingLarge,
                color = ParlorTheme.colors.textPrimary,
            )
            LibraryText(
                text = stringResource(Res.string.home_recovery_unavailable_body),
                style = ParlorTheme.typography.bodyMedium,
                color = ParlorTheme.colors.textSecondary,
            )
            ParlorButton(
                label = stringResource(Res.string.home_recovery_retry),
                contentDescription = stringResource(Res.string.home_recovery_retry_description),
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun LocalResumeTile(
    entry: LocalRecoveryEntry,
    position: Int,
    total: Int,
    games: List<GameShellBinding>,
    onResume: (SessionId) -> Unit,
    onDiscard: (SessionId, String) -> Unit,
    enabled: Boolean,
) {
    val binding = entry.gameId?.let { gameId ->
        games.firstOrNull { game -> game.definition.id == gameId }
    }
    val presentation = binding?.catalogPresentation()
    val gameTitle = presentation?.title
    val title = if (gameTitle == null) {
        stringResource(Res.string.home_resume_tile_title)
    } else {
        stringResource(Res.string.home_resume_tile_game_title, gameTitle)
    }
    val contentDescription = if (gameTitle == null) {
        if (total == 1) {
            stringResource(Res.string.home_resume_tile_description)
        } else {
            stringResource(Res.string.home_resume_tile_unknown_description, position, total)
        }
    } else {
        stringResource(
            Res.string.home_resume_tile_game_description,
            gameTitle,
            position,
            total,
        )
    }
    ResumeTile(
        title = title,
        subtitle = if (total == 1) {
            stringResource(Res.string.home_resume_tile_subtitle)
        } else {
            stringResource(Res.string.home_resume_tile_position, position, total)
        },
        contentDescription = contentDescription,
        artwork = presentation?.artwork,
        onTap = { onResume(entry.sessionId) },
        onDiscard = { onDiscard(entry.sessionId, it) },
        enabled = enabled,
    )
}

@Composable
private fun ResumeTile(
    title: String,
    subtitle: String,
    contentDescription: String,
    artwork: ParlorArtwork?,
    onTap: () -> Unit,
    onDiscard: (String) -> Unit,
    enabled: Boolean,
) {
    val removeDescription = stringResource(Res.string.resume_delete_description, contentDescription)
    ParlorCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = ParlorTheme.spacing.s,
        hero = true,
    ) {
        val resume: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .semantics { this.contentDescription = contentDescription }
                    .clickable(enabled = enabled, role = Role.Button, onClick = onTap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                artwork?.let {
                    CatalogCover(
                        it,
                        Modifier.padding(start = ParlorTheme.spacing.xs)
                            .size(width = 64.dp, height = 44.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f).heightIn(min = ParlorTheme.spacing.xxl)
                        .padding(ParlorTheme.spacing.s),
                    verticalArrangement = Arrangement.Center,
                ) {
                    LibraryText(title, style = ParlorTheme.typography.headingMedium, color = ParlorTheme.colors.textPrimary)
                    LibraryText(subtitle, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textSecondary)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val remove: @Composable () -> Unit = {
                ParlorDeleteButton(removeDescription, { onDiscard("$title — $subtitle") }, enabled)
            }
            val resumeOutline = Modifier.libraryFocusOutline(RoundedCornerShape(ParlorTheme.radii.subtle))
            if (maxWidth < RecoveryRowWidth || LocalDensity.current.fontScale >= HOME_COMPACT_INTRODUCTION_FONT_SCALE) {
                Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs)) {
                    Box(resumeOutline) { resume() }
                    remove()
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
                ) {
                    Box(Modifier.weight(1f).then(resumeOutline)) { resume() }
                    remove()
                }
            }
        }
    }
}

@Composable
private fun GameLibraryEntry(
    presentation: GameCatalogPresentation,
    supportedPlayerCounts: IntRange,
    supportsLan: Boolean,
    supportsLocal: Boolean,
    compact: Boolean,
    restoreFocus: Boolean,
    onFocusRestored: () -> Unit,
    onOpen: (Boolean) -> Unit,
) {
    val players = playerRangeLabel(supportedPlayerCounts)
    val modes = stringResource(when {
        supportsLan && supportsLocal -> Res.string.home_local_lan_meta
        supportsLan -> Res.string.catalog_nearby_only_meta
        else -> Res.string.home_local_meta
    })
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (restoreFocus && requester.requestFocus()) onFocusRestored()
    }
    val shape = RoundedCornerShape(ParlorTheme.radii.card)
    Box(
        modifier = Modifier.fillMaxWidth().clip(shape).focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }.libraryFocusOutline(shape)
            .semantics {
                contentDescription = presentation.openContentDescription
                stateDescription = "${presentation.tagline} $players · $modes"
            }
            .catalogPress(shape) { onOpen(focused) },
    ) {
        if (compact) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CatalogCover(presentation.artwork, Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)))
                    Box(Modifier.weight(1f)) { CatalogGameTitle(presentation.title) }
                }
                CatalogMetadata(players, modes)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LibraryText(presentation.openLabel, ParlorTheme.typography.labelLarge,
                        ParlorTheme.colors.accentEmber, Modifier.weight(1f))
                    Icon(imageVector = ParlorIcons.Forward, contentDescription = null, tint = ParlorTheme.colors.accentEmber)
                }
                CatalogTagline(presentation.tagline)
            }
        } else {
            GameSummary(presentation, players, catalogModeLabel(supportsLocal, supportsLan))
        }
    }
}

@Composable
private fun GameSummary(presentation: GameCatalogPresentation, players: String, mode: String) {
    val colors = ParlorTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        CatalogCover(presentation.artwork, Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            LibraryText(presentation.title, ParlorTheme.typography.headingMedium, colors.textPrimary)
            LibraryText(players, ParlorTheme.typography.labelLarge, colors.textSecondary)
            LibraryText(mode, ParlorTheme.typography.bodySmall, colors.textTertiary)
        }
        Icon(ParlorIcons.ChevronNext, null, Modifier.size(20.dp), tint = colors.textSecondary)
    }
}

@Composable
internal fun catalogModeLabel(local: Boolean, nearby: Boolean): String = stringResource(when {
    local && nearby -> Res.string.catalog_mode_one_phone_wifi
    nearby -> Res.string.catalog_mode_wifi_only
    else -> Res.string.home_local_meta
})

@Composable
internal fun CatalogBadge(text: String, dot: androidx.compose.ui.graphics.Color? = null) {
    val colors = ParlorTheme.colors
    Row(
        modifier = Modifier.background(colors.surfaceHigher, CircleShape)
            .border(1.dp, colors.borderSubtle, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Box(Modifier.size(6.dp).background(dot, CircleShape))
        LibraryText(
            text, ParlorTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
            colors.textSecondary,
        )
    }
}

@Composable
private fun CatalogGameTitle(title: String) {
    LibraryText(
        text = title,
        style = ParlorTheme.typography.headingLarge,
        color = ParlorTheme.colors.textPrimary,
        modifier = Modifier.fillMaxWidth().semantics { heading() },
    )
}

@Composable
private fun CatalogTagline(text: String) {
    LibraryText(text = text, style = ParlorTheme.typography.bodyMedium, color = ParlorTheme.colors.textSecondary, preferredLines = 2)
}

@Composable
private fun CatalogMetadata(players: String, modes: String) {
    Column {
        LibraryText(players, style = ParlorTheme.typography.labelMedium, color = ParlorTheme.colors.textPrimary)
        LibraryText(modes, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textSecondary)
    }
}

@Composable
internal fun playerRangeLabel(range: IntRange): String =
    if (range.first == range.last) {
        stringResource(Res.string.home_players_exact_format, range.first)
    } else {
        stringResource(Res.string.home_players_range_format, range.first, range.last)
    }

private const val HOME_COMPACT_INTRODUCTION_FONT_SCALE = 1.5f
private val TwoColumnWidth = 640.dp
private val ReadingWidth = 560.dp
private val LibraryWidth = 960.dp
private val RecoveryRowWidth = 304.dp
private const val HOME_BRAND_TEST_TAG = "parlor-home-brand"
private val HomeFloatingDockClearance = 96.dp


private fun GameShellBinding.groupSizes(): IntRange =
    multiplayerContract?.supportedPlayerCounts ?: definition.supportedPlayerCounts

@Composable
private fun Modifier.catalogPress(shape: RoundedCornerShape, label: String? = null, onClick: () -> Unit): Modifier =
    if (ParlorTheme.reducedMotion) {
        clip(shape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
    } else {
        adaptiveClickable(role = Role.Button, shape = shape, onClickLabel = label, onClick = onClick)
    }
