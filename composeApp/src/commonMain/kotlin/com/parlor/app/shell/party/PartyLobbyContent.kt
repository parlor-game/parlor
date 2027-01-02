package com.parlor.app.shell.party

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.party_approve
import com.parlor.app.resources.party_cant_start_count
import com.parlor.app.resources.party_cant_start_count_exact
import com.parlor.app.resources.party_cant_start_ready
import com.parlor.app.resources.party_change_game
import com.parlor.app.resources.party_connected
import com.parlor.app.resources.party_decline
import com.parlor.app.resources.party_ended
import com.parlor.app.resources.party_game_selected
import com.parlor.app.resources.party_host
import com.parlor.app.resources.party_leave
import com.parlor.app.resources.party_night_start
import com.parlor.app.resources.party_not_ready
import com.parlor.app.resources.party_offline
import com.parlor.app.resources.party_open
import com.parlor.app.resources.party_pending
import com.parlor.app.resources.party_play_again
import com.parlor.app.resources.party_player_line
import com.parlor.app.resources.party_playlist_choose_next
import com.parlor.app.resources.party_playlist_edit
import com.parlor.app.resources.party_playlist_editor
import com.parlor.app.resources.party_ready
import com.parlor.app.resources.party_roster
import com.parlor.app.resources.party_rules_back
import com.parlor.app.resources.party_rules_view
import com.parlor.app.resources.party_start
import com.parlor.app.resources.party_view_match
import com.parlor.app.resources.party_waiting
import com.parlor.app.shell.game.LocalCatalogArt
import com.parlor.app.shell.game.multiplayer.LobbyInvitation
import com.parlor.app.shell.game.multiplayer.PartyBanner
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.AdmissionCountdown
import com.parlor.designsystem.components.CatalogBanner
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.PlayerSeat
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.networking.protocol.PartyLobbyPhase
import com.parlor.networking.protocol.PublicPartyLobby
import com.parlor.networking.room.PendingAdmission
import com.parlor.networking.room.RoomInfo
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.session.lobby.PartyGame
import com.parlor.session.lobby.ProcessPartySession
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Immutable
internal class PartyLobbyCommands(
    val selectGame: (PartyGame) -> Unit,
    val start: () -> Unit,
    val approve: (PlayerId) -> Unit,
    val reject: (PlayerId) -> Unit,
    val setReady: (Boolean) -> Unit,
    val viewRules: () -> Unit,
    val invite: () -> Unit,
    val editPlaylist: () -> Unit,
)

@Suppress("LongParameterList")
@Composable
internal fun PartyLobbyContent(
    session: ProcessPartySession,
    lobby: PublicPartyLobby?,
    titles: Map<PartyGame, String>,
    waiting: Boolean,
    error: String?,
    onLeave: () -> Unit,
    onViewMatch: () -> Unit,
    commands: PartyLobbyCommands,
    catalogIndex: PartyCatalogIndex? = null,
    observedLifecycle: RoomLifecycleState? = null,
    observedHasMatch: Boolean? = null,
) {
    val info by session.roomInfo.collectAsState()
    val lifecycle = observedLifecycle ?: session.lifecycle.collectAsState().value
    val hasMatch = observedHasMatch ?: (session.match.collectAsState().value != null)
    val foregroundReady by session.foregroundReady.collectAsState()
    val ended = lobby?.phase == PartyLobbyPhase.Ended || lifecycle == RoomLifecycleState.Expired ||
        lifecycle == RoomLifecycleState.Closed
    val connected = lifecycle == RoomLifecycleState.Active && foregroundReady && !ended
    val selected = lobby?.selectedGame?.let { protocol ->
        catalogIndex?.byProtocol?.get(protocol) ?: titles.keys.firstOrNull { it.protocol == protocol }
    }
    PartyScaffold {
        PartyLobbyHeader(session, lobby, info, connected, ended, commands.invite)
        if (!ended && selected != null) {
            PartySelectedGameBanner(selected, titles)
        }
        if (hasMatch && !ended) PartyButton(Res.string.party_view_match, onClick = onViewMatch)
        if (!ended) {
            PartyActiveLobbyBody(session, lobby, info, titles, catalogIndex, selected, connected && !waiting, commands)
        }
        error?.let { PartyError(it) }
        PartyLobbyFooterActions(
            showRules = !ended && selected != null && lobby?.phase == PartyLobbyPhase.Lobby,
            waiting = waiting,
            onLeave = onLeave,
            onViewRules = commands.viewRules,
        )
    }
}

@Composable
private fun PartySelectedGameBanner(selected: PartyGame, titles: Map<PartyGame, String>) {
    val artwork = LocalCatalogArt.current[selected.protocol.gameId]
    val title = titles[selected] ?: selected.protocol.gameId.raw
    CatalogBanner(artwork, Modifier.padding(top = 8.dp).clip(RoundedCornerShape(16.dp))) { ink ->
        Text(
            stringResource(Res.string.party_game_selected, title),
            color = ink,
            style = ParlorTheme.typography.headingMedium,
            modifier = Modifier.padding(12.dp).semantics { heading() },
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun PartyActiveLobbyBody(
    session: ProcessPartySession,
    lobby: PublicPartyLobby?,
    info: RoomInfo,
    titles: Map<PartyGame, String>,
    catalogIndex: PartyCatalogIndex?,
    selected: PartyGame?,
    controlsEnabled: Boolean,
    commands: PartyLobbyCommands,
) {
    if (lobby == null) {
        PartyDetail(stringResource(Res.string.party_waiting))
        return
    }
    if (lobby.phase == PartyLobbyPhase.Lobby) {
        lobby.playlist?.let { PartyPlaylistScoreboard(it, titles, catalogIndex) }
        when (session) {
            is ProcessPartySession.Host -> {
                val pending by session.approvals.collectAsState()
                PartyAdmissions(pending, controlsEnabled, commands)
                HostPartyStart(session, lobby, info.hostPlayerId, pending, titles, catalogIndex, selected, controlsEnabled, commands)
                HostPartyControls(session, lobby, pending, titles, selected, controlsEnabled, commands)
            }
            is ProcessPartySession.Peer ->
                PartyReadyButton(lobby, session.selfPlayerId, controlsEnabled, commands.setReady)
        }
    }
    PartySeats(lobby, info.hostPlayerId)
}

@Composable
private fun PartyLobbyFooterActions(
    showRules: Boolean,
    waiting: Boolean,
    onLeave: () -> Unit,
    onViewRules: () -> Unit,
) {
    if (showRules) {
        AdaptiveCardGrid(FOOTER_ACTIONS) { action ->
            val leave = action == Res.string.party_leave
            PartyButton(
                action,
                enabled = !leave || !waiting,
                variant = ParlorButtonVariant.Ghost,
                onClick = if (leave) onLeave else onViewRules,
            )
        }
    } else {
        PartyButton(
            Res.string.party_leave,
            enabled = !waiting,
            variant = ParlorButtonVariant.Secondary,
            onClick = onLeave,
        )
    }
}

@Composable
private fun PartyReadyButton(lobby: PublicPartyLobby, self: PlayerId, enabled: Boolean, onReady: (Boolean) -> Unit) {
    val ready = lobby.members.firstOrNull { it.playerId == self }?.ready == true
    val next = lobby.playlist?.nextGame
    PartyButton(
        if (ready) Res.string.party_not_ready else Res.string.party_ready,
        enabled = enabled && (next == null || next == lobby.selectedGame),
    ) { onReady(!ready) }
}

@Composable
internal fun PartyRulesContent(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    PartyScaffold {
        PartyHeading(title)
        content()
        PartyButton(Res.string.party_rules_back, variant = ParlorButtonVariant.Secondary, onClick = onBack)
    }
}

@Composable
private fun PartySeats(lobby: PublicPartyLobby, host: PlayerId) {
    PartyHeading(stringResource(Res.string.party_roster))
    AdaptiveCardGrid(lobby.members) { player ->
        val status = when {
            !player.connected -> Res.string.party_offline
            player.playerId == host -> Res.string.party_host
            player.ready -> Res.string.party_ready
            else -> Res.string.party_not_ready
        }
        val label = stringResource(status)
        val description = stringResource(Res.string.party_player_line, player.displayName.asBidiArgument(), label)
        PlayerSeat(player.displayName, label, Modifier.semantics { contentDescription = description })
    }
}

@Suppress("LongParameterList")
@Composable
private fun HostPartyStart(
    host: ProcessPartySession.Host,
    lobby: PublicPartyLobby,
    hostPlayerId: PlayerId,
    pending: List<PendingAdmission>,
    titles: Map<PartyGame, String>,
    catalogIndex: PartyCatalogIndex?,
    selected: PartyGame?,
    enabled: Boolean,
    commands: PartyLobbyCommands,
) {
    val playerCount = lobby.members.count { it.connected }
    val needsReady = lobby.members.any { it.playerId != hostPlayerId && it.connected && !it.ready }
    val supportsCount = selected?.playerCounts?.contains(playerCount) == true
    val completedGame by host.lastCompletedGame.collectAsState()
    val playlist = lobby.playlist
    val next = playlist?.nextGame
    val canStartSelected = next == null || next == lobby.selectedGame
    val start = when {
        next == null && lobby.selectedGame.gameId == completedGame -> Res.string.party_play_again
        next != null && playlist.completedMatchIds.isEmpty() -> Res.string.party_night_start
        else -> Res.string.party_start
    }
    val canChange = enabled && pending.isEmpty()
    if (canStartSelected) {
        PartyButton(start, enabled = canChange && supportsCount && !needsReady, onClick = commands.start)
    } else {
        val nextGame = next?.let { protocol ->
            catalogIndex?.byProtocol?.get(protocol) ?: titles.keys.firstOrNull { it.protocol == protocol }
        }
        nextGame?.let { game ->
            PartyButton(Res.string.party_playlist_choose_next, enabled = canChange) { commands.selectGame(game) }
        }
    }
    if (canStartSelected && selected != null && !supportsCount) {
        val message = if (selected.playerCounts.first == selected.playerCounts.last) {
            stringResource(Res.string.party_cant_start_count_exact, selected.playerCounts.first.toString())
        } else {
            stringResource(
                Res.string.party_cant_start_count,
                selected.playerCounts.first.toString(),
                selected.playerCounts.last.toString(),
            )
        }
        PartyDetail(message)
    } else if (canStartSelected && needsReady) {
        PartyDetail(stringResource(Res.string.party_cant_start_ready))
    }
}

@Composable
private fun PartyAdmissions(pending: List<PendingAdmission>, enabled: Boolean, commands: PartyLobbyCommands) {
    if (pending.isNotEmpty()) {
        PartyHeading(stringResource(Res.string.party_pending))
        pending.forEach { request ->
            key(request.playerId) {
                ParlorCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
                        PartyDetail(request.displayName.asBidiArgument())
                        AdmissionCountdown(request.approvalDeadline)
                        PartyButton(Res.string.party_approve, enabled = enabled) { commands.approve(request.playerId) }
                        PartyButton(Res.string.party_decline, enabled = enabled, variant = ParlorButtonVariant.Secondary) {
                            commands.reject(request.playerId)
                        }
                    }
                }
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun HostPartyControls(
    host: ProcessPartySession.Host,
    lobby: PublicPartyLobby,
    pending: List<PendingAdmission>,
    titles: Map<PartyGame, String>,
    selected: PartyGame?,
    enabled: Boolean,
    commands: PartyLobbyCommands,
) {
    val playlist = lobby.playlist
    val next = playlist?.nextGame
    val canChange = enabled && pending.isEmpty()
    if (next == null) {
        var choosing by remember(host, selected) { mutableStateOf(false) }
        AdaptiveCardGrid(HOST_CONTROL_ACTIONS) { action ->
            PartyButton(action, enabled = canChange, variant = ParlorButtonVariant.Ghost) {
                if (action == Res.string.party_change_game) choosing = !choosing else commands.editPlaylist()
            }
        }
        if (choosing) {
            PartyGameOptions(titles, selected, canChange) {
                choosing = false
                commands.selectGame(it)
            }
        }
    } else if (playlist.completedMatchIds.isEmpty()) {
        PartyButton(Res.string.party_playlist_edit, enabled = canChange,
            variant = ParlorButtonVariant.Secondary, onClick = commands.editPlaylist)
    }
}

@Composable
internal fun PartyGameOptions(
    titles: Map<PartyGame, String>,
    selected: PartyGame?,
    enabled: Boolean,
    onSelect: (PartyGame) -> Unit,
) {
    val entries = remember(titles) { titles.entries.toList() }
    Box(Modifier.fillMaxWidth().selectableGroup()) {
        AdaptiveCardGrid(entries) { (game, title) ->
            val isSelected = selected == game
            PartyGameOptionTile(
                artwork = LocalCatalogArt.current[game.protocol.gameId],
                title = title,
                isSelected = isSelected,
                enabled = enabled,
                onClick = { if (!isSelected) onSelect(game) },
            )
        }
    }
}

@Composable
private fun PartyGameOptionTile(
    artwork: ParlorArtwork?,
    title: String,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val description = if (isSelected) stringResource(Res.string.party_game_selected, title) else title
    val shape = RoundedCornerShape(GameOptionCornerRadius)
    val fill = if (isSelected) {
        colors.accentEmber.copy(alpha = SELECTED_GAME_TINT_ALPHA).compositeOver(colors.surfaceElevated)
    } else {
        colors.surfaceElevated
    }
    val borderColor = when {
        !enabled -> colors.borderSubtle
        isSelected -> colors.accentEmber
        else -> colors.borderElevated
    }
    val borderWidth = if (isSelected) ParlorTheme.borders.strong else ParlorTheme.borders.hairline
    val contentColor = when {
        !enabled -> colors.textTertiary
        isSelected -> colors.accentEmber
        else -> colors.textPrimary
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .heightIn(min = GameOptionMinHeight)
            .clip(shape)
            .background(fill)
            .border(borderWidth, borderColor, shape)
            .libraryFocusOutline(shape)
            .selectable(
                selected = isSelected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                selected = isSelected
            },
    ) {
        if (artwork != null) CatalogCover(artwork, Modifier.fillMaxWidth().height(72.dp))
        Row(
            Modifier.fillMaxWidth().padding(ParlorTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        ) {
            if (isSelected) {
                Icon(
                    imageVector = ParlorIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(ParlorTheme.iconSize.s),
                    tint = contentColor,
                )
            }
            Text(
                text = title,
                modifier = Modifier.weight(1f).clearAndSetSemantics {},
                style = if (isSelected) {
                    ParlorTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                } else {
                    ParlorTheme.typography.labelLarge
                },
                color = contentColor,
                textAlign = TextAlign.Start,
            )
        }
    }
}

@Composable
internal fun PartyButton(
    text: StringResource,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: ParlorButtonVariant = ParlorButtonVariant.Primary,
    onClick: () -> Unit,
) {
    val label = stringResource(text)
    ParlorButton(label, onClick, label, modifier.fillMaxWidth(), enabled, variant)
}

@Composable
internal fun PartyHeading(text: String) {
    Text(text, color = ParlorTheme.colors.textPrimary, style = ParlorTheme.typography.headingLarge,
        modifier = Modifier.semantics { heading() })
}

@Composable
internal fun PartyDetail(text: String) {
    Text(text, color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.bodyLarge)
}

@Composable
internal fun PartyError(text: String) {
    Text(text, color = ParlorTheme.colors.textPrimary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun PartyScaffold(
    bottomClearance: Dp = ParlorTheme.spacing.m,
    drawNavigationBarScrim: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    LibrarySurface(Modifier.fillMaxSize(), drawNavigationBarScrim = drawNavigationBarScrim) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .parlorSafeContentPadding(
                        horizontal = ParlorTheme.spacing.m,
                        top = ParlorTheme.spacing.m,
                        bottom = bottomClearance,
                    ),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                content = content,
            )
        }
    }
}

@Composable
private fun PartyLobbyHeader(
    session: ProcessPartySession,
    lobby: PublicPartyLobby?,
    info: RoomInfo,
    connected: Boolean,
    ended: Boolean,
    invite: () -> Unit,
) {
    val name = lobby?.roomName?.asBidiArgument() ?: stringResource(Res.string.party_open)
    if (session is ProcessPartySession.Host && lobby?.phase == PartyLobbyPhase.Lobby && !ended) {
        LobbyInvitation(
            info.code, info.hostDisplayName, info.roomTag, session::createInvitation,
            party = PartyBanner(name, connected, invite), linkOwnerKey = session,
        )
    } else {
        PartyHeading(name)
        val status = when {
            ended -> Res.string.party_ended
            connected -> Res.string.party_connected
            else -> Res.string.party_offline
        }
        PartyDetail(stringResource(status))
    }
}

private val FOOTER_ACTIONS = listOf(Res.string.party_rules_view, Res.string.party_leave)
private val HOST_CONTROL_ACTIONS = listOf(Res.string.party_playlist_editor, Res.string.party_change_game)
private const val SELECTED_GAME_TINT_ALPHA = 0.10f
private val GameOptionMinHeight = 52.dp
private val GameOptionCornerRadius = 14.dp
