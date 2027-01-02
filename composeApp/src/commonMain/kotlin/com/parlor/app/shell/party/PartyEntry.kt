package com.parlor.app.shell.party

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.app.LocalDockHeight
import com.parlor.app.permissions.P2pPermissionGate
import com.parlor.app.permissions.rememberP2pPermissionGate
import com.parlor.app.resources.Res
import com.parlor.app.resources.nearby_clear
import com.parlor.app.resources.nearby_error
import com.parlor.app.resources.nearby_room
import com.parlor.app.resources.nearby_searching
import com.parlor.app.resources.nearby_update_required
import com.parlor.app.resources.party_active_room_selected
import com.parlor.app.resources.party_active_room_tap_hint
import com.parlor.app.resources.party_active_room_type_party
import com.parlor.app.resources.party_active_rooms_empty
import com.parlor.app.resources.party_active_rooms_heading
import com.parlor.app.resources.party_active_rooms_refresh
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
import com.parlor.core.ids.GameId
import com.parlor.core.ids.PartyId
import com.parlor.core.result.Result
import com.parlor.designsystem.components.AdmissionCountdown
import com.parlor.designsystem.components.ParlorActivityIndicator
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorIconButton
import com.parlor.designsystem.components.ParlorIconButtonVariant
import com.parlor.designsystem.components.ParlorTabs
import com.parlor.designsystem.components.ParlorTextField
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.networking.invitation.PartyJoinInvitation
import com.parlor.networking.room.DiscoveredRoom
import com.parlor.networking.room.DiscoveredRoomSelection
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
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource

@Suppress("LongMethod")
@Composable
internal fun PartyEntry(
    owner: ProcessPartySessionOwner,
    transport: RoomTransport,
    titles: Map<PartyGame, String>,
    invitation: PartyJoinInvitation?,
    backRequest: Long,
    privateContentCovered: Boolean = false,
    showAsMainTab: Boolean = false,
    gameTitles: Map<GameId, String> = emptyMap(),
    onJoinGameRoom: ((GameId, String, String, DiscoveredRoomSelection?) -> Unit)? = null,
    onExit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val gate = rememberP2pPermissionGate(transport.localNetworkAccess)
    val networkAccess by transport.localNetworkAccess.collectAsState()
    var job by remember { mutableStateOf<Job?>(null) }
    var waiting by remember { mutableStateOf(false) }
    var creating by remember(invitation) { mutableStateOf(false) }
    var problem by remember { mutableStateOf<NetError?>(null) }
    var approval by remember { mutableStateOf<ApprovalWait?>(null) }
    var saved by remember { mutableStateOf<ResumablePartySessionInfo?>(null) }
    var hosted by remember { mutableStateOf<PartyId?>(null) }
    var recoveryRefresh by remember { mutableIntStateOf(0) }
    var selectedRoom by remember(invitation) { mutableStateOf<DiscoveredRoom?>(null) }
    var pendingCodeFocus by remember(invitation) { mutableStateOf(false) }
    val preferredName = LocalPreferredDisplayName.current
    val nameState = remember { mutableStateOf(preferredName.orEmpty()) }
    val roomNameState = remember { mutableStateOf("") }
    val codeState = remember(invitation) { mutableStateOf(invitation?.code.orEmpty()) }
    var selected by remember { mutableStateOf(titles.keys.firstOrNull()) }
    val effectiveSelected = selected?.takeIf { it in titles } ?: titles.keys.firstOrNull()
    val catalog = remember(titles) { titles.keys.toSet() }
    val codeFocusRequester = remember { FocusRequester() }
    val leave = { job?.cancel(); onExit() }
    val open: (suspend () -> Result<ProcessPartySession, NetError>) -> Unit = { operation ->
        if (!waiting) {
            waiting = true
            problem = null
            job = scope.launch {
                try {
                    val result = operation()
                    if (result is Result.Failure) {
                        problem = result.error
                        recoveryRefresh++
                    }
                } finally {
                    waiting = false
                    approval = null
                }
            }
        }
    }
    var handledBack by remember { mutableStateOf(backRequest) }
    LaunchedEffect(transport, privateContentCovered, recoveryRefresh) {
        if (!privateContentCovered) {
            saved = (transport.resumablePartySession() as? Result.Success)?.data
            hosted = (transport.resumableHostedPartyId() as? Result.Success)?.data
        }
    }
    LaunchedEffect(backRequest) {
        if (backRequest > handledBack) {
            handledBack = backRequest
            if (!privateContentCovered) leave()
        }
    }
    LaunchedEffect(pendingCodeFocus, creating, privateContentCovered) {
        if (pendingCodeFocus && !creating && !privateContentCovered) {
            pendingCodeFocus = false
            codeFocusRequester.requestFocus()
        }
    }
    if (privateContentCovered) {
        PartyPrivacyCover()
        return
    }

    val isMainTab = showAsMainTab && invitation == null
    val bottomClearance = if (isMainTab) LocalDockHeight.current else ParlorTheme.spacing.m
    PartyScaffold(bottomClearance = bottomClearance, drawNavigationBarScrim = !isMainTab) {
        PartyEntryHeader(
            showBack = !isMainTab,
            title = stringResource(if (invitation == null) Res.string.party_open else Res.string.party_invitation),
            onBack = leave,
        )
        if (invitation == null && transport.capability.supportsDiscovery) {
            ActiveLocalRoomsSection(
                transport = transport,
                gameTitles = gameTitles,
                selectedRoom = selectedRoom,
                enabled = !waiting,
                gate = gate,
                needsNetworkRecovery = networkAccess.needsRecoveryGuidance,
                onSelectRoom = { room ->
                    selectedRoom = room
                    creating = false
                    problem = null
                    pendingCodeFocus = true
                },
            )
        }
        if (invitation == null) {
            PartyModeTabs(creating = creating, waiting = waiting) { isCreating ->
                creating = isCreating
                if (isCreating) {
                    selectedRoom = null
                    pendingCodeFocus = false
                }
                problem = null
            }
            PartyResumableActions(
                hosted = hosted,
                saved = saved,
                waiting = waiting,
                onRestoreHost = { pending -> open { owner.restoreHostedParty(pending, catalog) } },
                onResumeSaved = { pending -> open { owner.resume(pending, catalog) } },
            )
        }
        if (!creating) {
            PartyJoinCodeCard(
                codeState = codeState,
                editable = !waiting && invitation == null,
                selectedRoom = selectedRoom,
                gameTitles = gameTitles,
                focusRequester = codeFocusRequester,
                onClearSelection = { selectedRoom = null },
            )
        } else {
            PartyRoomNameInput(roomNameState = roomNameState, editable = !waiting)
        }
        PartyDisplayNameInput(nameState = nameState, editable = !waiting)
        if (creating) {
            PartyHeading(stringResource(Res.string.party_settings_game))
            PartyGameOptions(titles, effectiveSelected, !waiting) { selected = it }
        }
        PartyPrimaryEntryAction(
            creating = creating,
            waiting = waiting,
            nameState = nameState,
            codeState = codeState,
            hasSelectedGame = effectiveSelected != null,
            onJoin = {
                submitPartyJoin(
                    rawName = nameState.value,
                    code = codeState.value,
                    selectedRoom = selectedRoom,
                    invitation = invitation,
                    catalog = catalog,
                    owner = owner,
                    onJoinGameRoom = onJoinGameRoom,
                    onApprovalPending = { approval = it },
                    open = open,
                )
            },
            onCreate = {
                submitPartyCreate(
                    rawName = nameState.value,
                    rawRoomName = roomNameState.value,
                    initial = effectiveSelected,
                    catalog = catalog,
                    owner = owner,
                    open = open,
                )
            },
        )
        PartyEntryFeedback(
            waiting = waiting,
            approval = approval,
            problem = problem,
            canOpenNetworkSettings = gate.canOpenNetworkSettings && networkAccess.needsRecoveryGuidance,
            onOpenNetworkSettings = gate::openAppSettings,
        )
        PartyDetail(stringResource(Res.string.party_entry_detail))
    }
}

private fun submitPartyJoin(
    rawName: String,
    code: String,
    selectedRoom: DiscoveredRoom?,
    invitation: PartyJoinInvitation?,
    catalog: Set<PartyGame>,
    owner: ProcessPartySessionOwner,
    onJoinGameRoom: ((GameId, String, String, DiscoveredRoomSelection?) -> Unit)?,
    onApprovalPending: (ApprovalWait) -> Unit,
    open: (suspend () -> Result<ProcessPartySession, NetError>) -> Unit,
) {
    val displayName = RoomInputPolicy.normalizeDisplayName(rawName)
    if (!RoomInputPolicy.isValidDisplayName(displayName) || !RoomInputPolicy.isValidRoomCode(code)) {
        return
    }
    val targetGameId = selectedRoom?.gameId
    if (targetGameId != null && onJoinGameRoom != null) {
        onJoinGameRoom(targetGameId, displayName, code, selectedRoom.selection)
    } else {
        open {
            owner.join(
                displayName = displayName,
                code = code,
                games = catalog,
                invitation = invitation,
                discoveredRoom = selectedRoom?.selection,
                onApprovalPending = onApprovalPending,
            )
        }
    }
}

private fun submitPartyCreate(
    rawName: String,
    rawRoomName: String,
    initial: PartyGame?,
    catalog: Set<PartyGame>,
    owner: ProcessPartySessionOwner,
    open: (suspend () -> Result<ProcessPartySession, NetError>) -> Unit,
) {
    val displayName = RoomInputPolicy.normalizeDisplayName(rawName)
    if (!RoomInputPolicy.isValidDisplayName(displayName) || initial == null) return
    val label = RoomInputPolicy.normalizeDisplayName(rawRoomName).ifBlank { null }
    open { owner.host(displayName, catalog, initial, label) }
}

@Composable
private fun PartyRoomNameInput(
    roomNameState: MutableState<String>,
    editable: Boolean,
) {
    ParlorTextField(
        value = roomNameState.value,
        onValueChange = { if (editable) roomNameState.value = RoomInputPolicy.sanitizeDisplayNameInput(it) },
        label = stringResource(Res.string.party_room_name),
        placeholder = stringResource(Res.string.party_room_name_placeholder),
    )
}

@Composable
private fun PartyDisplayNameInput(
    nameState: MutableState<String>,
    editable: Boolean,
) {
    ParlorTextField(
        value = nameState.value,
        onValueChange = { if (editable) nameState.value = RoomInputPolicy.sanitizeDisplayNameInput(it) },
        label = stringResource(Res.string.party_name),
        placeholder = stringResource(Res.string.party_name_placeholder),
    )
}

@Composable
private fun PartyModeTabs(
    creating: Boolean,
    waiting: Boolean,
    onSelectCreating: (Boolean) -> Unit,
) {
    val joinLabel = stringResource(Res.string.party_join_mode)
    val createLabel = stringResource(Res.string.party_create_mode)
    val tabs = remember(joinLabel, createLabel) { listOf(joinLabel, createLabel) }
    ParlorTabs(
        tabs,
        selectedIndex = if (creating) 1 else 0,
        enabled = !waiting,
        onSelect = { onSelectCreating(it == 1) },
    )
}

@Composable
private fun PartyResumableActions(
    hosted: PartyId?,
    saved: ResumablePartySessionInfo?,
    waiting: Boolean,
    onRestoreHost: (PartyId) -> Unit,
    onResumeSaved: (ResumablePartySessionInfo) -> Unit,
) {
    hosted?.let { pending ->
        PartyButton(Res.string.party_restore_host, enabled = !waiting) { onRestoreHost(pending) }
    }
    saved?.let { pending ->
        PartyButton(Res.string.party_resume, enabled = !waiting) { onResumeSaved(pending) }
    }
}

@Composable
private fun PartyPrimaryEntryAction(
    creating: Boolean,
    waiting: Boolean,
    nameState: MutableState<String>,
    codeState: MutableState<String>,
    hasSelectedGame: Boolean,
    onJoin: () -> Unit,
    onCreate: () -> Unit,
) {
    val validName = RoomInputPolicy.isValidDisplayName(RoomInputPolicy.normalizeDisplayName(nameState.value))
    if (!creating) {
        PartyButton(
            Res.string.party_join,
            enabled = !waiting && validName && RoomInputPolicy.isValidRoomCode(codeState.value),
            onClick = onJoin,
        )
    } else {
        PartyButton(
            Res.string.party_create,
            enabled = !waiting && validName && hasSelectedGame,
            onClick = onCreate,
        )
    }
}

@Composable
private fun PartyEntryHeader(
    showBack: Boolean,
    title: String,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
    ) {
        if (showBack) {
            ParlorIconButton(
                icon = ParlorIcons.Back,
                contentDescription = stringResource(Res.string.party_cancel),
                onClick = onBack,
                variant = ParlorIconButtonVariant.Ghost,
                tint = ParlorTheme.colors.textPrimary,
            )
        }
        Box(Modifier.weight(1f)) {
            PartyHeading(title)
        }
        Icon(
            imageVector = ParlorIcons.Lantern,
            contentDescription = null,
            modifier = Modifier
                .size(ParlorTheme.spacing.xxl)
                .background(ParlorTheme.colors.accentEmber, CircleShape)
                .padding(PartyBadgePadding),
            tint = ParlorTheme.colors.textOnAccent,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun ActiveLocalRoomsSection(
    transport: RoomTransport,
    gameTitles: Map<GameId, String>,
    selectedRoom: DiscoveredRoom?,
    enabled: Boolean,
    gate: P2pPermissionGate,
    needsNetworkRecovery: Boolean,
    onSelectRoom: (DiscoveredRoom) -> Unit,
) {
    var scanAttempt by remember(transport) { mutableIntStateOf(0) }
    var scanning by remember(transport) { mutableStateOf(true) }
    var observed by remember(transport) { mutableStateOf<Result<List<DiscoveredRoom>, NetError>?>(null) }

    LaunchedEffect(transport, scanAttempt) {
        scanning = true
        observed = null
        withTimeoutOrNull(ACTIVE_ROOMS_SCAN_LIMIT_MS) {
            transport.discoverActiveRooms().collect { result ->
                observed = result
            }
        }
        scanning = false
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(Res.string.party_active_rooms_heading),
                style = ParlorTheme.typography.headingMedium,
                color = ParlorTheme.colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (scanning) {
                ParlorActivityIndicator(Modifier.size(ParlorTheme.iconSize.m))
            } else {
                val refreshLabel = stringResource(Res.string.party_active_rooms_refresh)
                ParlorButton(
                    label = refreshLabel,
                    onClick = { scanAttempt++ },
                    contentDescription = refreshLabel,
                    enabled = enabled,
                    variant = ParlorButtonVariant.Ghost,
                )
            }
        }

        when (val result = observed) {
            null -> ActiveRoomsStatusRow(stringResource(Res.string.nearby_searching), busy = true)
            is Result.Failure -> {
                val message = stringResource(
                    if (result.error == NetError.IncompatibleProtocol) {
                        Res.string.nearby_update_required
                    } else {
                        Res.string.nearby_error
                    },
                )
                ActiveRoomsStatusRow(message)
            }
            is Result.Success -> {
                val rooms = remember(result) { result.data.filter { !it.roomTag.isNullOrBlank() } }
                if (rooms.isEmpty()) {
                    ActiveRoomsStatusRow(
                        if (scanning) {
                            stringResource(Res.string.nearby_searching)
                        } else {
                            stringResource(Res.string.party_active_rooms_empty)
                        },
                        busy = scanning,
                    )
                } else {
                    rooms.forEach { room ->
                        key(room.selection ?: room.roomTag ?: room) {
                            ActiveRoomRow(
                                room = room,
                                roomType = activeRoomTypeLabel(room, gameTitles),
                                selected = room.selection != null && room.selection == selectedRoom?.selection,
                                enabled = enabled,
                                onClick = { onSelectRoom(room) },
                            )
                        }
                    }
                }
            }
        }

        if (needsNetworkRecovery && gate.canOpenNetworkSettings) {
            PartyButton(
                Res.string.party_network_settings,
                variant = ParlorButtonVariant.Secondary,
                onClick = gate::openAppSettings,
            )
        }
    }
}

@Composable
private fun ActiveRoomRow(
    room: DiscoveredRoom,
    roomType: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val tag = room.roomTag.orEmpty()
    val roomLabel = stringResource(Res.string.nearby_room, tag.asBidiArgument())
    val hint = stringResource(Res.string.party_active_room_tap_hint)
    val shape = RoundedCornerShape(ParlorTheme.radii.card)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.surfaceHero else colors.surfaceElevated)
            .border(
                width = if (selected) ParlorTheme.borders.regular else ParlorTheme.borders.hairline,
                color = if (selected) colors.accentEmber else colors.borderSubtle,
                shape = shape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$roomLabel · $roomType · $hint" }
            .padding(horizontal = ParlorTheme.spacing.m, vertical = ParlorTheme.spacing.rowGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.rowGap),
    ) {
        Box(
            modifier = Modifier
                .size(ActiveRoomBadgeSize)
                .clip(CircleShape)
                .background(if (selected) colors.accentEmber else colors.surfaceHigher),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (room.gameId == null) ParlorIcons.Lantern else ParlorIcons.Wifi,
                contentDescription = null,
                tint = if (selected) colors.textOnAccent else colors.accentEmber,
                modifier = Modifier.size(ParlorTheme.iconSize.m),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xxs),
        ) {
            Text(
                text = roomLabel,
                style = ParlorTheme.typography.labelLarge,
                color = colors.textPrimary,
            )
            Text(
                text = "$roomType · $hint",
                style = ParlorTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Icon(
            imageVector = if (selected) ParlorIcons.Check else ParlorIcons.ChevronNext,
            contentDescription = null,
            tint = if (selected) colors.accentEmber else colors.textTertiary,
            modifier = Modifier.size(ParlorTheme.iconSize.m),
        )
    }
}

@Composable
private fun ActiveRoomsStatusRow(message: String, busy: Boolean = false) {
    val colors = ParlorTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceInset, RoundedCornerShape(ParlorTheme.radii.card))
            .padding(ParlorTheme.spacing.rowGap)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) ParlorActivityIndicator(Modifier.size(ParlorTheme.iconSize.m))
        Text(message, color = colors.textSecondary, style = ParlorTheme.typography.bodyMedium)
    }
}

@Composable
private fun PartyJoinCodeCard(
    codeState: MutableState<String>,
    editable: Boolean,
    selectedRoom: DiscoveredRoom?,
    gameTitles: Map<GameId, String>,
    focusRequester: FocusRequester,
    onClearSelection: () -> Unit,
) {
    RoomPass {
        if (selectedRoom != null) {
            val tag = selectedRoom.roomTag.orEmpty()
            val roomLabel = stringResource(Res.string.nearby_room, tag.asBidiArgument())
            val typeLabel = activeRoomTypeLabel(selectedRoom, gameTitles)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
            ) {
                Text(
                    text = stringResource(
                        Res.string.party_active_room_selected,
                        roomLabel.asBidiArgument(),
                        typeLabel.asBidiArgument(),
                    ),
                    style = ParlorTheme.typography.labelMedium,
                    color = ParlorTheme.colors.accentEmber,
                    modifier = Modifier.weight(1f),
                )
                val clearLabel = stringResource(Res.string.nearby_clear)
                ParlorButton(
                    label = clearLabel,
                    onClick = onClearSelection,
                    contentDescription = clearLabel,
                    variant = ParlorButtonVariant.Ghost,
                )
            }
        }
        ParlorTextField(
            value = codeState.value,
            onValueChange = { if (editable) codeState.value = RoomInputPolicy.normalizeRoomCode(it) },
            label = stringResource(Res.string.party_code),
            modifier = Modifier.focusRequester(focusRequester),
            capitalization = KeyboardCapitalization.Characters,
            textStyle = ParlorTheme.typography.timerMedium.copy(
                textDirection = TextDirection.Ltr,
                textAlign = TextAlign.Center,
                letterSpacing = PartyCodeLetterSpacing,
            ),
            autoCorrectEnabled = false,
            placeholder = stringResource(Res.string.party_code_placeholder),
        )
    }
}

@Composable
private fun activeRoomTypeLabel(room: DiscoveredRoom, gameTitles: Map<GameId, String>): String =
    room.gameId?.let { gameTitles[it] } ?: stringResource(Res.string.party_active_room_type_party)

@Composable
private fun PartyEntryFeedback(
    waiting: Boolean,
    approval: ApprovalWait?,
    problem: NetError?,
    canOpenNetworkSettings: Boolean,
    onOpenNetworkSettings: () -> Unit,
) {
    if (waiting) PartyJoinProgress(approval)
    problem?.let { PartyError(roomGameError(it)) }
    if (problem != null && canOpenNetworkSettings) {
        PartyButton(
            Res.string.party_network_settings,
            variant = ParlorButtonVariant.Secondary,
            onClick = onOpenNetworkSettings,
        )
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

private const val ACTIVE_ROOMS_SCAN_LIMIT_MS = 120_000L
private val PartyBadgePadding = 10.dp
private val ActiveRoomBadgeSize = 40.dp
private val PartyCodeLetterSpacing = 2.sp
