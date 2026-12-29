package com.parlor.designsystem.backdrop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.dismissKeyboardOnTap
import com.parlor.designsystem.theme.ParlorTheme

/** Solid game canvas with system bar protection. */
@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    drawNavigationBarScrim: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    val colors = ParlorTheme.colors
    val statusBarColor = colors.surfaceCanvas
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceCanvas)
            .dismissKeyboardOnTap(),
    ) {
        content()
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(statusBarColor),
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

private val TOP_SCRIM_BUFFER_HEIGHT = 4.dp
private val TOP_SCRIM_FADE_HEIGHT = 14.dp
private val BOTTOM_SCRIM_FADE_HEIGHT = 12.dp
