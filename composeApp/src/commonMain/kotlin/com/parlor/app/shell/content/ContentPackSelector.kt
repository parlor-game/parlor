package com.parlor.app.shell.content

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.content_history_exhausted
import com.parlor.app.resources.content_history_failed
import com.parlor.app.resources.content_history_progress
import com.parlor.app.resources.content_history_reset
import com.parlor.app.resources.content_pack_details
import com.parlor.app.resources.content_packs_title
import com.parlor.content.pack.ContentPack
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.storage.content.ContentHistoryStore
import com.parlor.storage.settings.SettingsPersistenceException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** This surface receives only public pack labels and metadata. */
internal data class ContentPackChoice(val pack: ContentPack, val label: String)

@Composable
internal fun ContentPackSelector(
    choices: List<ContentPackChoice>,
    selectedId: String,
    history: ContentHistoryStore,
    enabled: Boolean,
    onSelect: (ContentPack) -> Unit,
) {
    val heading = stringResource(Res.string.content_packs_title)
    val selected = choices.firstOrNull { it.pack.metadata.id == selectedId }
    val spacing = ParlorTheme.spacing
    ParlorCard(cornerRadius = ParlorTheme.radii.card, contentPadding = spacing.m) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            Text(
                heading,
                Modifier.semantics { heading() },
                color = ParlorTheme.colors.textPrimary,
                style = ParlorTheme.typography.headingMedium,
            )
            if (choices.size > 1) {
                FlowRow(
                    Modifier.selectableGroup().semantics { contentDescription = heading },
                    horizontalArrangement = Arrangement.spacedBy(spacing.s),
                    verticalArrangement = Arrangement.spacedBy(spacing.s),
                ) {
                    choices.forEach { choice ->
                        val active = choice == selected
                        val colors = ParlorTheme.colors
                        val shape = RoundedCornerShape(ParlorTheme.radii.subtle)
                        Row(
                            Modifier.heightIn(min = 48.dp).libraryFocusOutline(shape).clip(shape)
                                .background(if (active) colors.accentEmber else colors.surfaceElevated)
                                .border(ParlorTheme.borders.hairline, if (active) colors.accentEmber else colors.borderElevated, shape)
                                .selectable(
                                    selected = active, enabled = enabled, role = Role.RadioButton,
                                    onClick = { onSelect(choice.pack) },
                                ).padding(spacing.s),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            if (active) Icon(ParlorIcons.Check, null, Modifier.size(ParlorTheme.iconSize.s), colors.textOnAccent)
                            Text(
                                choice.label,
                                color = if (active) colors.textOnAccent else colors.textPrimary,
                                style = ParlorTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
            selected?.let { ContentPackDetails(it, history, enabled) }
        }
    }
}

@Composable
private fun ContentPackDetails(choice: ContentPackChoice, history: ContentHistoryStore, enabled: Boolean) {
    val pack = choice.pack
    val histories by history.history.collectAsState()
    val used = pack.progress(histories[ContentHistoryStore.key(pack)].orEmpty())
    val count = pack.metadata.itemCount
    val label = stringResource(Res.string.content_pack_details, choice.label, count)
    Text(label, color = ParlorTheme.colors.textPrimary)
    if (enabled) ContentHistoryControls(pack, used, history)
}

@Composable
private fun ContentHistoryControls(pack: ContentPack, used: Int, history: ContentHistoryStore) {
    val count = pack.metadata.itemCount
    val scope = rememberCoroutineScope()
    var busy by remember(pack) { mutableStateOf(false) }
    var failed by remember(pack) { mutableStateOf(false) }
    val reset = stringResource(Res.string.content_history_reset)
    Text(
        stringResource(Res.string.content_history_progress, used, count),
        color = ParlorTheme.colors.textSecondary,
    )
    if (used == count) {
        Text(stringResource(Res.string.content_history_exhausted), color = ParlorTheme.colors.textSecondary)
    }
    ParlorButton(
        label = reset, contentDescription = reset, enabled = !busy && used > 0,
        onClick = {
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        history.reset(pack)
                        failed = false
                    } catch (_: SettingsPersistenceException) {
                        failed = true
                    } finally {
                        busy = false
                    }
                }
            }
        },
    )
    if (failed) Text(stringResource(Res.string.content_history_failed), color = ParlorTheme.colors.semanticDanger)
}

internal suspend fun ContentHistoryStore.tryRecord(pack: ContentPack, itemId: String): Boolean = try {
    record(pack, itemId)
} catch (_: SettingsPersistenceException) {
    false
}
