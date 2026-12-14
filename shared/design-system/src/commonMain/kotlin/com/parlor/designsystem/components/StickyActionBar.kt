package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.parlor.designsystem.theme.ParlorTheme

/**
 * Bottom action bar used by [StickyActionLayout]. The parent layout measures
 * this bar before assigning the remaining height to scrollable content, so
 * large text, multiple actions, and navigation insets cannot cover content.
 *
 * The actions slot is typically one or two [ParlorButton] calls. The bar
 * pads itself for the system navigation bar insets so the CTA stays
 * reachable above the gesture pill on Android 12+.
 *
 * Prefer [StickyActionLayout] instead of overlaying this bar on a [Box]:
 * ```
 * StickyActionLayout(
 *     content = { Column(Modifier.fillMaxSize().verticalScroll(...)) { /* content */ } },
 *     actions = { ParlorButton(...) },
 * )
 * ```
 */
@Composable
fun StickyActionBar(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = ParlorTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        // A measured separator leaves more room for the scroll viewport.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(ParlorTheme.borders.hairline)
                .background(colors.borderSubtle),
        )
        // Keep the action above gesture/navigation areas without shrinking
        // the full-screen backdrop or its scroll viewport.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceElevated)
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .verticalScroll(rememberScrollState())
                .padding(
                    start = ParlorTheme.spacing.l,
                    end = ParlorTheme.spacing.l,
                    top = ParlorTheme.spacing.m,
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
 * Full-height layout for a scrollable body followed by bottom actions. Unlike
 * an overlay, the measured action region always owns its space in the layout.
 */
@Composable
fun StickyActionLayout(
    content: @Composable BoxScope.() -> Unit,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Keep at least half the viewport for the input or ballot, even above the keyboard.
        val actionLimit = maxHeight / 2
        Column(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                content = content,
            )
            StickyActionBar(modifier = Modifier.heightIn(max = actionLimit), content = actions)
        }
    }
}
