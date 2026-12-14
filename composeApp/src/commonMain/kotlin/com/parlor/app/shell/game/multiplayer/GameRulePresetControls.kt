package com.parlor.app.shell.game.multiplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.parlor.app.resources.Res
import com.parlor.app.resources.room_game_delete_saved_rules
import com.parlor.app.resources.room_game_load_saved_rules
import com.parlor.app.resources.room_game_rules_preset_incompatible
import com.parlor.app.resources.room_game_rules_preset_write_failed
import com.parlor.app.resources.room_game_save_rules
import com.parlor.core.ids.CaseId
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.RoomMember
import com.parlor.storage.settings.SavedGameRules
import com.parlor.storage.settings.SettingsPersistenceException
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> GameRulePresetControls(
    spec: MultiplayerGameSpec<S, A, E>,
    room: LocalRoom,
    settings: SettingsStore,
    current: CaseId,
    players: Int,
    enabled: Boolean,
    onLoad: (CaseId) -> Unit,
) {
    val presets by settings.savedGameRules.collectAsState()
    val saved = presets[spec.definition.id]
    val candidate = remember(spec, current) {
        current.takeIf { id -> spec.definition.supportedPlayerCounts.any { spec.acceptsSettings(id.raw, it) } }
            ?.let { SavedGameRules(spec.version, it) }
    }
    var writing by remember(room) { mutableStateOf(false) }
    var writeFailed by remember(room) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val canEdit = enabled && !writing
    val canLoad = saved != null && saved.gameVersion == spec.version && spec.acceptsSettings(saved.caseId.raw, players)
    val write: (SavedGameRules?) -> Unit = { value ->
        if (canEdit && !writing) {
            writing = true
            writeFailed = false
            scope.launch {
                try {
                    settings.setSavedGameRules(spec.definition.id, value)
                } catch (_: SettingsPersistenceException) {
                    writeFailed = true
                } finally {
                    writing = false
                }
            }
        }
    }
    val canSave = candidate != null && candidate != saved
    RoomButton(stringResource(Res.string.room_game_save_rules), {
        if (canSave) write(checkNotNull(candidate))
    }, canEdit && canSave, secondary = true)
    if (saved != null) {
        RoomButton(stringResource(Res.string.room_game_load_saved_rules), {
            val playersNow = room.members.value.count(RoomMember::connected) + 1
            if (canLoad && spec.acceptsSettings(saved.caseId.raw, playersNow)) onLoad(saved.caseId)
        }, canEdit && canLoad && saved.caseId != current, secondary = true)
        RoomButton(stringResource(Res.string.room_game_delete_saved_rules), { write(null) }, canEdit, secondary = true)
        if (!canLoad) SavedRulesNotice(stringResource(Res.string.room_game_rules_preset_incompatible))
    }
    if (writeFailed) SavedRulesNotice(stringResource(Res.string.room_game_rules_preset_write_failed))
}

@Composable
private fun SavedRulesNotice(message: String) {
    Text(message, color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth()
            .background(ParlorTheme.colors.surfaceInset, RoundedCornerShape(ParlorTheme.radii.subtle))
            .padding(ParlorTheme.spacing.rowGap)
            .semantics { liveRegion = LiveRegionMode.Polite })
}
