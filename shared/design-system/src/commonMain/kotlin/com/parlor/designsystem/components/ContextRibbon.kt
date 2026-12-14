package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme

/** Visibility/authority status shown above sensitive or host-led moments. */
enum class ParlorContextTone { Public, Private, Host }

@Composable
fun ContextRibbon(
    label: String,
    detail: String,
    tone: ParlorContextTone,
    modifier: Modifier = Modifier,
    inverted: Boolean = false,
) {
    val colors = ParlorTheme.colors
    val marker = when (tone) {
        ParlorContextTone.Public -> colors.semanticSuccess
        ParlorContextTone.Private -> colors.accentEmber
        ParlorContextTone.Host -> colors.accentBrass
    }
    val shape = RoundedCornerShape(ParlorTheme.radii.subtle)
    val background = if (inverted) colors.coverScreen else colors.surfaceInset
    val primaryText = if (inverted) colors.coverScreenTextPrimary else colors.textPrimary
    val secondaryText = if (inverted) colors.coverScreenTextSecondary else colors.textSecondary
    val border = if (inverted) {
        colors.coverScreenTextTertiary.copy(alpha = INVERTED_BORDER_ALPHA)
    } else {
        colors.borderSubtle
    }
    AdaptiveOptions(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(ParlorTheme.borders.hairline, border, shape)
            .padding(horizontal = ParlorTheme.spacing.rowGap, vertical = ParlorTheme.spacing.s)
            .semantics(mergeDescendants = true) {},
        first = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = when (tone) {
                        ParlorContextTone.Private -> ParlorIcons.Lock
                        ParlorContextTone.Host -> ParlorIcons.Wifi
                        ParlorContextTone.Public -> ParlorIcons.Eye
                    },
                    contentDescription = null,
                    tint = if (inverted) primaryText else marker,
                    modifier = Modifier.size(ParlorTheme.iconSize.m),
                )
                Text(
                    text = label,
                    style = ParlorTheme.typography.labelSmall,
                    color = primaryText,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        second = {
            Text(
                text = detail,
                style = ParlorTheme.typography.bodySmall,
                color = secondaryText,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}

private const val INVERTED_BORDER_ALPHA = 0.55f
