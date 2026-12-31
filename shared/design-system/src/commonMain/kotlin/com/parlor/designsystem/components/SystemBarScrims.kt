package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Soft edge-to-edge legibility fades behind unconsumed status and navigation bars. */
@Composable
internal fun BoxScope.SystemBarScrims(
    canvasColor: Color,
    drawNavigationBarScrim: Boolean = true,
) {
    val topOwnedByChrome = LocalParlorTopInsetConsumed.current
    val bottomOwnedByChrome = LocalParlorBottomInsetConsumed.current
    if (!topOwnedByChrome) {
        Spacer(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars.add(WindowInsets(top = TOP_SCRIM_FADE_HEIGHT)))
                .background(
                    Brush.verticalGradient(
                        0f to canvasColor.copy(alpha = SYSTEM_BAR_SCRIM_ALPHA),
                        TOP_SCRIM_MID_STOP to canvasColor.copy(alpha = SYSTEM_BAR_SCRIM_MID_ALPHA),
                        1f to canvasColor.copy(alpha = 0f),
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
                        0f to canvasColor.copy(alpha = 0f),
                        BOTTOM_SCRIM_MID_STOP to canvasColor.copy(alpha = SYSTEM_BAR_SCRIM_MID_ALPHA),
                        1f to canvasColor.copy(alpha = SYSTEM_BAR_SCRIM_ALPHA),
                    ),
                ),
        )
    }
}

private val TOP_SCRIM_FADE_HEIGHT = 10.dp
private val BOTTOM_SCRIM_FADE_HEIGHT = 10.dp
private const val TOP_SCRIM_MID_STOP = 0.65f
private const val BOTTOM_SCRIM_MID_STOP = 0.45f
private const val SYSTEM_BAR_SCRIM_ALPHA = 0.78f
private const val SYSTEM_BAR_SCRIM_MID_ALPHA = 0.42f
