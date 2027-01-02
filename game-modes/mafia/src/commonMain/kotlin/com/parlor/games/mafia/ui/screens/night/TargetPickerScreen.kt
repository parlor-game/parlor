package com.parlor.games.mafia.ui.screens.night

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.InPlaceBackHandler
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.PlayerSeat
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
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

@Immutable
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
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    val selectableTargetIds = remember(targets) {
        targets.filter(PickableTarget::enabled).map(PickableTarget::id)
    }
    var selected: PlayerId? by remember(selectableTargetIds) { mutableStateOf(null) }
    val validSelection = validTargetSelection(selected, targets)
    val choices = remember(allowSkip) { if (allowSkip) listOf(false, true) else listOf(true) }
    InPlaceBackHandler(selected != null) { selected = null }

    MafiaTable(
        modifier = modifier,
        night = privateSelection,
        actions = {
            AdaptiveCardGrid(
                choices,
                columns = if (compactTypography) 1 else choices.size,
            ) { confirm ->
                val label = if (confirm) submitLabel else skipLabel
                ParlorButton(
                    label = label,
                    contentDescription = label,
                    onClick = { onSubmit(if (confirm) validSelection else null) },
                    enabled = !confirm || validSelection != null,
                    variant = if (confirm) ParlorButtonVariant.Primary else ParlorButtonVariant.Secondary,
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
        PhaseCard(
            eyebrow = eyebrow,
            headline = headline,
            instructions = instructions,
            night = privateSelection,
            compactTypography = compactTypography,
        )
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
            val columns = when {
                privateSelection || compactTypography || targets.size < 3 -> 1
                targets.size == 4 -> 2
                else -> 3
            }
            val portrait = !privateSelection && targets.size >= 3 && !compactTypography
            AdaptiveCardGrid(targets, columns = columns) { target ->
                TargetRow(
                    target = target,
                    portrait = portrait,
                    compactTypography = compactTypography,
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
private fun PhaseCard(
    eyebrow: String,
    headline: String,
    instructions: String,
    night: Boolean,
    compactTypography: Boolean,
) {
    val paper = if (night) NightPhasePaper else ParlorArtwork.Moon.pigment
    val ink = if (night) NightPhaseInk else ParlorTheme.colors.textOnPaper
    Column(
        Modifier.fillMaxWidth().clip(PhaseCardShape).background(paper).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(eyebrow, color = ink, style = ParlorTheme.typography.labelMedium)
                Text(headline, color = ink, style = ParlorTheme.typography.headingLarge, modifier = Modifier.semantics { heading() })
            }
            if (!compactTypography) {
                CatalogArtworkBadge(ParlorArtwork.Moon, Modifier.size(62.dp))
            }
        }
        Text(instructions, color = ink, style = ParlorTheme.typography.bodyMedium)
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
    portrait: Boolean,
    compactTypography: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val cardRadius = ParlorTheme.radii.card
    val shape = remember(cardRadius) { RoundedCornerShape(cardRadius) }
    val borderColor = if (selected) ParlorTheme.colors.accentEmber else ParlorTheme.colors.borderSubtle
    val borderWidth = if (selected) ParlorTheme.borders.regular else ParlorTheme.borders.hairline
    val backgroundColor = if (selected) {
        ParlorTheme.colors.accentEmber.copy(alpha = SELECTED_BG_ALPHA)
    } else if (portrait) {
        ParlorTheme.colors.transparent
    } else {
        ParlorTheme.colors.surfaceElevated
    }
    val tile = Modifier
            .fillMaxWidth()
            .heightIn(min = ParlorTheme.spacing.xxl)
            .clip(shape)
            .background(backgroundColor)
            .libraryFocusOutline(shape)
            .then(if (portrait && !selected) Modifier else Modifier.border(borderWidth, borderColor, shape))
            .selectable(
                selected = selected,
                enabled = target.enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = ParlorTheme.spacing.s)
    if (portrait) {
        Column(tile, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PlayerAvatar(target.name, Modifier.size(56.dp))
                if (selected) {
                    Icon(ParlorIcons.Check, null, Modifier.align(Alignment.TopEnd).size(18.dp),
                        tint = ParlorTheme.colors.accentEmber)
                }
            }
            Text(target.name, style = ParlorTheme.typography.labelLarge, textAlign = TextAlign.Center,
                color = if (target.enabled) ParlorTheme.colors.textPrimary else ParlorTheme.colors.textSecondary)
            target.subtitle?.let { Text(it, style = ParlorTheme.typography.bodySmall, color = ParlorTheme.colors.textSecondary) }
        }
        return
    }
    Row(tile, horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s), verticalAlignment = Alignment.CenterVertically) {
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

private val PhaseCardShape = RoundedCornerShape(24.dp)
private val NightPhasePaper = Color(0xFF362C70)
private val NightPhaseInk = Color(0xFFFCFAFF)
private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
private const val SELECTED_BG_ALPHA = 0.12f
