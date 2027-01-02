package com.parlor.games.ghamza.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.backdrop.tableScene
import com.parlor.designsystem.components.ParlorActionLabel
import com.parlor.designsystem.components.StickyActionLayout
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
import com.parlor.sdk.ui.GameBodyText
import com.parlor.sdk.ui.GamePanel

@Composable
internal fun GhamzaFrame(
    modifier: Modifier,
    resetKey: String,
    bottomActions: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = ParlorAccentScope(ParlorAccent.Crimson) {
    // A new phase, round or help surface starts at its next-action header, not the previous ballot's scroll position.
    val scroll = key(resetKey) { rememberScrollState() }
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    Box(
        modifier
            .fillMaxSize()
            .background(colors.surfaceCanvas)
            .tableScene(TablePrint.Orbit, colors.accentEmber),
        contentAlignment = Alignment.TopCenter,
    ) {
        val body: @Composable () -> Unit = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val columnModifier = if (bottomActions != null) {
                    Modifier.widthIn(max = GHAMZA_MAX_WIDTH).fillMaxWidth()
                } else {
                    Modifier.widthIn(max = GHAMZA_MAX_WIDTH).fillMaxSize()
                }
                Column(
                    columnModifier
                        .verticalScroll(scroll)
                        .parlorSafeContentPadding(spacing.m),
                    verticalArrangement = Arrangement.spacedBy(spacing.s),
                    content = content,
                )
            }
        }
        if (bottomActions != null) {
            StickyActionLayout(
                content = { body() },
                actions = {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier.widthIn(max = GHAMZA_MAX_WIDTH).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(spacing.s),
                            content = bottomActions,
                        )
                    }
                },
            )
        } else {
            body()
        }
        GhamzaEdgeScrims(drawBottomScrim = bottomActions == null)
    }
}

@Composable
private fun BoxScope.GhamzaEdgeScrims(drawBottomScrim: Boolean = true) {
    val canvas = ParlorTheme.colors.surfaceCanvas
    val topBrush = remember(canvas) { Brush.verticalGradient(listOf(canvas, canvas.copy(alpha = 0f))) }
    val bottomBrush = remember(canvas) { Brush.verticalGradient(listOf(canvas.copy(alpha = 0f), canvas)) }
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
                .height(GHAMZA_TOP_SOLID_BUFFER)
                .background(canvas),
        )
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(GHAMZA_TOP_FADE_HEIGHT)
                .background(topBrush),
        )
    }
    if (drawBottomScrim) {
        Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GHAMZA_BOTTOM_FADE_HEIGHT)
                    .background(bottomBrush),
            )
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsBottomHeight(WindowInsets.navigationBars)
                    .background(canvas),
            )
        }
    }
}

private val GHAMZA_MAX_WIDTH = 680.dp
private val GHAMZA_TOP_SOLID_BUFFER = 4.dp
private val GHAMZA_TOP_FADE_HEIGHT = 14.dp
private val GHAMZA_BOTTOM_FADE_HEIGHT = 12.dp
private val GhamzaButtonShape = RoundedCornerShape(16.dp)
private const val EYE_ANIMATION_MS = 280

@Composable
internal fun GhamzaPanel(
    hero: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) = GamePanel(hero = hero, content = content)

@Composable
internal fun GhamzaStatusPill(
    text: String,
    accent: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = ParlorTheme.colors
    val pillRadius = ParlorTheme.radii.pill
    val shape = remember(pillRadius) { RoundedCornerShape(pillRadius) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (accent) colors.accentEmber else colors.surfaceHigher)
            .border(
                ParlorTheme.borders.hairline,
                if (accent) colors.borderAccent.copy(alpha = 0.55f) else colors.borderSubtle,
                shape,
            )
            .padding(horizontal = ParlorTheme.spacing.m, vertical = ParlorTheme.spacing.xs),
    ) {
        Text(
            text = text,
            style = ParlorTheme.typography.labelSmall,
            color = if (accent) colors.textOnAccent else colors.textSecondary,
        )
    }
}

@Composable
internal fun GhamzaTitle(
    text: String,
    textAlign: TextAlign? = null,
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Use a semantic heading tier on compact enlarged-text layouts; never cap the user's font scale.
        val style = if (maxWidth / fontScale < 180.dp) {
            ParlorTheme.typography.headingLarge
        } else {
            ParlorTheme.typography.displayMedium
        }
        Text(
            text = text,
            style = style,
            color = ParlorTheme.colors.textPrimary,
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
    }
}

@Composable
internal fun GhamzaBody(
    text: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    textAlign: TextAlign? = null,
) = GameBodyText(text = text, modifier = modifier, emphasized = emphasized, textAlign = textAlign)

@Composable
internal fun GhamzaButton(
    text: String,
    enabled: Boolean = true,
    secondary: Boolean = false,
    report: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressedState = interaction.collectIsPressedAsState()

    val containerColor = when {
        !enabled && secondary -> colors.surfaceInset
        !enabled -> colors.surfaceCanvas
        secondary -> colors.secondaryActionFill
        report -> colors.accentEmber
        else -> colors.actionFill
    }
    val contentColor = when {
        !enabled -> colors.textTertiary
        secondary -> colors.textPrimary
        report -> colors.textOnAccent
        else -> colors.actionInk
    }
    val borderColor = when {
        !enabled -> colors.borderSubtle
        secondary -> colors.secondaryActionEdge
        report -> colors.borderAccent
        else -> colors.transparent
    }
    val activePressedTint = if (secondary) {
        colors.secondaryPressTint.copy(alpha = 0.12f)
    } else {
        colors.actionPressTint
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(GhamzaButtonShape)
            .background(containerColor)
            .drawBehind {
                if (pressedState.value && enabled) {
                    drawRect(activePressedTint)
                }
            }
            .libraryFocusOutline(GhamzaButtonShape)
            .border(ParlorTheme.borders.hairline, borderColor, GhamzaButtonShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (!secondary) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            )
            .padding(horizontal = ParlorTheme.spacing.m, vertical = ParlorTheme.spacing.s + ParlorTheme.spacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        ParlorActionLabel(text, contentColor)
    }
}

@Composable
internal fun GhamzaHeaderAction(
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = ParlorTheme.colors
    val pillRadius = ParlorTheme.radii.pill
    val shape = remember(pillRadius) { RoundedCornerShape(pillRadius) }
    val customDescription = contentDescription != label
    Box(
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (accent) colors.surfaceHero else colors.transparent)
            .libraryFocusOutline(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .then(
                if (customDescription) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = ParlorTheme.spacing.s, vertical = ParlorTheme.spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Box(if (customDescription) Modifier.clearAndSetSemantics {} else Modifier) {
            ParlorActionLabel(
                label,
                if (accent) colors.accentEmber else colors.textPrimary,
                ParlorTheme.typography.labelLarge,
            )
        }
    }
}

/** Code-native eye artwork; no secret role is embedded in its accessibility semantics. */
@Composable
internal fun GhamzaEye(
    open: Boolean,
    modifier: Modifier = Modifier,
    artworkSize: Dp = if (LocalDensity.current.fontScale >= 1.5f) 60.dp else 120.dp,
) {
    val accent = ParlorTheme.colors.accentEmber
    val highlight = ParlorTheme.colors.textOnAccent
    val opennessState = animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(if (ParlorTheme.reducedMotion) 0 else EYE_ANIMATION_MS),
    )
    Spacer(
        modifier = modifier
            .size(artworkSize)
            .clearAndSetSemantics {}
            .drawWithCache {
                val path = Path()
                val stroke = Stroke(3.5.dp.toPx())
                val startX = size.width * 0.1f
                val endX = size.width * 0.9f
                val centerX = size.width * 0.5f
                val centerY = size.height * 0.5f
                val topControlY = size.height * 0.12f
                val pupilOffset = Offset(size.width * 0.025f, -size.height * 0.025f)
                onDrawBehind {
                    val openness = opennessState.value
                    path.reset()
                    path.moveTo(startX, centerY)
                    path.quadraticTo(centerX, topControlY, endX, centerY)
                    path.quadraticTo(centerX, size.height * (0.12f + 0.76f * openness), startX, centerY)
                    drawPath(path, accent, style = stroke)
                    if (openness > 0f) {
                        drawCircle(accent.copy(alpha = 0.18f * openness), size.width * 0.20f * openness)
                        drawCircle(accent.copy(alpha = openness), size.width * 0.11f * openness)
                        drawCircle(
                            highlight.copy(alpha = openness),
                            size.width * 0.036f * openness,
                            center + pupilOffset,
                        )
                    }
                }
            },
    )
}
