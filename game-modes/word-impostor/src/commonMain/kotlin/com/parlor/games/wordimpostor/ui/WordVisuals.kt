package com.parlor.games.wordimpostor.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.backdrop.tableScene
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorActionLabel
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.SectionDivider
import com.parlor.designsystem.components.StickyActionBar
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
import kotlinx.coroutines.launch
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
    val topFadeBrush = remember(colors.surfaceCanvas) {
        Brush.verticalGradient(
            0f to colors.surfaceCanvas,
            1f to colors.surfaceCanvas.copy(alpha = 0f),
        )
    }
    val bottomFadeBrush = remember(colors.surfaceCanvas) {
        Brush.verticalGradient(
            0f to colors.surfaceCanvas.copy(alpha = 0f),
            1f to colors.surfaceCanvas,
        )
    }
    Box(
        modifier
            .fillMaxSize()
            .background(colors.surfaceCanvas)
            .tableScene(TablePrint.Waves, colors.accentEmber),
        contentAlignment = Alignment.TopCenter,
    ) {
        // Keep the scrollable body in a single stable slot so toggling a ballot confirmation
        // never disposes or resets voting/reveal child state.
        Layout(
            content = {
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
                Box(Modifier.fillMaxWidth()) {
                    if (ballotAction != null) {
                        StickyActionBar(content = ballotAction)
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val contentMeasurable = measurables[0]
            val actionsMeasurable = measurables[1]
            val boundedHeight = constraints.hasBoundedHeight
            val actionMaxHeight = if (boundedHeight) constraints.maxHeight / 2 else Constraints.Infinity
            val actionsPlaceable = actionsMeasurable.measure(
                constraints.copy(minWidth = 0, minHeight = 0, maxHeight = actionMaxHeight),
            )
            val remainingHeight = if (boundedHeight) {
                (constraints.maxHeight - actionsPlaceable.height).coerceAtLeast(0)
            } else {
                Constraints.Infinity
            }
            val contentPlaceable = contentMeasurable.measure(
                constraints.copy(minWidth = 0, minHeight = 0, maxHeight = remainingHeight),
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
                    .background(topFadeBrush),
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
                        .background(bottomFadeBrush),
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
private val PHASE_ACTIVE_HEIGHT = 10.dp
private val PHASE_INACTIVE_HEIGHT = 6.dp
private val SCORE_BAR_HEIGHT = 6.dp
private const val PHASE_STEP_COUNT = 6
private const val EMBLEM_ANGLE = -9f
private val CollectorCardShape = RoundedCornerShape(24.dp)
private val CollectorPlaqueShape = RoundedCornerShape(18.dp)
private val WordButtonShape = RoundedCornerShape(16.dp)
private val PillShape = RoundedCornerShape(percent = 50)
private val InstantFloatSpec = tween<Float>(0)
private val ScoreBarSpec = tween<Float>(500)
private val InstantColorSpec = tween<Color>(0)
private val PhaseTrackSpec = tween<Color>(240)

/** Only composed after the player's local reveal gate opens. No outgoing face is retained for animation. */
@Composable
internal fun WordCollectorFace(topic: String, word: String, player: String, progress: String) {
    ParlorAccentScope(ParlorAccent.Cobalt) {
        val colors = ParlorTheme.colors
        val wash = remember(colors.accentEmber, colors.surfaceElevated) {
            Brush.verticalGradient(
                listOf(colors.accentEmber.copy(alpha = 0.16f), colors.surfaceElevated, colors.surfaceElevated),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CollectorCardShape)
                .background(wash)
                .border(1.5.dp, colors.accentEmber.copy(alpha = 0.65f), CollectorCardShape)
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
                    TablePill(topic, colors.accentEmber, colors.textOnAccent)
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
                        .clip(CollectorPlaqueShape)
                        .background(colors.surfaceInset)
                        .border(1.dp, colors.accentEmber.copy(alpha = 0.35f), CollectorPlaqueShape)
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
    val bg = if (accent) colors.surfaceHero else colors.surfaceHigher
    val stroke = if (accent) colors.borderAccent.copy(alpha = 0.55f) else colors.borderSubtle
    val fg = if (accent) colors.accentEmber else colors.textSecondary
    Box(
        modifier = modifier
            .clip(PillShape)
            .background(bg)
            .border(ParlorTheme.borders.hairline, stroke, PillShape)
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
    val pressTint = if (secondary) colors.secondaryPressTint.copy(alpha = 0.12f) else colors.actionPressTint
    val pressIndication = remember(pressTint) { WordPressTintIndication(pressTint) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(WordButtonShape)
            .background(containerColor)
            .libraryFocusOutline(WordButtonShape)
            .border(ParlorTheme.borders.hairline, borderColor, WordButtonShape)
            .clickable(
                interactionSource = interaction,
                indication = if (enabled) pressIndication else null,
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

private class WordPressTintIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        WordPressTintNode(interactionSource, color)

    override fun equals(other: Any?): Boolean =
        this === other || (other is WordPressTintIndication && color == other.color)

    override fun hashCode(): Int = color.hashCode()
}

private class WordPressTintNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
) : Modifier.Node(), DrawModifierNode {
    private var pressed = false

    override fun onAttach() {
        coroutineScope.launch {
            var pressCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressCount++
                    is PressInteraction.Release, is PressInteraction.Cancel ->
                        pressCount = (pressCount - 1).coerceAtLeast(0)
                }
                val isPressed = pressCount > 0
                if (pressed != isPressed) {
                    pressed = isPressed
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        if (pressed) {
            drawRect(color = color)
        }
        drawContent()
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
    val hasDistinctDescription = contentDescription != label
    Box(
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clip(PillShape)
            .background(if (accent) colors.surfaceHero else colors.transparent)
            .libraryFocusOutline(PillShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                if (hasDistinctDescription) {
                    this.contentDescription = contentDescription
                }
            }
            .padding(horizontal = ParlorTheme.spacing.s, vertical = ParlorTheme.spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Box(if (hasDistinctDescription) Modifier.clearAndSetSemantics {} else Modifier) {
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
    val colorSpec = if (ParlorTheme.reducedMotion) InstantColorSpec else PhaseTrackSpec
    val gap = ParlorTheme.spacing.xs
    val compact = LocalDensity.current.fontScale >= 1.5f
    val progress = ProgressBarRangeInfo((step + 1).toFloat(), 1f..PHASE_STEP_COUNT.toFloat())
    val segmentColors = List(PHASE_STEP_COUNT) { index ->
        val target = when {
            index == step -> colors.accentEmber
            index < step -> colors.semanticSuccess
            else -> colors.surfaceHigher
        }
        animateColorAsState(target, colorSpec)
    }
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
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(PHASE_ACTIVE_HEIGHT)
                .clearAndSetSemantics {
                    if (compact) {
                        contentDescription = label
                        progressBarRangeInfo = progress
                    }
                }
                .drawWithCache {
                    val gapPx = gap.toPx()
                    val activeHeight = PHASE_ACTIVE_HEIGHT.toPx()
                    val inactiveHeight = PHASE_INACTIVE_HEIGHT.toPx()
                    val activeCorner = CornerRadius(activeHeight / 2f, activeHeight / 2f)
                    val inactiveCorner = CornerRadius(inactiveHeight / 2f, inactiveHeight / 2f)
                    val segmentWidth = ((size.width - gapPx * (PHASE_STEP_COUNT - 1)) / PHASE_STEP_COUNT)
                        .coerceAtLeast(0f)
                    val activeSize = Size(segmentWidth, activeHeight)
                    val inactiveSize = Size(segmentWidth, inactiveHeight)
                    val activeTop = (size.height - activeHeight) / 2f
                    val inactiveTop = (size.height - inactiveHeight) / 2f
                    val isRtl = layoutDirection == LayoutDirection.Rtl
                    val segmentOrigins = Array(PHASE_STEP_COUNT) { index ->
                        val slot = if (isRtl) PHASE_STEP_COUNT - 1 - index else index
                        val left = slot * (segmentWidth + gapPx)
                        Offset(left, if (index == step) activeTop else inactiveTop)
                    }
                    onDrawBehind {
                        for (index in 0 until PHASE_STEP_COUNT) {
                            val isActive = index == step
                            drawRoundRect(
                                color = segmentColors[index].value,
                                topLeft = segmentOrigins[index],
                                size = if (isActive) activeSize else inactiveSize,
                                cornerRadius = if (isActive) activeCorner else inactiveCorner,
                            )
                        }
                    }
                },
        )
    }
}

/** Code-native stacked secret cards emblem for non-asker waiting surfaces. */
@Composable
internal fun WordEmblem(modifier: Modifier = Modifier) {
    val colors = ParlorTheme.colors
    val artworkSize = if (LocalDensity.current.fontScale >= 1.5f) 56.dp else 104.dp
    Spacer(
        modifier
            .size(artworkSize)
            .clearAndSetSemantics {}
            .drawWithCache {
                val card = Size(size.width * 0.56f, size.height * 0.74f)
                val origin = Offset((size.width - card.width) / 2f, (size.height - card.height) / 2f)
                val backOrigin = origin - Offset(8.dp.toPx(), 0f)
                val cardCorner = CornerRadius(12.dp.toPx())
                val innerInset = 5.dp.toPx()
                val innerOrigin = origin + Offset(innerInset, innerInset)
                val innerSize = Size(card.width - innerInset * 2f, card.height - innerInset * 2f)
                val innerCorner = CornerRadius(8.dp.toPx())
                val backStroke = Stroke(1.2.dp.toPx())
                val frontStroke = Stroke(1.5.dp.toPx())
                val innerStroke = Stroke(1.dp.toPx())
                val ringStroke = Stroke(2.5.dp.toPx())
                val ringRadius = 8.dp.toPx()
                val dotRadius = 2.dp.toPx()
                val centerPoint = Offset(size.width / 2f, size.height / 2f)
                val ringCenter = centerPoint - Offset(0f, 6.dp.toPx())
                val dotCenter = centerPoint + Offset(0f, 14.dp.toPx())
                val innerGlyphColor = colors.accentEmber.copy(alpha = 0.28f)
                onDrawBehind {
                    rotate(-EMBLEM_ANGLE) {
                        drawRoundRect(
                            color = colors.surfaceHigher,
                            topLeft = backOrigin,
                            size = card,
                            cornerRadius = cardCorner,
                        )
                        drawRoundRect(
                            color = colors.borderElevated,
                            topLeft = backOrigin,
                            size = card,
                            cornerRadius = cardCorner,
                            style = backStroke,
                        )
                    }
                    rotate(EMBLEM_ANGLE) {
                        drawRoundRect(
                            color = colors.surfaceHero,
                            topLeft = origin,
                            size = card,
                            cornerRadius = cardCorner,
                        )
                        drawRoundRect(
                            color = colors.borderAccent,
                            topLeft = origin,
                            size = card,
                            cornerRadius = cardCorner,
                            style = frontStroke,
                        )
                        drawRoundRect(
                            color = innerGlyphColor,
                            topLeft = innerOrigin,
                            size = innerSize,
                            cornerRadius = innerCorner,
                            style = innerStroke,
                        )
                        drawCircle(
                            color = colors.accentEmber,
                            radius = ringRadius,
                            center = ringCenter,
                            style = ringStroke,
                        )
                        drawCircle(
                            color = colors.accentEmber,
                            radius = dotRadius,
                            center = dotCenter,
                        )
                    }
                }
            },
    )
}

@Composable
internal fun WordScoreBar(
    label: String,
    score: Int,
    maximum: Int,
    highlight: Boolean = false,
) {
    val colors = ParlorTheme.colors
    val hairline = ParlorTheme.borders.hairline
    val progressState = animateFloatAsState(
        targetValue = (score.toFloat() / maximum.coerceAtLeast(1)).coerceIn(0f, 1f),
        animationSpec = if (ParlorTheme.reducedMotion) InstantFloatSpec else ScoreBarSpec,
    )
    val trackColor = colors.surfaceInset
    val borderColor = colors.borderSubtle
    val barColor = if (highlight) colors.semanticSuccess else colors.accentEmber
    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.xs)) {
        Text(
            text = label,
            style = ParlorTheme.typography.bodyMedium,
            color = colors.textPrimary,
        )
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(SCORE_BAR_HEIGHT)
                .drawWithCache {
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    val strokeWidth = hairline.toPx()
                    val halfStroke = strokeWidth / 2f
                    val borderTopLeft = Offset(halfStroke, halfStroke)
                    val borderSize = Size(
                        width = (size.width - strokeWidth).coerceAtLeast(0f),
                        height = (size.height - strokeWidth).coerceAtLeast(0f),
                    )
                    val borderStroke = Stroke(width = strokeWidth)
                    onDrawBehind {
                        drawRoundRect(
                            color = trackColor,
                            cornerRadius = corner,
                        )
                        val fraction = progressState.value.coerceIn(0f, 1f)
                        val fillWidth = size.width * fraction
                        if (fillWidth > 0f) {
                            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - fillWidth else 0f
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(left, 0f),
                                size = Size(fillWidth, size.height),
                                cornerRadius = corner,
                            )
                        }
                        drawRoundRect(
                            color = borderColor,
                            topLeft = borderTopLeft,
                            size = borderSize,
                            cornerRadius = corner,
                            style = borderStroke,
                        )
                    }
                },
        )
    }
}
