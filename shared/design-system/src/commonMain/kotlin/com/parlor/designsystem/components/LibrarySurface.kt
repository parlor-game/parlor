package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.LayoutDirection
import com.parlor.designsystem.theme.LocalParlorColors
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.isLight
import com.parlor.designsystem.tokens.neonShell

/** Shared catalog surface with a softly lit header and the normal shell palette. */
@Composable
fun LibrarySurface(modifier: Modifier, litHeader: Boolean = true, content: @Composable BoxWithConstraintsScope.() -> Unit) {
    val colors = ParlorTheme.colors.neonShell
    val topWash = if (litHeader) {
        colors.surfaceHero.copy(alpha = if (colors.isLight) 1f else DARK_HEADER_WASH_ALPHA)
    } else {
        colors.surfaceHero.copy(alpha = QUIET_HEADER_WASH_ALPHA)
    }
    val background = Brush.verticalGradient(
        0f to topWash,
        HEADER_WASH_STOP to colors.surfaceCanvas,
        1f to colors.surfaceCanvas,
    )
    BoxWithConstraints(
        modifier.background(colors.surfaceCanvas).background(background).drawBehind {
            val origin = Offset(if (layoutDirection == LayoutDirection.Ltr) size.width else 0f, 0f)
            val light = colors.accentEmber.copy(alpha = if (litHeader) 0.085f else 0.055f)
            drawRect(Brush.radialGradient(listOf(light, colors.transparent), origin, size.width.coerceAtLeast(1f)))
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        CompositionLocalProvider(
            LocalLibraryWidth provides maxWidth,
            LocalParlorColors provides colors,
        ) { content() }
    }
}

@Composable
fun Modifier.libraryFocusOutline(shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }.then(
        if (focused) {
            Modifier.border(ParlorTheme.borders.strong, ParlorTheme.colors.accentEmber, shape)
                .border(ParlorTheme.spacing.xs, ParlorTheme.colors.surfaceCanvas, shape)
        } else {
            Modifier
        },
    )
}

private const val DARK_HEADER_WASH_ALPHA = 0.65f
private const val QUIET_HEADER_WASH_ALPHA = 0.40f
private const val HEADER_WASH_STOP = 0.34f
