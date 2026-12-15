package com.parlor.app.shell.game.multiplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.lobby_player_host
import com.parlor.app.resources.lobby_player_ready
import com.parlor.app.resources.lobby_welcome_title
import com.parlor.app.resources.party_connected
import com.parlor.app.resources.party_invite_players
import com.parlor.app.resources.party_offline
import com.parlor.app.resources.room_game_code
import com.parlor.app.resources.room_game_host
import com.parlor.app.resources.room_game_local
import com.parlor.app.resources.room_game_players
import com.parlor.app.resources.room_game_wait
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InvitationQr
import com.parlor.designsystem.components.InviteToLobbyButton
import com.parlor.designsystem.components.LobbyRoomTag
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.PlayerSeat
import com.parlor.designsystem.components.RoomCodeWithCopy
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.networking.room.RoomMember
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LobbyInvitation(
    code: String,
    hostName: String,
    roomTag: String? = null,
    createLink: (suspend () -> String?)? = null,
    party: PartyBanner? = null,
    game: GameCatalogPresentation? = null,
) {
    val spacing = ParlorTheme.spacing
    val shape = RoundedCornerShape(ParlorTheme.radii.card)
    ParlorCard(
        modifier = Modifier.fillMaxWidth().border(
            ParlorTheme.borders.hairline, ParlorTheme.colors.borderAccent.copy(alpha = 0.45f), shape,
        ),
        contentPadding = spacing.m,
        bordered = false,
        hero = true,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            if (party != null) {
                PartyBannerHeading(party)
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    game?.let {
                        CatalogCover(
                            it.artwork,
                            Modifier.size(width = 62.dp, height = 40.dp).clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        EyebrowLabel(stringResource(Res.string.lobby_welcome_title))
                        Text(
                            game?.title ?: stringResource(Res.string.room_game_local),
                            color = ParlorTheme.colors.textPrimary,
                            style = ParlorTheme.typography.headingMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                }
                if (game != null) {
                    Row(
                        Modifier
                            .background(ParlorTheme.colors.surfaceHigher, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(ParlorIcons.Wifi, null, Modifier.size(16.dp), tint = ParlorTheme.colors.accentEmber)
                        Text(
                            stringResource(Res.string.room_game_local),
                            color = ParlorTheme.colors.textSecondary,
                            style = ParlorTheme.typography.labelMedium,
                        )
                    }
                }
            }
            key(code, roomTag, createLink) {
                val link by produceState<String?>(null) {
                    value = if (roomTag == null) null else createLink?.invoke()
                }
                if (party == null) {
                    InvitationCode(code, link)
                } else {
                    Column(
                        Modifier.fillMaxWidth().background(ParlorTheme.colors.surfaceInset, RoundedCornerShape(20.dp)).padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RoomCodeWithCopy(code, label = stringResource(Res.string.room_game_code), compact = true)
                        link?.let { InvitationQr(it, Modifier.size(132.dp).clip(RoundedCornerShape(8.dp))) }
                    }
                }
            }
            LobbyRoomTag(roomTag)
            if (party != null) {
                val label = stringResource(Res.string.party_invite_players)
                ParlorButton(
                    label, party.invite, label, icon = ParlorIcons.Share, enabled = party.connected,
                    modifier = Modifier.fillMaxWidth(), variant = ParlorButtonVariant.Secondary,
                )
            } else if (roomTag != null && createLink != null) {
                InviteToLobbyButton(createLink)
            }
            Text(stringResource(Res.string.room_game_host, hostName.asBidiArgument()),
                color = ParlorTheme.colors.textPrimary, style = ParlorTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.CenterHorizontally)
                    .background(ParlorTheme.colors.surfaceHigher, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp))
        }
    }
}

@Composable
private fun InvitationCode(code: String, link: String?) {
    val insetShape = RoundedCornerShape(18.dp)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(insetShape)
            .background(ParlorTheme.colors.surfaceInset)
            .border(ParlorTheme.borders.hairline, ParlorTheme.colors.borderSubtle, insetShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        val roomCode: @Composable () -> Unit = {
            RoomCodeWithCopy(code, label = stringResource(Res.string.room_game_code), compact = true)
        }
        if (link != null && maxWidth >= 290.dp && LocalDensity.current.fontScale < INVITE_STACK_SCALE) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { roomCode() }
                InvitationQr(link, Modifier.size(112.dp).clip(RoundedCornerShape(8.dp)))
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                roomCode()
                link?.let { InvitationQr(it, Modifier.size(132.dp).clip(RoundedCornerShape(8.dp))) }
            }
        }
    }
}

private const val INVITE_STACK_SCALE = 1.5f

@Composable
internal fun LobbyRoster(hostName: String, connected: List<RoomMember>) {
    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
        Text(stringResource(Res.string.room_game_players, connected.size + 1),
            color = ParlorTheme.colors.textPrimary, style = ParlorTheme.typography.headingMedium,
            modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite })
        val host = stringResource(Res.string.lobby_player_host)
        val ready = stringResource(Res.string.lobby_player_ready)
        AdaptiveCardGrid(listOf(hostName to host) + connected.map { it.displayName to ready }) { (name, status) ->
            PlayerSeat(name, status)
        }
        if (connected.isEmpty()) {
            Text(stringResource(Res.string.room_game_wait), color = ParlorTheme.colors.textSecondary,
                style = ParlorTheme.typography.bodyMedium)
        }
    }
}

internal data class PartyBanner(val name: String, val connected: Boolean, val invite: () -> Unit)

@Composable
private fun PartyBannerHeading(party: PartyBanner) {
    val colors = ParlorTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(ParlorIcons.Lantern, null,
            Modifier.size(44.dp).background(colors.accentEmber, CircleShape).padding(10.dp), tint = colors.textOnAccent)
        Column {
            EyebrowLabel(stringResource(Res.string.lobby_welcome_title))
            Text(party.name, Modifier.semantics { heading() }, color = colors.textPrimary, style = ParlorTheme.typography.headingLarge)
        }
    }
    Row(
        Modifier.background(colors.surfaceHigher, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(ParlorIcons.Wifi, null, Modifier.size(18.dp), tint = colors.accentEmber)
        Text(stringResource(if (party.connected) Res.string.party_connected else Res.string.party_offline),
            color = colors.textSecondary, style = ParlorTheme.typography.labelMedium)
    }
}
