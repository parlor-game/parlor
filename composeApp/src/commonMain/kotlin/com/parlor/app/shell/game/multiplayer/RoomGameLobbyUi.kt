package com.parlor.app.shell.game.multiplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.home_players_exact_format
import com.parlor.app.resources.home_players_range_format
import com.parlor.app.resources.lobby_requests_heading
import com.parlor.app.resources.lobby_setup_heading
import com.parlor.app.resources.room_game_action_failed
import com.parlor.app.resources.room_game_approve
import com.parlor.app.resources.room_game_approve_button
import com.parlor.app.resources.room_game_cannot_start
import com.parlor.app.resources.room_game_decline
import com.parlor.app.resources.room_game_decline_button
import com.parlor.app.resources.room_game_leave
import com.parlor.app.resources.room_game_request
import com.parlor.app.resources.room_game_restore_defaults
import com.parlor.app.resources.room_game_start
import com.parlor.app.resources.room_game_wait_for_admission
import com.parlor.app.resources.room_game_wait_for_connection
import com.parlor.app.resources.room_game_wait_for_players
import com.parlor.app.resources.room_rules_title
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.core.ids.PlayerId
import com.parlor.core.result.Result
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.AdmissionCountdown
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorToastSeverity
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.actionFill
import com.parlor.designsystem.tokens.actionInk
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.PendingAdmission
import com.parlor.networking.room.RoomMember
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val LOBBY_REFLOW_FONT_SCALE = 1.5f
private const val DECLINE_ROTATION = 45f
private val ADMISSION_DECISIONS = listOf(true, false)
private val AdmissionActionShape = RoundedCornerShape(16.dp)

@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> HostRoomControls(
    spec: MultiplayerGameSpec<S, A, E>, room: LocalRoom, setup: GameHostSetupCheckpoint,
    onStart: () -> Unit, onLeave: () -> Unit, operationInFlight: Boolean, modifier: Modifier,
    settings: SettingsStore, presentation: GameCatalogPresentation? = null,
) {
    val info by room.info.collectAsState()
    val members by room.members.collectAsState()
    val pending by room.pendingAdmissions.collectAsState()
    val state by setup.state.collectAsState()
    val foregroundReady by room.foregroundReady.collectAsState()
    val connected = remember(members) { members.filter(RoomMember::connected) }
    val count = connected.size + 1
    var admitting by remember(room) { mutableStateOf(emptySet<PlayerId>()) }
    val scope = rememberCoroutineScope()
    val toast = LocalParlorToastState.current
    val failed = stringResource(Res.string.room_game_action_failed)
    val enabled = !operationInFlight && !state.starting && !state.frozen && foregroundReady
    val admissionInProgress = admitting.isNotEmpty() || pending.isNotEmpty()
    val settingsAccepted = spec.acceptsSettings(state.caseId.raw, count)
    val canStart = enabled && !admissionInProgress && settingsAccepted
    val startHint = hostStartHint(
        foregroundReady,
        admissionInProgress,
        count,
        settingsAccepted,
        spec.supportedPlayerCounts,
    )
    val feedback = state.error?.let { roomGameError(it) } ?: startHint
    val actions: @Composable () -> Unit = {
        HostLobbyActions(
            feedback = feedback,
            count = count,
            canStart = canStart,
            leaveEnabled = !operationInFlight,
            onStart = {
                val currentCount = room.members.value.count(RoomMember::connected) + 1
                if (canStart && room.foregroundReady.value && admitting.isEmpty() &&
                    room.pendingAdmissions.value.isEmpty() && spec.acceptsSettings(setup.state.value.caseId.raw, currentCount)
                ) onStart()
            },
            onLeave = onLeave,
        )
    }
    val scrollState = rememberScrollState()
    val body: @Composable () -> Unit = {
        LobbyInvitation(
            info.code, info.hostDisplayName, info.roomTag,
            createLink = room::createJoinLink, showHeading = false, linkOwnerKey = room,
        )
        PendingAdmissionsSection(
            pending = pending,
            admitting = admitting,
            enabled = enabled,
            onDecision = { playerId, approve ->
                if (enabled && playerId !in admitting) {
                    admitting = admitting + playerId
                    scope.launch {
                        try {
                            val result = if (approve) room.approveAdmission(playerId)
                                else room.rejectAdmission(playerId)
                            if (result is Result.Failure) toast.show(failed, ParlorToastSeverity.Warning)
                        } finally { admitting = admitting - playerId }
                    }
                }
            },
        )
        LobbyRoster(info.hostDisplayName, connected)
        Text(stringResource(Res.string.lobby_setup_heading), color = ParlorTheme.colors.textPrimary,
            style = ParlorTheme.typography.headingMedium, modifier = Modifier.semantics { heading() })
        spec.Settings(state.caseId, count, enabled, setup::select)
        if (spec.supportsRulePresets) {
            ParlorCard(Modifier.fillMaxWidth().padding(top = 4.dp), contentPadding = ParlorTheme.spacing.rowGap) {
                Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
                    Text(stringResource(Res.string.room_rules_title), color = ParlorTheme.colors.textPrimary,
                        style = ParlorTheme.typography.headingMedium)
                    GameRulePresetControls(spec, room, settings, state.caseId, count, enabled, setup::select)
                }
            }
        }
        if (state.caseId != spec.defaultCaseId) {
            RoomButton(
                stringResource(Res.string.room_game_restore_defaults),
                { setup.select(spec.defaultCaseId) },
                enabled,
                secondary = true,
            )
        }
    }
    LibrarySurface(modifier.fillMaxSize()) {
        val inline = LocalDensity.current.fontScale >= LOBBY_REFLOW_FONT_SCALE || maxHeight < 560.dp || maxWidth < 350.dp
        val gap = Arrangement.spacedBy(ParlorTheme.spacing.m)
        val viewport = Modifier.widthIn(max = 560.dp).fillMaxSize()
        Column(
            modifier = (if (inline) viewport.verticalScroll(scrollState) else viewport)
                .parlorSafeContentPadding(ParlorTheme.spacing.m),
            verticalArrangement = gap,
        ) {
            InvitationHeading(presentation, party = null, hostName = info.hostDisplayName)
            actions()
            if (inline) {
                body()
            } else {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState).padding(bottom = 16.dp),
                    verticalArrangement = gap,
                ) { body() }
            }
        }
    }
}

@Composable
private fun hostStartHint(
    foregroundReady: Boolean,
    admissionInProgress: Boolean,
    count: Int,
    settingsAccepted: Boolean,
    supportedPlayerCounts: IntRange,
): String? = when {
    !foregroundReady -> stringResource(Res.string.room_game_wait_for_connection)
    admissionInProgress -> stringResource(Res.string.room_game_wait_for_admission)
    count !in supportedPlayerCounts -> requiredPlayersHint(supportedPlayerCounts)
    !settingsAccepted -> stringResource(Res.string.room_game_cannot_start)
    else -> null
}

@Composable
private fun HostLobbyActions(
    feedback: String?,
    count: Int,
    canStart: Boolean,
    leaveEnabled: Boolean,
    onStart: () -> Unit,
    onLeave: () -> Unit,
) {
    if (feedback != null) {
        Text(
            feedback, color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.bodySmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    LobbyActions(
        start = { RoomButton(pluralStringResource(Res.plurals.room_game_start, count, count), onStart, canStart) },
        leave = { RoomButton(stringResource(Res.string.room_game_leave), onLeave, leaveEnabled, secondary = true) },
    )
}

@Composable
private fun PendingAdmissionsSection(
    pending: List<PendingAdmission>,
    admitting: Set<PlayerId>,
    enabled: Boolean,
    onDecision: (PlayerId, Boolean) -> Unit,
) {
    if (pending.isEmpty()) return
    Text(
        text = stringResource(Res.string.lobby_requests_heading),
        color = ParlorTheme.colors.textPrimary,
        style = ParlorTheme.typography.headingMedium,
        modifier = Modifier.semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
    )
    pending.forEach { request ->
        key(request.playerId) {
            ParlorCard(modifier = Modifier.fillMaxWidth(), contentPadding = 8.dp) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val heading: @Composable () -> Unit = {
                        Column {
                            AdmissionHeading(request.displayName)
                            AdmissionCountdown(request.approvalDeadline)
                        }
                    }
                    val available = enabled && request.playerId !in admitting
                    val act: (Boolean) -> Unit = { approve -> onDecision(request.playerId, approve) }
                    if (LocalDensity.current.fontScale >= LOBBY_REFLOW_FONT_SCALE || maxWidth < 260.dp) {
                        Column {
                            heading()
                            AdmissionActions(request.displayName, available, act)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { heading() }
                            AdmissionActions(request.displayName, available, act)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbyActions(start: @Composable () -> Unit, leave: @Composable () -> Unit) {
    val actions = remember(start, leave) { listOf(start, leave) }
    AdaptiveCardGrid(actions) { action -> action() }
}

@Composable
private fun AdmissionHeading(name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlayerAvatar(name, Modifier.size(36.dp))
        Text(
            stringResource(Res.string.room_game_request, name.asBidiArgument()),
            color = ParlorTheme.colors.textPrimary,
            style = ParlorTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun AdmissionActions(name: String, enabled: Boolean, action: (Boolean) -> Unit) {
    val colors = ParlorTheme.colors
    Row {
        for (approve in ADMISSION_DECISIONS) {
            val description = stringResource(
                if (approve) Res.string.room_game_approve else Res.string.room_game_decline, name.asBidiArgument(),
            )
            Box(
                Modifier.size(52.dp, 48.dp).libraryFocusOutline(AdmissionActionShape)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = stringResource(
                            if (approve) Res.string.room_game_approve_button else Res.string.room_game_decline_button,
                        ),
                    ) { action(approve) }
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                val filled = approve && enabled
                Icon(
                    if (approve) ParlorIcons.Check else ParlorIcons.Add, null,
                    Modifier.size(44.dp, 34.dp).background(if (filled) colors.actionFill else colors.surfaceInset, AdmissionActionShape)
                        .border(1.dp, if (filled) colors.actionFill else colors.borderElevated, AdmissionActionShape)
                        .padding(7.dp).rotate(if (approve) 0f else DECLINE_ROTATION),
                    tint = when {
                        !enabled -> colors.textTertiary
                        filled -> colors.actionInk
                        else -> colors.textPrimary
                    },
                )
            }
        }
    }
}

@Composable
private fun requiredPlayersHint(range: IntRange): String {
    val playerCount = if (range.first == range.last) {
        stringResource(Res.string.home_players_exact_format, range.first)
    } else {
        stringResource(Res.string.home_players_range_format, range.first, range.last)
    }
    return stringResource(Res.string.room_game_wait_for_players, playerCount)
}
