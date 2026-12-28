package com.parlor.app.shell.party

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.app.permissions.rememberP2pPermissionGate
import com.parlor.app.resources.Res
import com.parlor.app.resources.party_approval_pending
import com.parlor.app.resources.party_cancel
import com.parlor.app.resources.party_code
import com.parlor.app.resources.party_code_placeholder
import com.parlor.app.resources.party_create
import com.parlor.app.resources.party_create_mode
import com.parlor.app.resources.party_entry_detail
import com.parlor.app.resources.party_invitation
import com.parlor.app.resources.party_join
import com.parlor.app.resources.party_join_mode
import com.parlor.app.resources.party_joining
import com.parlor.app.resources.party_name
import com.parlor.app.resources.party_name_placeholder
import com.parlor.app.resources.party_network_settings
import com.parlor.app.resources.party_open
import com.parlor.app.resources.party_restore_host
import com.parlor.app.resources.party_resume
import com.parlor.app.resources.party_room_name
import com.parlor.app.resources.party_room_name_placeholder
import com.parlor.app.resources.party_settings_game
import com.parlor.app.shell.game.multiplayer.RoomPass
import com.parlor.app.shell.game.multiplayer.roomGameError
import com.parlor.app.shell.profile.LocalPreferredDisplayName
import com.parlor.core.ids.PartyId
import com.parlor.core.result.Result
import com.parlor.designsystem.components.AdmissionCountdown
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorIconButtonVariant
import com.parlor.designsystem.components.ParlorTabs
import com.parlor.designsystem.components.ParlorTextField
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.networking.invitation.PartyJoinInvitation
import com.parlor.networking.room.NetError
import com.parlor.networking.room.RoomInputPolicy
import com.parlor.networking.transport.ApprovalWait
import com.parlor.networking.transport.ResumablePartySessionInfo
import com.parlor.networking.transport.RoomTransport
import com.parlor.networking.transport.needsRecoveryGuidance
import com.parlor.session.lobby.PartyGame
import com.parlor.session.lobby.ProcessPartySession
import com.parlor.session.lobby.ProcessPartySessionOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PartyEntry(
    owner: ProcessPartySessionOwner,
    transport: RoomTransport,
    titles: Map<PartyGame, String>,
    invitation: PartyJoinInvitation?,
    backRequest: Long,
    privateContentCovered: Boolean = false,
    onExit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val gate = rememberP2pPermissionGate(transport.localNetworkAccess)
    var job by remember { mutableStateOf<Job?>(null) }
    var waiting by remember { mutableStateOf(false) }
    var creating by remember(invitation) { mutableStateOf(false) }
    var problem by remember { mutableStateOf<NetError?>(null) }
    var approval by remember { mutableStateOf<ApprovalWait?>(null) }
    var saved by remember { mutableStateOf<ResumablePartySessionInfo?>(null) }
    var hosted by remember { mutableStateOf<PartyId?>(null) }
    val preferredName = LocalPreferredDisplayName.current
    var name by remember { mutableStateOf(preferredName.orEmpty()) }
    var roomName by remember { mutableStateOf("") }
    var code by remember(invitation) { mutableStateOf(invitation?.code.orEmpty()) }
    val first = titles.keys.firstOrNull()
    var selected by remember(first) { mutableStateOf(first) }
    val catalog = titles.keys.toSet()
    val displayName = RoomInputPolicy.normalizeDisplayName(name)
    val validName = RoomInputPolicy.isValidDisplayName(displayName)
    val leave = { job?.cancel(); onExit() }
    val open: (suspend () -> Result<ProcessPartySession, NetError>) -> Unit = { operation ->
        if (!waiting) {
            waiting = true
            problem = null
            job = scope.launch {
                try {
                    val result = operation()
                    if (result is Result.Failure) problem = result.error
                } finally {
                    waiting = false
                    approval = null
                }
            }
        }
    }
    var handledBack by remember { mutableStateOf(backRequest) }
    LaunchedEffect(transport) {
        saved = (transport.resumablePartySession() as? Result.Success)?.data
        hosted = (transport.resumableHostedPartyId() as? Result.Success)?.data
    }
    LaunchedEffect(backRequest) {
        if (backRequest > handledBack) {
            handledBack = backRequest
            if (!privateContentCovered) leave()
        }
    }
    if (privateContentCovered) {
        PartyPrivacyCover()
        return
    }

    val feedback: @Composable () -> Unit = {
        if (waiting) PartyJoinProgress(approval)
        problem?.let { PartyError(roomGameError(it)) }
        if (problem != null && gate.canOpenNetworkSettings && transport.localNetworkAccess.value.needsRecoveryGuidance) {
            PartyButton(Res.string.party_network_settings, variant = ParlorButtonVariant.Secondary, onClick = gate::openAppSettings)
        }
    }
    PartyScaffold {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ParlorIconButton(
                ParlorIcons.Back, stringResource(Res.string.party_cancel), leave,
                variant = ParlorIconButtonVariant.Ghost, tint = ParlorTheme.colors.textPrimary,
            )
            Box(Modifier.weight(1f)) {
                PartyHeading(stringResource(if (invitation == null) Res.string.party_open else Res.string.party_invitation))
            }
            Icon(ParlorIcons.Lantern, null, Modifier.size(48.dp)
                .background(ParlorTheme.colors.accentEmber, CircleShape).padding(10.dp),
                tint = ParlorTheme.colors.textOnAccent)
        }
        if (invitation == null) {
            ParlorTabs(
                listOf(stringResource(Res.string.party_join_mode), stringResource(Res.string.party_create_mode)),
                selectedIndex = if (creating) 1 else 0,
                enabled = !waiting,
                onSelect = {
                    creating = it == 1
                    problem = null
                },
            )
        }
        hosted?.takeIf { invitation == null }?.let { pending ->
            PartyButton(Res.string.party_restore_host, enabled = !waiting) { open { owner.restoreHostedParty(pending, catalog) } }
        }
        saved?.takeIf { invitation == null }?.let { pending ->
            PartyButton(Res.string.party_resume, enabled = !waiting) { open { owner.resume(pending, catalog) } }
        }
        if (!creating) {
            RoomPass {
                ParlorTextField(
                    value = code,
                    onValueChange = { if (!waiting && invitation == null) code = RoomInputPolicy.normalizeRoomCode(it) },
                    label = stringResource(Res.string.party_code),
                    capitalization = KeyboardCapitalization.Characters,
                    textStyle = ParlorTheme.typography.timerMedium.copy(
                        textDirection = TextDirection.Ltr,
                        textAlign = TextAlign.Center,
                        letterSpacing = 2.sp,
                    ),
                    autoCorrectEnabled = false,
                    placeholder = stringResource(Res.string.party_code_placeholder),
                )
            }
        } else {
            ParlorTextField(
                value = roomName,
                onValueChange = { if (!waiting) roomName = RoomInputPolicy.sanitizeDisplayNameInput(it) },
                label = stringResource(Res.string.party_room_name),
                placeholder = stringResource(Res.string.party_room_name_placeholder),
            )
        }
        ParlorTextField(
            value = name,
            onValueChange = { if (!waiting) name = RoomInputPolicy.sanitizeDisplayNameInput(it) },
            label = stringResource(Res.string.party_name),
            placeholder = stringResource(Res.string.party_name_placeholder),
        )
        if (!creating) {
            PartyButton(Res.string.party_join, enabled = !waiting && validName && RoomInputPolicy.isValidRoomCode(code)) {
                open { owner.join(displayName, code, catalog, invitation, onApprovalPending = { approval = it }) }
            }
        } else {
            PartyHeading(stringResource(Res.string.party_settings_game))
            PartyGameOptions(titles, selected, !waiting) { selected = it }
            PartyButton(Res.string.party_create, enabled = !waiting && validName && selected != null) {
                val initial = checkNotNull(selected)
                val label = RoomInputPolicy.normalizeDisplayName(roomName).ifBlank { null }
                open { owner.host(displayName, catalog, initial, label) }
            }
        }
        feedback()
        PartyDetail(stringResource(Res.string.party_entry_detail))
    }
}


@Composable
private fun PartyJoinProgress(approval: ApprovalWait?) {
    if (approval == null) {
        PartyDetail(stringResource(Res.string.party_joining))
    } else {
        PartyDetail(stringResource(Res.string.party_approval_pending, approval.lobby.hostDisplayName.asBidiArgument()))
        AdmissionCountdown(approval.deadline)
    }
}
