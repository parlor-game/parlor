package com.parlor.games.mafia.ui.screens.night

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.PlayerSeat
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.discussion_alive_card
import com.parlor.games.mafia.resources.discussion_dead_card
import com.parlor.games.mafia.resources.private_do_not_pass
import com.parlor.games.mafia.resources.private_screen_label
import com.parlor.games.mafia.resources.vote_public_detail
import com.parlor.games.mafia.resources.vote_public_label
import com.parlor.games.mafia.ui.components.MafiaTable
import org.jetbrains.compose.resources.stringResource

data class PickableTarget(
    val id: PlayerId,
    val name: String,
    val subtitle: String? = null,
    val enabled: Boolean = true,
)

/**
 * Generic target picker used by Mafia kill, Doctor protect, Detective inspect,
 * and Civilian suspicion screens. Caller passes a list of [PickableTarget]s
 * and is invoked with the chosen id (or `null` if [allowSkip]).
 */
@Composable
fun TargetPickerScreen(
    eyebrow: String,
    headline: String,
    instructions: String,
    targets: List<PickableTarget>,
    submitLabel: String,
    onSubmit: (PlayerId?) -> Unit,
    modifier: Modifier = Modifier,
    allowSkip: Boolean = false,
    skipLabel: String,
    footer: @Composable (() -> Unit)? = null,
    privateSelection: Boolean = true,
    eliminated: List<String> = emptyList(),
) {
    val selectableTargetIds = targets.filter(PickableTarget::enabled).map(PickableTarget::id)
    var selected: PlayerId? by remember(selectableTargetIds) { mutableStateOf(null) }
    val validSelection = validTargetSelection(selected, targets)
    InPlaceBackHandler(selected != null) { selected = null }

    MafiaTable(
        modifier = modifier,
        night = privateSelection,
        actions = {
            ParlorButton(
                label = submitLabel,
                contentDescription = submitLabel,
                onClick = { onSubmit(validSelection) },
                enabled = validSelection != null,
                modifier = Modifier.fillMaxWidth(),
            )
            if (allowSkip) {
                ParlorButton(
                    label = skipLabel,
                    contentDescription = skipLabel,
                    onClick = { onSubmit(null) },
                    variant = ParlorButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) {
        if (privateSelection) {
            ContextRibbon(
                label = stringResource(Res.string.private_screen_label),
                detail = stringResource(Res.string.private_do_not_pass),
                tone = ParlorContextTone.Private,
            )
        }
        PhaseCard(eyebrow, headline, instructions, night = privateSelection)
        if (!privateSelection) {
            ContextRibbon(
                label = stringResource(Res.string.vote_public_label),
                detail = stringResource(Res.string.vote_public_detail),
                tone = ParlorContextTone.Public,
            )
        }
        footer?.invoke()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        ) {
            if (!privateSelection) Text(stringResource(Res.string.discussion_alive_card),
                color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.labelMedium)
            AdaptiveCardGrid(targets, columns = if (privateSelection) 1 else 2) { target ->
                TargetRow(
                    target = target,
                    selected = target.id == validSelection,
                    onClick = { selected = target.id },
                )
            }
        }
        if (eliminated.isNotEmpty()) {
            val out = stringResource(Res.string.discussion_dead_card)
            Text(out, color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.labelMedium)
            AdaptiveCardGrid(eliminated) { name -> PlayerSeat(name, out) }
        }
    }
}

@Composable
private fun PhaseCard(eyebrow: String, headline: String, instructions: String, night: Boolean) {
    val paper = if (night) Color(0xFF302D55) else Color(0xFFF1DAB0)
    val ink = if (night) Color(0xFFFFFAFF) else Color(0xFF372A1E)
    val accent = if (night) Color(0xFFD1C6FF) else Color(0xFF794909)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(paper)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(eyebrow, color = accent, style = ParlorTheme.typography.labelLarge)
            Text(headline, color = ink, style = ParlorTheme.typography.headingLarge, modifier = Modifier.semantics { heading() })
            Text(instructions, color = ink, style = ParlorTheme.typography.bodyMedium)
        }
        Canvas(Modifier.fillMaxWidth().height(28.dp).clearAndSetSemantics {}) {
            val h = size.height
            drawCircle(accent, h * .52f, Offset(size.width * .82f, h * .70f))
            if (night) drawCircle(paper, h * .44f, Offset(size.width * .82f + h * .22f, h * .52f))
            val skyline = if (night) Color(0xFF201E3C) else Color(0xFFD8B57D)
            repeat(23) { index ->
                val w = size.width / 23
                val top = h * (.40f + (index * 7 % 11) * .05f)
                drawRect(skyline, Offset(index * w, top), Size(w + 1, h - top))
            }
        }
    }
}

/** A removed or newly-disabled target can never reach the submit callback. */
internal fun validTargetSelection(
    selected: PlayerId?,
    targets: List<PickableTarget>,
): PlayerId? = selected?.takeIf { selectedId ->
    targets.any { target -> target.id == selectedId && target.enabled }
}

@Composable
private fun TargetRow(
    target: PickableTarget,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(ParlorTheme.radii.card)
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    val borderColor = if (selected) ParlorTheme.colors.accentEmber else ParlorTheme.colors.borderSubtle
    val borderWidth = if (selected) ParlorTheme.borders.regular else ParlorTheme.borders.hairline
    val backgroundColor = if (selected) {
        ParlorTheme.colors.accentEmber.copy(alpha = SELECTED_BG_ALPHA)
    } else {
        ParlorTheme.colors.surfaceElevated
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ParlorTheme.spacing.xxl)
            .clip(shape)
            .background(backgroundColor)
            .libraryFocusOutline(shape)
            .border(borderWidth, borderColor, shape)
            .selectable(
                selected = selected,
                enabled = target.enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = ParlorTheme.spacing.s),
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!compactTypography) {
            PlayerAvatar(target.name, Modifier.size(30.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
        ) {
            Text(
                text = target.name,
                style = ParlorTheme.typography.bodyMedium,
                color = if (target.enabled) ParlorTheme.colors.textPrimary else ParlorTheme.colors.textSecondary,
            )
            target.subtitle?.let {
                Text(
                    text = it,
                    style = ParlorTheme.typography.bodySmall,
                    color = ParlorTheme.colors.textSecondary,
                )
            }
        }
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = target.enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = ParlorTheme.colors.accentEmber,
                unselectedColor = ParlorTheme.colors.textSecondary,
            ),
        )
    }
}

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
private const val SELECTED_BG_ALPHA = 0.12f
