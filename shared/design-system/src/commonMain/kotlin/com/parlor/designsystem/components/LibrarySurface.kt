package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.LocalParlorColors
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.isLight
import com.parlor.designsystem.tokens.neonShell

/** Shared catalog surface with a softly lit header and the normal shell palette. */
@Composable
fun LibrarySurface(
    modifier: Modifier,
    litHeader: Boolean = true,
    drawNavigationBarScrim: Boolean = true,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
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
    val statusBarColor = topWash.compositeOver(colors.surfaceCanvas)
    BoxWithConstraints(
        modifier.background(colors.surfaceCanvas).background(background).dismissKeyboardOnTap(),
        contentAlignment = Alignment.TopCenter,
    ) {
        CompositionLocalProvider(
            LocalLibraryWidth provides maxWidth,
            LocalParlorColors provides colors,
        ) { content() }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(
                        Brush.verticalGradient(
                            0f to statusBarColor.copy(alpha = STATUS_BAR_SCRIM_TOP_ALPHA),
                            1f to statusBarColor.copy(alpha = STATUS_BAR_SCRIM_BOTTOM_ALPHA),
                        ),
                    ),
            )
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TOP_SCRIM_BUFFER_HEIGHT)
                    .background(statusBarColor),
            )
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TOP_SCRIM_FADE_HEIGHT)
                    .background(
                        Brush.verticalGradient(
                            0f to statusBarColor,
                            1f to statusBarColor.copy(alpha = 0f),
                        ),
                    ),
            )
        }
        if (drawNavigationBarScrim) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(BOTTOM_SCRIM_FADE_HEIGHT)
                        .background(
                            Brush.verticalGradient(
                                0f to colors.surfaceCanvas.copy(alpha = 0f),
                                1f to colors.surfaceCanvas,
                            ),
                        ),
                )
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsBottomHeight(WindowInsets.navigationBars)
                        .background(colors.surfaceCanvas),
                )
            }
        }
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
private const val STATUS_BAR_SCRIM_TOP_ALPHA = 1f
private const val STATUS_BAR_SCRIM_BOTTOM_ALPHA = 1f
private val TOP_SCRIM_BUFFER_HEIGHT = 4.dp
private val TOP_SCRIM_FADE_HEIGHT = 14.dp
private val BOTTOM_SCRIM_FADE_HEIGHT = 12.dp
