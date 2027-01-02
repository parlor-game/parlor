package com.parlor.app.shell.content

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalDensity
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
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.storage.content.ContentHistoryStore
import com.parlor.storage.settings.SettingsPersistenceException
import kotlinx.coroutines.CancellationException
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
    ParlorCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = ParlorTheme.radii.card,
        contentPadding = spacing.s,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Text(
                heading,
                Modifier.semantics { heading() },
                color = ParlorTheme.colors.textPrimary,
                style = ParlorTheme.typography.labelLarge,
            )
            if (choices.size > 1) {
                FlowRow(
                    Modifier.selectableGroup().semantics { contentDescription = heading },
                    horizontalArrangement = Arrangement.spacedBy(PackChipGap),
                    verticalArrangement = Arrangement.spacedBy(PackChipGap),
                ) {
                    choices.forEach { choice ->
                        ContentPackChip(
                            label = choice.label,
                            selected = choice == selected,
                            enabled = enabled,
                            onClick = { onSelect(choice.pack) },
                        )
                    }
                }
            }
            selected?.let { ContentPackDetails(it, history, enabled) }
        }
    }
}

@Composable
private fun ContentPackChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    val shape = RoundedCornerShape(ParlorTheme.radii.subtle)
    Row(
        modifier = Modifier
            .heightIn(min = spacing.xxl)
            .clip(shape)
            .libraryFocusOutline(shape)
            .background(
                if (selected) colors.accentEmber.copy(alpha = SELECTED_PACK_CHIP_ALPHA)
                else colors.surfaceHigher,
            )
            .border(
                width = ParlorTheme.borders.hairline,
                color = if (selected) colors.accentEmber else colors.borderSubtle,
                shape = shape,
            )
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = spacing.m, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(PackChipGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Icon(
                imageVector = ParlorIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(PackChipCheckSize),
                tint = colors.accentEmber,
            )
        }
        Text(
            text = label,
            color = if (selected) colors.accentEmber else colors.textPrimary,
            style = ParlorTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun ContentPackDetails(choice: ContentPackChoice, history: ContentHistoryStore, enabled: Boolean) {
    val pack = choice.pack
    val histories by history.history.collectAsState()
    val used = pack.progress(histories[ContentHistoryStore.key(pack)].orEmpty())
    val count = pack.metadata.itemCount
    val label = stringResource(Res.string.content_pack_details, choice.label, count)
    if (enabled) {
        ContentHistoryControls(pack, label, used, history)
    } else {
        Text(label, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textPrimary)
    }
}

@Composable
private fun ContentHistoryControls(
    pack: ContentPack,
    detailsLabel: String,
    used: Int,
    history: ContentHistoryStore,
) {
    val count = pack.metadata.itemCount
    val scope = rememberCoroutineScope()
    var busy by remember(pack) { mutableStateOf(false) }
    var failed by remember(pack) { mutableStateOf(false) }
    val reset = stringResource(Res.string.content_history_reset)
    val progress = stringResource(Res.string.content_history_progress, used, count)
    val spacing = ParlorTheme.spacing
    val onReset = {
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    history.reset(pack)
                    failed = false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: SettingsPersistenceException) {
                    failed = true
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    failed = true
                } finally {
                    busy = false
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sideBySide = maxWidth / LocalDensity.current.fontScale >= CompactResetRowMinWidth
        if (sideBySide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    Text(detailsLabel, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textPrimary)
                    Text(progress, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textSecondary)
                }
                CompactResetButton(label = reset, enabled = !busy && used > 0, onClick = onReset)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(detailsLabel, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textPrimary)
                Text(progress, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textSecondary)
                CompactResetButton(
                    label = reset,
                    enabled = !busy && used > 0,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onReset,
                )
            }
        }
    }
    if (used == count) {
        Text(
            stringResource(Res.string.content_history_exhausted),
            style = ParlorTheme.typography.bodySmall,
            color = ParlorTheme.colors.textSecondary,
        )
    }
    if (failed) {
        Text(
            stringResource(Res.string.content_history_failed),
            style = ParlorTheme.typography.bodySmall,
            color = ParlorTheme.colors.semanticDanger,
        )
    }
}

@Composable
private fun CompactResetButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(ParlorTheme.radii.subtle)
    val container = if (enabled) colors.surfaceElevated else colors.transparent
    val borderColor = if (enabled) colors.borderElevated else colors.borderSubtle
    val textColor = if (enabled) colors.textPrimary else colors.textTertiary
    Box(
        modifier = modifier
            .heightIn(min = ParlorTheme.spacing.xxl)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(container)
                .border(ParlorTheme.borders.hairline, borderColor, shape)
                .padding(horizontal = ParlorTheme.spacing.rowGap, vertical = ParlorTheme.spacing.s),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = ParlorTheme.typography.labelMedium,
                color = textColor,
            )
        }
    }
}

internal suspend fun ContentHistoryStore.tryRecord(pack: ContentPack, itemId: String): Boolean = try {
    record(pack, itemId)
} catch (_: SettingsPersistenceException) {
    false
}

private const val SELECTED_PACK_CHIP_ALPHA = 0.14f
private val PackChipGap = 6.dp
private val PackChipCheckSize = 14.dp
private val CompactResetRowMinWidth = 300.dp
