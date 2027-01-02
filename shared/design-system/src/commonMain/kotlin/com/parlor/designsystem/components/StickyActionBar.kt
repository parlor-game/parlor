package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme

/**
 * Bottom action bar used by [StickyActionLayout]. The parent layout measures
 * this bar before assigning the remaining height to scrollable content, so
 * large text, multiple actions, and navigation insets cannot cover content.
 *
 * The actions slot is typically one or two [ParlorButton] calls. The bar
 * pads itself for the system navigation bar insets so the CTA stays
 * reachable above the gesture pill on Android 12+ and iOS home indicator.
 */
@Composable
fun StickyActionBar(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val canvas = ParlorTheme.colors.surfaceCanvas
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                // Soften scrollable content above the pinned bar instead of hard-slicing it.
                val fadeHeight = STICKY_ACTION_FADE_HEIGHT.toPx()
                val fadeBrush = Brush.verticalGradient(
                    0f to canvas.copy(alpha = 0f),
                    1f to canvas,
                    startY = -fadeHeight,
                    endY = 0f,
                )
                val fadeTopLeft = Offset(0f, -fadeHeight)
                val fadeSize = Size(size.width, fadeHeight)
                onDrawBehind {
                    drawRect(
                        brush = fadeBrush,
                        topLeft = fadeTopLeft,
                        size = fadeSize,
                    )
                }
            }
            .background(canvas),
    ) {
        // Keep the action above gesture/navigation areas without shrinking
        // the full-screen backdrop or its scroll viewport.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .verticalScroll(rememberScrollState())
                .padding(
                    start = ParlorTheme.spacing.m,
                    end = ParlorTheme.spacing.m,
                    top = ParlorTheme.spacing.s,
                    bottom = ParlorTheme.spacing.m,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
            ) {
                content()
            }
        }
    }
}

/**
 * Short bodies wrap so actions follow their content. Overflowing bodies scroll above the actions. Unlike
 * an overlay, the measured action region always owns its space in the layout.
 */
@Composable
fun StickyActionLayout(
    content: @Composable BoxScope.() -> Unit,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    pinActionsToBottom: Boolean = false,
) {
    Layout(
        content = {
            ProvideParlorBottomInsetConsumed {
                Box(modifier = Modifier.fillMaxWidth(), content = content)
            }
            StickyActionBar(content = actions)
        },
        modifier = modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val contentMeasurable = measurables[0]
        val actionsMeasurable = measurables[1]
        val boundedHeight = constraints.hasBoundedHeight
        // Keep at least half the viewport for the input or ballot, even above the keyboard.
        val actionMaxHeight = if (boundedHeight) constraints.maxHeight / 2 else Constraints.Infinity
        val actionsPlaceable = actionsMeasurable.measure(
            constraints.copy(minWidth = 0, minHeight = 0, maxHeight = actionMaxHeight),
        )
        val remainingHeight = if (boundedHeight) {
            (constraints.maxHeight - actionsPlaceable.height).coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val contentMinHeight = if (pinActionsToBottom && boundedHeight) remainingHeight else 0
        val contentPlaceable = contentMeasurable.measure(
            constraints.copy(
                minWidth = 0,
                minHeight = contentMinHeight,
                maxHeight = remainingHeight,
            ),
        )
        val width = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            maxOf(contentPlaceable.width, actionsPlaceable.width)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
        }
        val height = if (boundedHeight) {
            constraints.maxHeight
        } else {
            (contentPlaceable.height + actionsPlaceable.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
        }
        layout(width, height) {
            contentPlaceable.placeRelative(0, 0)
            actionsPlaceable.placeRelative(0, contentPlaceable.height)
        }
    }
}

private val STICKY_ACTION_FADE_HEIGHT = 16.dp
