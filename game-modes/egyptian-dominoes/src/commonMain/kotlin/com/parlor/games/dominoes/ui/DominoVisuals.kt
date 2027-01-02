package com.parlor.games.dominoes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.backdrop.tableScene
import com.parlor.designsystem.components.ParlorActionLabel
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.actionFill
import com.parlor.designsystem.tokens.actionInk
import com.parlor.designsystem.tokens.secondaryActionEdge
import com.parlor.designsystem.tokens.secondaryActionFill
import com.parlor.designsystem.tokens.isLight

@Composable
internal fun DominoFrame(modifier: Modifier, resetKey: String, content: @Composable ColumnScope.() -> Unit) {
    // A new phase, round or help surface starts at its next-action header, not the previous ballot's scroll position.
    val scroll = key(resetKey) { rememberScrollState() }
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    Box(
        modifier
            .fillMaxSize()
            .background(colors.surfaceCanvas)
            .tableScene(TablePrint.Felt, colors.accentEmber),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 900.dp)
                .fillMaxSize()
                .verticalScroll(scroll)
                .parlorSafeContentPadding(spacing.l),
            verticalArrangement = Arrangement.spacedBy(spacing.m),
            content = content,
        )
        DominoEdgeScrims()
    }
}

@Composable
private fun BoxScope.DominoEdgeScrims() {
    val canvas = ParlorTheme.colors.surfaceCanvas
    val topFadeBrush = remember(canvas) { Brush.verticalGradient(listOf(canvas, canvas.copy(alpha = 0f))) }
    val bottomFadeBrush = remember(canvas) { Brush.verticalGradient(listOf(canvas.copy(alpha = 0f), canvas)) }
    Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(canvas),
        )
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(DOMINO_TOP_SOLID_BUFFER)
                .background(canvas),
        )
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(DOMINO_TOP_FADE_HEIGHT)
                .background(topFadeBrush),
        )
    }
    Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(DOMINO_BOTTOM_FADE_HEIGHT)
                .background(bottomFadeBrush),
        )
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsBottomHeight(WindowInsets.navigationBars)
                .background(canvas),
        )
    }
}

private val DOMINO_TOP_SOLID_BUFFER = 4.dp
private val DOMINO_TOP_FADE_HEIGHT = 14.dp
private val DOMINO_BOTTOM_FADE_HEIGHT = 12.dp

@Composable
internal fun DominoTitle(text: String) {
    val fontScale = LocalDensity.current.fontScale
    val colors = ParlorTheme.colors
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Use a semantic heading tier on compact enlarged-text layouts; never cap the user's font scale.
        val style = if (maxWidth / fontScale < 180.dp) {
            ParlorTheme.typography.headingLarge
        } else {
            ParlorTheme.typography.displayMedium
        }
        Text(
            text = text,
            style = style,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
internal fun DominoBody(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = ParlorTheme.colors.textSecondary,
) {
    Text(
        text = text,
        color = color,
        style = ParlorTheme.typography.bodyLarge,
        modifier = modifier,
    )
}

@Composable
internal fun DominoButton(
    text: String,
    enabled: Boolean = true,
    secondary: Boolean = false,
    tile: String? = null,
    tileDescription: String? = tile,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val container = when {
        !enabled -> colors.surfaceCanvas
        secondary -> if (colors.isLight) colors.surfaceElevated else colors.secondaryActionFill
        else -> colors.actionFill
    }
    val contentColor = when {
        !enabled -> colors.textTertiary
        secondary -> colors.textPrimary
        else -> colors.actionInk
    }
    val borderColor = when {
        !enabled -> colors.borderSubtle
        secondary -> colors.secondaryActionEdge
        else -> colors.actionFill
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(container)
            .semantics {
                if (tileDescription != null) {
                    contentDescription = text
                    stateDescription = tileDescription
                }
            }
            .libraryFocusOutline(shape)
            .border(ParlorTheme.borders.hairline, borderColor, shape)
            .clickable(enabled = enabled, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            ParlorActionLabel(text, contentColor)
            if (tile != null) Text(tile, color = contentColor, style = ParlorTheme.typography.labelLarge)
        }
    }
}

@Immutable
private data class DominoTopActionPalette(
    val container: Color,
    val border: Color,
    val content: Color,
)

@Composable
private fun dominoTopActionPalette(onFelt: Boolean, enabled: Boolean, accented: Boolean): DominoTopActionPalette {
    val colors = ParlorTheme.colors
    if (onFelt) {
        return when {
            !enabled -> DominoTopActionPalette(Color(0x66111831), Color(0x33FFFFFF), Color(0x88E8EFEA))
            accented -> DominoTopActionPalette(Color(0x33ABC3E8), Color(0xFFABC3E8), Color(0xFFE5C698))
            else -> DominoTopActionPalette(Color(0x99111831), Color(0x55ABC3E8), Color(0xFFF6F2E7))
        }
    }
    return when {
        !enabled -> DominoTopActionPalette(colors.surfaceInset, colors.borderSubtle, colors.textTertiary)
        accented -> DominoTopActionPalette(
            colors.accentEmber.copy(alpha = 0.14f),
            colors.accentEmber.copy(alpha = 0.55f),
            colors.accentEmber,
        )
        else -> DominoTopActionPalette(colors.surfaceElevated, colors.borderSubtle, colors.textPrimary)
    }
}

@Composable
internal fun DominoTopAction(
    text: String,
    icon: ImageVector? = null,
    accented: Boolean = false,
    enabled: Boolean = true,
    onFelt: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(ParlorTheme.radii.pill)
    val palette = dominoTopActionPalette(onFelt = onFelt, enabled = enabled, accented = accented)
    Box(
        modifier = Modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(palette.container)
            .libraryFocusOutline(shape)
            .border(ParlorTheme.borders.hairline, palette.border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (onFelt) 13.dp else 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(18.dp), palette.content)
            ParlorActionLabel(text, palette.content)
        }
    }
}
