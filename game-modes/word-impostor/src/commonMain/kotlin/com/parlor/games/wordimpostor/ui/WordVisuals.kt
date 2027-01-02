package com.parlor.games.wordimpostor.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.backdrop.tableScene
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorActionLabel
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.SectionDivider
import com.parlor.designsystem.components.StickyActionLayout
import com.parlor.designsystem.components.TablePill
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
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_ordinary
import com.parlor.games.wordimpostor.resources.wi_word_holder
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun WordFrame(
    modifier: Modifier,
    resetKey: String,
    ballotAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = ParlorAccentScope(ParlorAccent.Cobalt) {
    // A new phase, round or help surface starts at its next-action header, not the previous ballot's scroll position.
    val scroll = key(resetKey) { rememberScrollState() }
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    Box(
        modifier
            .fillMaxSize()
            .background(colors.surfaceCanvas)
            .tableScene(TablePrint.Waves, colors.accentEmber),
        contentAlignment = Alignment.TopCenter,
    ) {
        val body: @Composable () -> Unit = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .verticalScroll(scroll)
                        .parlorSafeContentPadding(spacing.m, bottom = spacing.s),
                    verticalArrangement = Arrangement.spacedBy(spacing.s),
                    content = content,
                )
            }
        }
        if (ballotAction != null) StickyActionLayout(content = { body() }, actions = { ballotAction() }) else body()
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(colors.surfaceCanvas),
            )
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WORD_TOP_SOLID_BUFFER)
                    .background(colors.surfaceCanvas),
            )
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WORD_TOP_FADE_HEIGHT)
                    .background(
                        Brush.verticalGradient(
                            0f to colors.surfaceCanvas,
                            1f to colors.surfaceCanvas.copy(alpha = 0f),
                        ),
                    ),
            )
        }
        if (ballotAction == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(WORD_BOTTOM_FADE_HEIGHT)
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

private val WORD_TOP_SOLID_BUFFER = 4.dp
private val WORD_TOP_FADE_HEIGHT = 14.dp
private val WORD_BOTTOM_FADE_HEIGHT = 12.dp

/** Only composed after the player's local reveal gate opens. No outgoing face is retained for animation. */
@Composable
internal fun WordCollectorFace(topic: String, word: String, player: String, progress: String) {
    ParlorAccentScope(ParlorAccent.Cobalt) {
        val colors = ParlorTheme.colors
        val cardShape = RoundedCornerShape(24.dp)
        val plaqueShape = RoundedCornerShape(18.dp)
        val wash = Brush.verticalGradient(
            listOf(colors.accentEmber.copy(alpha = 0.16f), colors.surfaceElevated, colors.surfaceElevated),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(wash)
                .border(1.5.dp, colors.accentEmber.copy(alpha = 0.65f), cardShape)
                .padding(18.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    TablePill(topic, Color(0xFF204BB7), Color.White)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TablePill(progress, colors.surfaceInset, colors.accentEmber)
                        Text(
                            text = "W.",
                            modifier = Modifier.clearAndSetSemantics {}.rotate(-8f),
                            color = colors.accentEmber,
                            style = ParlorTheme.typography.headingLarge,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(plaqueShape)
                        .background(colors.surfaceInset)
                        .border(1.dp, colors.accentEmber.copy(alpha = 0.35f), plaqueShape)
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EyebrowLabel(stringResource(Res.string.wi_ordinary), accent = true, textAlign = TextAlign.Center)
                    val compactWord = LocalDensity.current.fontScale >= 1.3f
                    Text(
                        text = word,
                        color = colors.textPrimary,
                        style = if (compactWord) ParlorTheme.typography.headingLarge else ParlorTheme.typography.displayLarge,
                        textAlign = TextAlign.Center,
                    )
                }

                SectionDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerAvatar(
                        name = player,
                        modifier = Modifier
                            .size(44.dp)
                            .border(1.5.dp, colors.accentEmber.copy(alpha = 0.6f), CircleShape)
                            .clip(CircleShape),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(player, color = colors.textPrimary, style = ParlorTheme.typography.headingMedium)
                        Text(
                            text = stringResource(Res.string.wi_word_holder),
                            color = colors.textSecondary,
                            style = ParlorTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WordPanel(
    hero: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val compact = LocalDensity.current.fontScale >= 1.5f
    val spacing = ParlorTheme.spacing
    ParlorCard(
        modifier = Modifier.fillMaxWidth(),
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

@Composable
internal fun WordStatusPill(
    text: String,
    accent: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(ParlorTheme.radii.pill)
    val bg = if (accent) colors.surfaceHero else colors.surfaceHigher
    val stroke = if (accent) colors.borderAccent.copy(alpha = 0.55f) else colors.borderSubtle
    val fg = if (accent) colors.accentEmber else colors.textSecondary
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(ParlorTheme.borders.hairline, stroke, shape)
            .padding(horizontal = ParlorTheme.spacing.m, vertical = ParlorTheme.spacing.xs),
    ) {
        Text(
            text = text,
            style = ParlorTheme.typography.labelSmall,
            color = fg,
        )
    }
}

@Composable
internal fun WordTitle(
    text: String,
    textAlign: TextAlign? = null,
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Use a semantic heading tier on compact enlarged-text layouts; never cap the user's font scale.
        val style = if (maxWidth / fontScale < 180.dp) ParlorTheme.typography.headingLarge
            else ParlorTheme.typography.displayMedium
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
internal fun WordBody(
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

@Composable
internal fun WordButton(
    text: String,
    enabled: Boolean = true,
    secondary: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(16.dp)

    val containerColor = when {
        !enabled && secondary -> colors.surfaceInset
        !enabled -> colors.surfaceCanvas
        secondary -> colors.secondaryActionFill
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
        else -> colors.transparent
    }
    val pressedTint = if (pressed && enabled) {
        if (secondary) colors.secondaryPressTint.copy(alpha = 0.12f)
        else colors.actionPressTint
    } else {
        colors.transparent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(containerColor)
            .background(pressedTint)
            .libraryFocusOutline(shape)
            .border(ParlorTheme.borders.hairline, borderColor, shape)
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
            .padding(horizontal = ParlorTheme.spacing.m, vertical = ParlorTheme.spacing.s + ParlorTheme.spacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        ParlorActionLabel(text, contentColor)
    }
}

@Composable
internal fun WordHeaderAction(
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(ParlorTheme.radii.pill)
    Box(
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (accent) colors.surfaceHero else colors.transparent)
            .libraryFocusOutline(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = ParlorTheme.spacing.s, vertical = ParlorTheme.spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Box(if (contentDescription != label) Modifier.clearAndSetSemantics {} else Modifier) {
            ParlorActionLabel(
                label,
                if (accent) colors.accentEmber else colors.textPrimary,
                ParlorTheme.typography.labelLarge,
            )
        }
    }
}

/** A public phase indicator: never keeps an outgoing secret screen in an animation. */
@Composable
internal fun WordPhaseTrack(step: Int, label: String) {
    val colors = ParlorTheme.colors
    val duration = if (ParlorTheme.reducedMotion) 0 else 240
    val compact = LocalDensity.current.fontScale >= 1.5f
    val progress = ProgressBarRangeInfo((step + 1).toFloat(), 1f..6f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!compact) {
            Text(
                text = label,
                color = colors.accentEmber,
                style = ParlorTheme.typography.labelMedium,
                modifier = Modifier.semantics { progressBarRangeInfo = progress },
            )
        }
        // At large text, the real phase heading below already supplies the
        // title. Keep the complete progress label on the bar for assistive
        // technology instead of repeating a tall heading above every action.
        Row(
            Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {
                    if (compact) {
                        contentDescription = label
                        progressBarRangeInfo = progress
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(6) { index ->
                val target = when {
                    index == step -> colors.accentEmber
                    index < step -> colors.semanticSuccess
                    else -> colors.surfaceHigher
                }
                val color by animateColorAsState(target, tween(duration))
                Box(
                    Modifier
                        .weight(1f)
                        .height(if (index == step) 10.dp else 6.dp)
                        .clip(RoundedCornerShape(ParlorTheme.radii.pill))
                        .background(color),
                )
            }
        }
    }
}

/** Code-native stacked secret cards, with a small public-only settle on reveal. */
@Composable
internal fun WordEmblem(open: Boolean, modifier: Modifier = Modifier) {
    val colors = ParlorTheme.colors
    val angle by animateFloatAsState(if (open) 9f else -9f, tween(if (ParlorTheme.reducedMotion) 0 else 280))
    val artworkSize = if (LocalDensity.current.fontScale >= 1.5f) 56.dp else 104.dp
    Canvas(modifier.size(artworkSize).clearAndSetSemantics {}) {
        val card = Size(size.width * 0.56f, size.height * 0.74f)
        val origin = center - Offset(card.width / 2f, card.height / 2f)
        rotate(-angle) {
            drawRoundRect(
                color = colors.surfaceHigher,
                topLeft = origin - Offset(8.dp.toPx(), 0f),
                size = card,
                cornerRadius = CornerRadius(12.dp.toPx()),
            )
            drawRoundRect(
                color = colors.borderElevated,
                topLeft = origin - Offset(8.dp.toPx(), 0f),
                size = card,
                cornerRadius = CornerRadius(12.dp.toPx()),
                style = Stroke(1.2.dp.toPx()),
            )
        }
        rotate(angle) {
            drawRoundRect(
                color = if (open) colors.accentEmber else colors.surfaceHero,
                topLeft = origin,
                size = card,
                cornerRadius = CornerRadius(12.dp.toPx()),
            )
            drawRoundRect(
                color = if (open) colors.textOnAccent.copy(alpha = 0.25f) else colors.borderAccent,
                topLeft = origin,
                size = card,
                cornerRadius = CornerRadius(12.dp.toPx()),
                style = Stroke(1.5.dp.toPx()),
            )
            val glyphColor = if (open) colors.textOnAccent else colors.accentEmber
            drawRoundRect(
                color = glyphColor.copy(alpha = 0.28f),
                topLeft = origin + Offset(5.dp.toPx(), 5.dp.toPx()),
                size = Size(card.width - 10.dp.toPx(), card.height - 10.dp.toPx()),
                cornerRadius = CornerRadius(8.dp.toPx()),
                style = Stroke(1.dp.toPx()),
            )
            drawCircle(
                color = glyphColor,
                radius = 8.dp.toPx(),
                center = center - Offset(0f, 6.dp.toPx()),
                style = Stroke(2.5.dp.toPx()),
            )
            drawCircle(
                color = glyphColor,
                radius = 2.dp.toPx(),
                center = center + Offset(0f, 14.dp.toPx()),
            )
        }
    }
}

@Composable
internal fun WordScoreBar(
    label: String,
    score: Int,
    maximum: Int,
    highlight: Boolean = false,
) {
    val colors = ParlorTheme.colors
    val progress by animateFloatAsState(
        score.toFloat() / maximum.coerceAtLeast(1),
        tween(if (ParlorTheme.reducedMotion) 0 else 500),
    )
    val shape = RoundedCornerShape(ParlorTheme.radii.pill)
    val barColor: Color = if (highlight) colors.semanticSuccess else colors.accentEmber
    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs)) {
        Text(
            text = label,
            style = ParlorTheme.typography.bodyMedium,
            color = colors.textPrimary,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(shape)
                .background(colors.surfaceInset)
                .border(ParlorTheme.borders.hairline, colors.borderSubtle, shape),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(shape)
                    .background(barColor),
            )
        }
    }
}
