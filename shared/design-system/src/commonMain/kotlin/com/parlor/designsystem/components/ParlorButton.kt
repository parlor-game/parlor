package com.parlor.designsystem.components

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.actionEdge
import com.parlor.designsystem.tokens.actionFill
import com.parlor.designsystem.tokens.actionInk
import com.parlor.designsystem.tokens.actionPressTint
import com.parlor.designsystem.tokens.secondaryActionEdge
import com.parlor.designsystem.tokens.secondaryActionFill
import com.parlor.designsystem.tokens.secondaryPressTint
import io.github.nativra.ui.button.AdaptiveButton

internal val ParlorButtonMinimumHeight = 52.dp

/**
 * Nativra action button variants.
 *
 *  - [Primary] — accent-filled, no border. The most important action on
 *    the screen.
 *  - [Secondary] — tonal fill, no border, primary text.
 *    Companion to a primary on the same screen.
 *  - [CoverSecondary] — opaque tinted body, hairline border,
 *    and light text for black privacy/recovery covers in both themes.
 *  - [Ghost] — transparent body, no border, secondary text. Back/nav
 *    style actions that should recede.
 *  - [CoverGhost] — transparent action with light text for black privacy/recovery covers.
 *  - [Destructive] — danger-tinted body for leave/end/delete paths.
 */
enum class ParlorButtonVariant { Primary, Secondary, CoverSecondary, Ghost, CoverGhost, Destructive }

/**
 * An action button with optional illuminated shell styling. Press feedback
 * is a brief background-tint shift only. Enforces a 52dp minimum touch
 * target and requires a contentDescription for screen readers.
 */
@Composable
fun ParlorButton(
    label: String,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: ParlorButtonVariant = ParlorButtonVariant.Primary,
    loading: Boolean = false,
    illuminated: Boolean = false,
    icon: ImageVector? = null,
) {
    val colors = ParlorTheme.colors
    val reducedMotion = ParlorTheme.reducedMotion
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val interactive = enabled && !loading
    val raisedAction = interactive && illuminated && variant == ParlorButtonVariant.Primary

    val style = if (enabled) {
        ParlorButtonVariantStyle.of(variant, colors)
    } else {
        ParlorButtonVariantStyle.disabledOf(variant, colors)
    }
    val containerColor = style.background
    val contentColor = style.foreground
    val borderColor = style.border

    // Press feedback: a brief tint shift on the background only. No scale,
    // no glow.
    val pressedTint = if (isPressed && interactive) {
        when (variant) {
            ParlorButtonVariant.Primary -> colors.actionPressTint
            ParlorButtonVariant.Destructive -> colors.semanticDanger.copy(alpha = 0.35f)
            ParlorButtonVariant.Secondary -> colors.secondaryPressTint.copy(alpha = 0.10f)
            ParlorButtonVariant.CoverSecondary -> colors.coverScreenTextPrimary.copy(alpha = 0.10f)
            ParlorButtonVariant.Ghost, ParlorButtonVariant.CoverGhost -> colors.secondaryPressTint.copy(alpha = 0.08f)
        }
    } else {
        colors.transparent
    }

    val effectiveContainer = if (pressedTint != colors.transparent) pressedTint.compositeOver(containerColor) else containerColor

    AdaptiveButton(
        onClick = onClick,
        enabled = interactive,
        shape = ParlorButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = effectiveContainer,
            contentColor = contentColor,
            disabledContainerColor = containerColor,
            disabledContentColor = contentColor,
        ),
        contentPadding = ParlorButtonContentPadding,
        interactionSource = interaction,
        modifier = modifier
            // 52dp is the design-system primitive's intrinsic touch target,
            // not a feature-UI hardcoded value. Lives here, not in screens.
            .heightIn(min = ParlorButtonMinimumHeight)
            .graphicsLayer {
                shadowElevation = if (raisedAction && !(isPressed && !reducedMotion)) {
                    ParlorButtonRaisedElevation.toPx()
                } else {
                    0f
                }
                shape = ParlorButtonShape
                clip = false
            }
            .border(
                width = ParlorTheme.borders.hairline,
                color = borderColor,
                shape = ParlorButtonShape,
            )
            .libraryFocusOutline(ParlorButtonShape)
            .semantics {
                this.contentDescription = contentDescription
                if (interactive) onClick { onClick(); true }
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        ) {
            if (icon != null && !loading) Icon(icon, null, Modifier.size(ParlorTheme.iconSize.m), tint = contentColor)
            if (loading) {
                ParlorActivityIndicator(
                    color = contentColor,
                    trackColor = contentColor.copy(alpha = LOADING_TRACK_ALPHA),
                    strokeWidth = ParlorTheme.borders.strong,
                    modifier = Modifier.size(ParlorTheme.iconSize.s),
                )
            }
            ParlorActionLabel(
                label,
                contentColor,
                ParlorTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

private const val LOADING_TRACK_ALPHA: Float = 0.35f
private const val COVER_SECONDARY_FILL_ALPHA: Float = 0.14f
private const val COVER_SECONDARY_BORDER_ALPHA: Float = 0.35f
private val ParlorButtonCornerRadius = 16.dp
private val ParlorButtonRaisedElevation = 2.dp
private val ParlorButtonShape = RoundedCornerShape(ParlorButtonCornerRadius)
private val ParlorButtonContentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)

internal data class ParlorButtonVariantStyle(
    val background: Color,
    val foreground: Color,
    val border: Color,
) {
    companion object {
        fun of(
            variant: ParlorButtonVariant,
            colors: com.parlor.designsystem.tokens.ParlorColors,
        ): ParlorButtonVariantStyle = when (variant) {
            ParlorButtonVariant.Primary -> ParlorButtonVariantStyle(
                background = colors.actionFill,
                foreground = colors.actionInk,
                border = colors.actionEdge,
            )
            ParlorButtonVariant.Secondary -> ParlorButtonVariantStyle(
                background = colors.secondaryActionFill,
                foreground = colors.textPrimary,
                border = colors.secondaryActionEdge,
            )
            ParlorButtonVariant.CoverSecondary -> ParlorButtonVariantStyle(
                // Pre-composite over coverScreen so iOS AdaptiveButton receives an opaque dark fill.
                background = colors.coverScreenTextPrimary
                    .copy(alpha = COVER_SECONDARY_FILL_ALPHA)
                    .compositeOver(colors.coverScreen),
                foreground = colors.coverScreenTextPrimary,
                border = colors.coverScreenTextTertiary.copy(alpha = COVER_SECONDARY_BORDER_ALPHA),
            )
            ParlorButtonVariant.Ghost -> ParlorButtonVariantStyle(
                background = colors.transparent,
                foreground = colors.textSecondary,
                border = colors.transparent,
            )
            ParlorButtonVariant.CoverGhost -> ParlorButtonVariantStyle(
                background = colors.transparent,
                foreground = colors.coverScreenTextSecondary,
                border = colors.transparent,
            )
            ParlorButtonVariant.Destructive -> ParlorButtonVariantStyle(
                background = colors.semanticDanger,
                foreground = colors.textOnAccent,
                border = colors.transparent,
            )
        }

        fun disabledOf(
            variant: ParlorButtonVariant,
            colors: com.parlor.designsystem.tokens.ParlorColors,
        ): ParlorButtonVariantStyle = when (variant) {
            ParlorButtonVariant.CoverGhost -> ParlorButtonVariantStyle(
                background = colors.transparent,
                foreground = colors.coverScreenTextTertiary,
                border = colors.transparent,
            )
            ParlorButtonVariant.CoverSecondary -> ParlorButtonVariantStyle(
                background = colors.coverScreen,
                foreground = colors.coverScreenTextTertiary,
                border = colors.coverScreenTextTertiary.copy(alpha = COVER_SECONDARY_BORDER_ALPHA),
            )
            ParlorButtonVariant.Secondary, ParlorButtonVariant.Ghost -> ParlorButtonVariantStyle(
                background = colors.transparent,
                foreground = colors.textTertiary,
                border = colors.transparent,
            )
            ParlorButtonVariant.Primary, ParlorButtonVariant.Destructive -> ParlorButtonVariantStyle(
                background = colors.surfaceCanvas,
                foreground = colors.textTertiary,
                border = colors.borderSubtle,
            )
        }
    }
}

/** Fit short action labels to one line when possible. Keep all words at accessibility sizes. */
@Composable
fun ParlorActionLabel(text: String, color: Color, style: TextStyle = ParlorTheme.typography.labelLarge) {
    val ceiling = style.fontSize.value.toInt()
    BasicText(
        text = text,
        style = style.copy(color = color, textAlign = TextAlign.Center, lineHeight = 1.25.em),
        autoSize = if (LocalDensity.current.fontScale >= 1.3f) null
            else LibraryTypeFit(minimum = minOf(12, ceiling), maximum = ceiling, preferredLines = 1),
    )
}
