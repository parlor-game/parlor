package com.parlor.app.shell.game.multiplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.parlor.designsystem.components.CatalogBanner
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.InvitationQr
import com.parlor.designsystem.components.InviteToLobbyButton
import com.parlor.designsystem.components.LobbyRoomTag
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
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
    showHeading: Boolean = true,
    linkOwnerKey: Any? = createLink,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showHeading) InvitationHeading(game, party, hostName)
        val link by key(code, roomTag, linkOwnerKey) {
            produceState<String?>(null) {
                value = if (roomTag == null) null else createLink?.invoke()
            }
        }
        InvitationCode(code, link)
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
    }
}

/** Matches the printed room code on the host and guest screens. */
@Composable
internal fun RoomPass(content: @Composable () -> Unit) {
    val colors = ParlorTheme.colors
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.surfaceElevated)
            .drawBehind {
                val radius = 7.dp.toPx()
                drawCircle(colors.surfaceCanvas, radius, Offset(0f, center.y))
                drawCircle(colors.surfaceCanvas, radius, Offset(size.width, center.y))
                val width = 24.dp.toPx()
                val stroke = 3.dp.toPx()
                drawRoundRect(colors.accentEmber, Offset(center.x - width / 2, 5.dp.toPx()),
                    Size(width, stroke), CornerRadius(stroke))
            }.padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun InvitationCode(code: String, link: String?) {
    RoomPass {
        InvitationDetails(code, link)
    }
}

@Composable
private fun InvitationDetails(code: String, link: String?) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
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
        val seats = remember(hostName, host, connected, ready) {
            listOf(hostName to host) + connected.map { it.displayName to ready }
        }
        AdaptiveCardGrid(seats) { (name, status) ->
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
internal fun InvitationHeading(game: GameCatalogPresentation?, party: PartyBanner?, hostName: String) {
    val colors = ParlorTheme.colors
    val connection = when {
        party == null -> Res.string.room_game_local
        party.connected -> Res.string.party_connected
        else -> Res.string.party_offline
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (game != null && party == null) {
            CatalogBanner(game.artwork, Modifier.clip(RoundedCornerShape(18.dp))) { ink ->
                Column(Modifier.padding(12.dp)) {
                    Text(stringResource(Res.string.lobby_welcome_title), color = ink, style = ParlorTheme.typography.labelSmall)
                    Text(game.title, Modifier.semantics { heading() }, color = ink, style = ParlorTheme.typography.headingLarge)
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (party != null) {
                    Icon(ParlorIcons.Lantern, null, Modifier.size(46.dp)
                        .background(colors.accentEmber, RoundedCornerShape(14.dp)).padding(10.dp), tint = colors.textOnAccent)
                }
                Column {
                    EyebrowLabel(stringResource(Res.string.lobby_welcome_title))
                    Text(
                        party?.name ?: stringResource(Res.string.room_game_local),
                        Modifier.semantics { heading() }, color = colors.textPrimary,
                        style = ParlorTheme.typography.headingLarge,
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(Res.string.room_game_host, hostName.asBidiArgument()),
                color = colors.textPrimary, style = ParlorTheme.typography.labelMedium,
                modifier = Modifier.background(colors.surfaceHigher, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
            )
            if (party != null || game != null) {
                Row(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(ParlorIcons.Wifi, null, Modifier.size(14.dp), tint = colors.accentEmber)
                    Text(stringResource(connection), color = colors.textSecondary, style = ParlorTheme.typography.bodySmall)
                }
            }
        }
    }
}
