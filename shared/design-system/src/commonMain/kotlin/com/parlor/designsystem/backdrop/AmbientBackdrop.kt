package com.parlor.designsystem.backdrop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.LocalParlorBottomInsetConsumed
import com.parlor.designsystem.components.LocalParlorTopInsetConsumed
import com.parlor.designsystem.components.dismissKeyboardOnTap
import com.parlor.designsystem.theme.ParlorTheme

/** Edge-to-edge full-screen game canvas with soft system-bar legibility fades. */
@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    drawNavigationBarScrim: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    val colors = ParlorTheme.colors
    val statusBarColor = colors.surfaceCanvas
    val topOwnedByChrome = LocalParlorTopInsetConsumed.current
    val bottomOwnedByChrome = LocalParlorBottomInsetConsumed.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceCanvas)
            .dismissKeyboardOnTap(),
    ) {
        content()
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

/**
 * Hero variant. Kept as a named entry point because callers use it to mark
 * high-attention screens; the same quiet stage light preserves continuity.
 */
@Composable
fun HeroBackdrop(
    modifier: Modifier = Modifier,
    print: TablePrint? = null,
    drawNavigationBarScrim: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    AmbientBackdrop(
        modifier = modifier,
        drawNavigationBarScrim = drawNavigationBarScrim,
    ) {
        if (print != null) Box(Modifier.fillMaxSize().tableScene(print, ParlorTheme.colors.accentEmber))
        content()
    }
}

private val TOP_SCRIM_FADE_HEIGHT = 10.dp
private val BOTTOM_SCRIM_FADE_HEIGHT = 10.dp
private const val SYSTEM_BAR_SCRIM_ALPHA = 0.78f
private const val SYSTEM_BAR_SCRIM_MID_ALPHA = 0.42f
