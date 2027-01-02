package com.parlor.sdk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.ParlorActionLabel
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.StickyActionLayout
import com.parlor.designsystem.components.dismissKeyboardOnTap
import com.parlor.designsystem.components.libraryFocusOutline
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.designsystem.theme.ParlorAccentScope
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.actionFill
import com.parlor.designsystem.tokens.actionInk
import com.parlor.designsystem.tokens.actionPressTint
import com.parlor.designsystem.tokens.secondaryActionEdge
import com.parlor.designsystem.tokens.secondaryActionFill
import com.parlor.designsystem.tokens.secondaryPressTint

/** Visual emphasis for [GameActionButton]. */
enum class GameButtonTone {
    Primary,
    Secondary,
    Destructive,
}

/**
 * Responsive scrolling container for game table screens.
 *
 * Resets scroll position whenever [resetKey] changes so a new phase or beat
 * opens at its heading rather than inheriting the previous scroll offset.
 */
@Composable
fun GameScrollFrame(
    resetKey: Any,
    modifier: Modifier = Modifier,
    accent: ParlorAccent? = null,
    maxWidth: Dp = 760.dp,
    bottomActions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val renderFrame: @Composable () -> Unit = {
        val scroll = key(resetKey) { rememberScrollState() }
        val colors = ParlorTheme.colors
        val spacing = ParlorTheme.spacing
        Box(
            modifier = modifier.fillMaxSize().background(colors.surfaceCanvas).dismissKeyboardOnTap(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val body: @Composable () -> Unit = {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = maxWidth)
                            .fillMaxWidth()
                            .verticalScroll(scroll)
                            .parlorSafeContentPadding(spacing.m, bottom = spacing.s),
                        verticalArrangement = Arrangement.spacedBy(spacing.s),
                        content = content,
                    )
                }
            }
            if (bottomActions != null) {
                StickyActionLayout(content = { body() }, actions = { bottomActions() })
            } else {
                body()
            }
            GameEdgeScrims(drawBottomScrim = bottomActions == null)
        }
    }
    if (accent != null) {
        ParlorAccentScope(accent, renderFrame)
    } else {
        renderFrame()
    }
}

@Composable
private fun BoxScope.GameEdgeScrims(drawBottomScrim: Boolean) {
    val canvasColor = ParlorTheme.colors.surfaceCanvas
    val topBrush = remember(canvasColor) {
        Brush.verticalGradient(
            0f to canvasColor.copy(alpha = EDGE_SCRIM_ALPHA),
            0.65f to canvasColor.copy(alpha = EDGE_SCRIM_MID_ALPHA),
            1f to canvasColor.copy(alpha = 0f),
        )
    }
    val bottomBrush = remember(canvasColor) {
        Brush.verticalGradient(
            0f to canvasColor.copy(alpha = 0f),
            0.45f to canvasColor.copy(alpha = EDGE_SCRIM_MID_ALPHA),
            1f to canvasColor.copy(alpha = EDGE_SCRIM_ALPHA),
        )
    }
    Spacer(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars.add(TopScrimExtraInsets))
            .background(topBrush),
    )
    if (drawBottomScrim) {
        Spacer(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsBottomHeight(WindowInsets.navigationBars.add(BottomScrimExtraInsets))
                .background(bottomBrush),
        )
    }
}

private val TOP_SCRIM_FADE_HEIGHT = 10.dp
private val BOTTOM_SCRIM_FADE_HEIGHT = 10.dp
private val TopScrimExtraInsets = WindowInsets(top = TOP_SCRIM_FADE_HEIGHT)
private val BottomScrimExtraInsets = WindowInsets(bottom = BOTTOM_SCRIM_FADE_HEIGHT)
private val GamePillShape = RoundedCornerShape(24.dp)
private val GameActionButtonShape = RoundedCornerShape(16.dp)
private const val EDGE_SCRIM_ALPHA = 0.78f
private const val EDGE_SCRIM_MID_ALPHA = 0.42f

/** Elevated card panel with responsive padding and vertical spacing for table beats. */
@Composable
fun GamePanel(
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val compact = LocalDensity.current.fontScale >= 1.5f
    val spacing = ParlorTheme.spacing
    ParlorCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = ParlorTheme.radii.elevated,
        contentPadding = if (compact) spacing.m else spacing.l,
        hero = hero,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compact) spacing.s else spacing.m),
            content = content,
        )
    }
}

/** Compact rounded pill for phase status, turn indicators, or counts. */
@Composable
fun GameStatusPill(
    text: String,
    accent: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = ParlorTheme.colors
    Box(
        modifier = modifier
            .clip(GamePillShape)
            .background(if (accent) colors.surfaceHero else colors.surfaceHigher)
            .border(
                width = ParlorTheme.borders.hairline,
                color = if (accent) colors.borderAccent.copy(alpha = 0.55f) else colors.borderSubtle,
                shape = GamePillShape,
            )
            .padding(horizontal = ParlorTheme.spacing.m, vertical = ParlorTheme.spacing.xs),
    ) {
        Text(
            text = text,
            style = ParlorTheme.typography.labelSmall,
            color = if (accent) colors.accentEmber else colors.textSecondary,
        )
    }
}

/** Semantic heading that steps down smoothly on narrow or enlarged-text viewports. */
@Composable
fun GameTitleText(
    text: String,
    textAlign: TextAlign? = null,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    val availableWidthDp = with(density) { containerWidthPx.toDp() }
    // Use a compact heading tier when enlarged text meets narrow widths; never cap font scale.
    val style = if (containerWidthPx > 0 && availableWidthDp / density.fontScale < 180.dp) {
        ParlorTheme.typography.headingLarge
    } else {
        ParlorTheme.typography.displayMedium
    }
    Text(
        text = text,
        style = style,
        color = ParlorTheme.colors.textPrimary,
        textAlign = textAlign,
        modifier = modifier.fillMaxWidth().semantics { heading() },
    )
}

/** Body copy styled for table instructions, prompts, and summaries. */
@Composable
fun GameBodyText(
    text: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    textAlign: TextAlign? = null,
) {
    val colors = ParlorTheme.colors
    Text(
        text = text,
        style = if (emphasized) ParlorTheme.typography.labelLarge else ParlorTheme.typography.bodyMedium,
        color = if (emphasized) colors.textPrimary else colors.textSecondary,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/** Accessible full-width action button with haptic feedback and minimum 52dp touch target. */
@Composable
fun GameActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: GameButtonTone = GameButtonTone.Primary,
    trailingBadge: String? = null,
) {
    val colors = ParlorTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressedState = interaction.collectIsPressedAsState()

    val containerColor = when {
        !enabled && tone == GameButtonTone.Secondary -> colors.surfaceInset
        !enabled -> colors.surfaceCanvas
        tone == GameButtonTone.Secondary -> colors.secondaryActionFill
        tone == GameButtonTone.Destructive -> colors.semanticDanger
        else -> colors.actionFill
    }
    val contentColor = when {
        !enabled -> colors.textTertiary
        tone == GameButtonTone.Secondary -> colors.textPrimary
        tone == GameButtonTone.Destructive -> colors.textOnAccent
        else -> colors.actionInk
    }
    val borderColor = when {
        !enabled -> colors.borderSubtle
        tone == GameButtonTone.Secondary -> colors.secondaryActionEdge
        else -> colors.transparent
    }
    val activePressedTint = when (tone) {
        GameButtonTone.Secondary -> colors.secondaryPressTint.copy(alpha = 0.12f)
        GameButtonTone.Destructive -> colors.textOnAccent.copy(alpha = 0.14f)
        GameButtonTone.Primary -> colors.actionPressTint
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(GameActionButtonShape)
            .background(containerColor)
            .drawBehind {
                if (pressedState.value && enabled) {
                    drawRect(activePressedTint)
                }
            }
            .border(ParlorTheme.borders.hairline, borderColor, GameActionButtonShape)
            .libraryFocusOutline(GameActionButtonShape)
            .semantics {
                if (trailingBadge != null) {
                    contentDescription = text
                    stateDescription = trailingBadge
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            )
            .padding(
                horizontal = ParlorTheme.spacing.m,
                vertical = ParlorTheme.spacing.s + ParlorTheme.spacing.xs,
            ),
        contentAlignment = Alignment.Center,
    ) {
        FlowRow(
            modifier = if (trailingBadge != null) Modifier.clearAndSetSemantics {} else Modifier,
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            ParlorActionLabel(text, contentColor)
            if (trailingBadge != null) {
                Text(
                    text = trailingBadge,
                    style = ParlorTheme.typography.labelLarge,
                    color = contentColor,
                )
            }
        }
    }
}

/** Pill-shaped top-bar action with a 48dp minimum touch target and vector icon support. */
@Composable
fun GameHeaderAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = label,
    icon: ImageVector? = null,
    accent: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = ParlorTheme.colors
    val containerColor: Color = when {
        !enabled -> colors.surfaceInset
        accent -> colors.surfaceHero
        else -> colors.surfaceElevated
    }
    val borderColor: Color = when {
        !enabled -> colors.borderSubtle
        accent -> colors.borderAccent.copy(alpha = 0.6f)
        else -> colors.borderSubtle
    }
    val contentColor: Color = when {
        !enabled -> colors.textTertiary
        accent -> colors.accentEmber
        else -> colors.textPrimary
    }
    val customDescription = contentDescription != label
    Box(
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clip(GamePillShape)
            .background(containerColor)
            .border(width = ParlorTheme.borders.hairline, color = borderColor, shape = GamePillShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(
                if (customDescription) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = ParlorTheme.spacing.m, vertical = ParlorTheme.spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(ParlorTheme.iconSize.m),
                    tint = contentColor,
                )
            }
            Text(
                text = label,
                style = ParlorTheme.typography.labelMedium,
                color = contentColor,
                modifier = if (customDescription) Modifier.clearAndSetSemantics {} else Modifier,
            )
        }
    }
}
