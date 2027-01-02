package com.parlor.games.mafia.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.components.StickyActionLayout
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.designsystem.theme.ParlorAccentScope
import com.parlor.designsystem.theme.ParlorTheme

@Composable
internal fun MafiaTable(
    modifier: Modifier = Modifier,
    night: Boolean = false,
    centerContent: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ParlorAccentScope(if (night) ParlorAccent.Indigo else ParlorAccent.Crimson) {
        HeroBackdrop(
            modifier = modifier,
            print = TablePrint.Skyline,
            drawNavigationBarScrim = actions == null,
        ) {
            // Let large-text actions share the scroll viewport instead of squeezing the body.
            val pinActions = LocalDensity.current.fontScale < LARGE_TABLE_TEXT_SCALE
            val scrollState = rememberScrollState()
            val body: @Composable () -> Unit = {
                if (centerContent) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        MafiaTableColumn(
                            scrollState = scrollState,
                            minHeight = maxHeight,
                            centerContent = true,
                            pinActions = pinActions,
                            actions = actions,
                            content = content,
                        )
                    }
                } else {
                    MafiaTableColumn(
                        scrollState = scrollState,
                        minHeight = 0.dp,
                        centerContent = false,
                        pinActions = pinActions,
                        actions = actions,
                        content = content,
                    )
                }
            }
            if (pinActions && actions != null) {
                StickyActionLayout(content = { body() }, actions = actions)
            } else {
                body()
            }
        }
    }
}

@Composable
private fun MafiaTableColumn(
    scrollState: ScrollState,
    minHeight: Dp,
    centerContent: Boolean,
    pinActions: Boolean,
    actions: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .heightIn(min = minHeight)
            .parlorSafeContentPadding(ParlorTheme.spacing.m, bottom = ParlorTheme.spacing.m),
        verticalArrangement = if (centerContent) {
            Arrangement.spacedBy(ParlorTheme.spacing.m, Alignment.CenterVertically)
        } else {
            Arrangement.spacedBy(ParlorTheme.spacing.s)
        },
    ) {
        content()
        if (!pinActions) actions?.invoke()
    }
}

private const val LARGE_TABLE_TEXT_SCALE = 1.3f
