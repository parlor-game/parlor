@file:Suppress("LongParameterList")

package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme

/** Raised paper surface shared by catalog boxes, room seats and settings sections. */
@Composable
fun ParlorCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = ParlorTheme.radii.card,
    contentPadding: Dp = ParlorTheme.spacing.xl,
    hero: Boolean = false,
    bordered: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = ParlorTheme.colors
    val surfaceColor = if (hero) colors.surfaceHero else colors.surfaceElevated
    val edge = if (hero) colors.borderAccent.copy(alpha = HERO_BORDER_ALPHA) else colors.borderElevated
    val rim = Brush.linearGradient(listOf(edge, colors.borderSubtle, if (hero) edge else colors.borderSubtle))
    val stock = Brush.linearGradient(listOf(surfaceColor, colors.surfaceElevated))
    val shape = RoundedCornerShape(cornerRadius)

    val base = modifier
        .shadow(if (bordered) 2.dp else 0.dp, shape)
        .clip(shape)
        .background(stock)

    val withBorder = if (bordered) {
        base.border(width = ParlorTheme.borders.hairline, brush = rim, shape = shape)
    } else {
        base
    }

    Box(modifier = withBorder) {
        Box(modifier = Modifier.padding(contentPadding)) { content() }
    }
}

private const val HERO_BORDER_ALPHA = 0.48f
