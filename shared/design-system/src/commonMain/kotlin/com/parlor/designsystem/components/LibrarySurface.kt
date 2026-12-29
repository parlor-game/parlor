package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.LocalParlorColors
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.neonShell

/** Edge-to-edge full-screen catalog canvas with soft system-bar legibility fades. */
@Composable
fun LibrarySurface(
    modifier: Modifier,
    drawNavigationBarScrim: Boolean = true,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    val colors = ParlorTheme.colors.neonShell
    val statusBarColor = colors.surfaceCanvas
    val topOwnedByChrome = LocalParlorTopInsetConsumed.current
    val bottomOwnedByChrome = LocalParlorBottomInsetConsumed.current
    BoxWithConstraints(
        modifier.background(colors.surfaceCanvas).dismissKeyboardOnTap(),
        contentAlignment = Alignment.TopCenter,
    ) {
        CompositionLocalProvider(
            LocalLibraryWidth provides maxWidth,
            LocalParlorColors provides colors,
        ) { content() }
        if (!topOwnedByChrome) {
            Spacer(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars.add(WindowInsets(top = TOP_SCRIM_FADE_HEIGHT)))
                    .background(
                        Brush.verticalGradient(
                            0f to statusBarColor.copy(alpha = SYSTEM_BAR_SCRIM_ALPHA),
                            0.65f to statusBarColor.copy(alpha = SYSTEM_BAR_SCRIM_MID_ALPHA),
                            1f to statusBarColor.copy(alpha = 0f),
                        ),
                    ),
            )
        }
        if (drawNavigationBarScrim && !bottomOwnedByChrome) {
            Spacer(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsBottomHeight(
                        WindowInsets.navigationBars.add(WindowInsets(bottom = BOTTOM_SCRIM_FADE_HEIGHT)),
                    )
                    .background(
                        Brush.verticalGradient(
                            0f to colors.surfaceCanvas.copy(alpha = 0f),
                            0.45f to colors.surfaceCanvas.copy(alpha = SYSTEM_BAR_SCRIM_MID_ALPHA),
                            1f to colors.surfaceCanvas.copy(alpha = SYSTEM_BAR_SCRIM_ALPHA),
                        ),
                    ),
            )
        }
    }
}

@Composable
fun Modifier.libraryFocusOutline(shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }.then(
        if (focused) {
            Modifier.border(ParlorTheme.borders.strong, ParlorTheme.colors.textPrimary, shape)
                .border(ParlorTheme.spacing.xs, ParlorTheme.colors.surfaceCanvas, shape)
        } else {
            Modifier
        },
    )
}

private val TOP_SCRIM_FADE_HEIGHT = 10.dp
private val BOTTOM_SCRIM_FADE_HEIGHT = 10.dp
private const val SYSTEM_BAR_SCRIM_ALPHA = 0.78f
private const val SYSTEM_BAR_SCRIM_MID_ALPHA = 0.42f
