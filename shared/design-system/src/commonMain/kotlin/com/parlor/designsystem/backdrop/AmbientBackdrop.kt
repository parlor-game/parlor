package com.parlor.designsystem.backdrop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import com.parlor.designsystem.components.dismissKeyboardOnTap
import com.parlor.designsystem.theme.ParlorTheme

/**
 * Quiet atmospheric canvas behind every game and party surface.
 *
 * A restrained top wash gives the obsidian and warm-paper canvases depth while
 * keeping body contrast uniform across the full edge-to-edge viewport.
 */
@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    val colors = ParlorTheme.colors
    val topWash = colors.surfaceHero.copy(alpha = TOP_WASH_ALPHA)
    val backdrop = Brush.verticalGradient(
        0f to topWash,
        TOP_WASH_STOP to colors.surfaceCanvas,
        1f to colors.surfaceCanvas,
    )
    val statusBarColor = topWash.compositeOver(colors.surfaceCanvas)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceCanvas)
            .background(backdrop)
            .dismissKeyboardOnTap(),
    ) {
        content()
        Spacer(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(
                    Brush.verticalGradient(
                        0f to statusBarColor.copy(alpha = STATUS_BAR_SCRIM_TOP_ALPHA),
                        1f to statusBarColor.copy(alpha = STATUS_BAR_SCRIM_BOTTOM_ALPHA),
                    ),
                ),
        )
    }
}

/**
 * Hero variant. Kept as a named entry point because callers use it to mark
 * high-attention screens; the same quiet stage light preserves continuity.
 */
@Composable
fun HeroBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    AmbientBackdrop(modifier = modifier) { content() }
}

private const val TOP_WASH_ALPHA = 0.55f
private const val TOP_WASH_STOP = 0.34f
private const val STATUS_BAR_SCRIM_TOP_ALPHA = 0.96f
private const val STATUS_BAR_SCRIM_BOTTOM_ALPHA = 0.84f
