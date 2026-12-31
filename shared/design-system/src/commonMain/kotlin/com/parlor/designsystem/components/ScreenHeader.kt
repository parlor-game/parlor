package com.parlor.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme

/**
 * Shared navigation header. Compact titles share a row with the back chevron. At large scales,
 * the title and explanation keep the entire width below it, including at large font scales.
 * Direction-aware back icons and logical layout order follow the active app language.
 * `onBack = null` leaves a root header; interactive back always requires an accessible label.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backContentDescription: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    compact: Boolean = false,
    backEnabled: Boolean = true,
) {
    val colors = ParlorTheme.colors
    val inline = onBack != null && LocalDensity.current.fontScale < LARGE_HEADER_STACK_SCALE && trailing == null
    val titleBlock: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs)) {
            if (eyebrow != null) {
                Text(eyebrow.uppercase(), style = ParlorTheme.typography.labelMedium, color = colors.textSecondary)
            }
            Text(
                text = title,
                style = if (compact) ParlorTheme.typography.headingLarge else ParlorTheme.typography.displayMedium,
                color = colors.textPrimary,
                modifier = Modifier.fillMaxWidth().semantics { heading() },
            )
        }
    }
    Column(
        modifier = modifier.fillMaxWidth().padding(bottom = if (compact) 0.dp else ParlorTheme.spacing.m),
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
    ) {
        if (onBack != null || trailing != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    ParlorIconButton(
                        icon = ParlorIcons.Back,
                        contentDescription = requireNotNull(backContentDescription),
                        onClick = onBack,
                        enabled = backEnabled,
                        variant = ParlorIconButtonVariant.Ghost,
                        tint = colors.textPrimary,
                    )
                }
                if (inline) titleBlock() else Spacer(Modifier.weight(1f))
                trailing?.invoke()
            }
        }
        if (!inline) titleBlock()
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = if (compact) ParlorTheme.typography.bodySmall else ParlorTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
    }
}

private const val LARGE_HEADER_STACK_SCALE = 1.5f
