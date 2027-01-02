package com.parlor.designsystem.backdrop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.designsystem.components.SystemBarScrims
import com.parlor.designsystem.components.dismissKeyboardOnTap
import com.parlor.designsystem.theme.ParlorTheme

/** Edge-to-edge full-screen game canvas with soft system-bar legibility fades. */
@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    drawNavigationBarScrim: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    AmbientBackdropContainer(
        modifier = modifier,
        print = null,
        drawNavigationBarScrim = drawNavigationBarScrim,
        content = content,
    )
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
    AmbientBackdropContainer(
        modifier = modifier,
        print = print,
        drawNavigationBarScrim = drawNavigationBarScrim,
        content = content,
    )
}

@Composable
private fun AmbientBackdropContainer(
    modifier: Modifier,
    print: TablePrint?,
    drawNavigationBarScrim: Boolean,
    content: @Composable () -> Unit,
) {
    val colors = ParlorTheme.colors
    val sceneModifier = if (print != null) {
        Modifier.tableScene(print, colors.accentEmber)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceCanvas)
            .then(sceneModifier)
            .dismissKeyboardOnTap(),
    ) {
        content()
        SystemBarScrims(
            canvasColor = colors.surfaceCanvas,
            drawNavigationBarScrim = drawNavigationBarScrim,
        )
    }
}
