@file:Suppress("LongParameterList")

package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme

/** Shared solid surface for catalog tiles, room seats and settings sections. */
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
    val shape = if (cornerRadius == DefaultCardCornerRadius) {
        DefaultCardShape
    } else {
        remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    }
    val fill = if (hero) {
        colors.accentEmber.copy(alpha = HERO_WASH_ALPHA).compositeOver(colors.surfaceElevated)
    } else {
        colors.surfaceElevated
    }
    val edge = when {
        !bordered -> Modifier
        hero -> Modifier.border(ParlorTheme.borders.regular, colors.accentEmber, shape)
        else -> Modifier.border(ParlorTheme.borders.hairline, colors.borderSubtle, shape)
    }
    Box(modifier.clip(shape).background(fill).then(edge).padding(contentPadding)) {
        content()
    }
}

private const val HERO_WASH_ALPHA = 0.07f
private val DefaultCardCornerRadius = 18.dp
private val DefaultCardShape = RoundedCornerShape(DefaultCardCornerRadius)
