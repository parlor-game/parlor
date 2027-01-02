package com.parlor.games.lastlight.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.ParlorColors
import com.parlor.games.lastlight.domain.rules.LastLightRules
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.game_fuse_burnout
import com.parlor.games.lastlight.resources.game_fuse_explainer_title
import com.parlor.games.lastlight.resources.game_fuse_hidden_point
import com.parlor.games.lastlight.resources.game_fuse_safe_test
import com.parlor.games.lastlight.resources.game_fuse_summary
import com.parlor.games.lastlight.resources.game_fuse_tests
import com.parlor.games.lastlight.resources.game_fuse_untested
import com.parlor.games.lastlight.ui.theme.LastLightColors
import org.jetbrains.compose.resources.stringResource

internal enum class FuseChamberState { Untested, Safe, Burnout }

@Immutable
private data class FusePalette(
    val body: Color,
    val rimLight: Color,
    val safe: Color,
    val burnout: Color,
    val untested: Color,
    val untestedBorder: Color,
    val symbolOnChamber: Color,
)

private fun ParlorColors.toFusePalette() = FusePalette(
    body = surfaceInset,
    rimLight = borderElevated,
    safe = semanticSuccess,
    burnout = semanticDanger,
    untested = surfaceCanvas,
    untestedBorder = textSecondary,
    symbolOnChamber = textOnAccent,
)

/** A history of public tests, never a prediction of the hidden burnout chamber. */
internal fun fuseChambers(attempts: Int, burnedOut: Boolean): List<FuseChamberState> =
    List(LastLightRules.FUSE_LIGHTS) { index ->
        when {
            burnedOut && index == attempts - 1 -> FuseChamberState.Burnout
            index < attempts -> FuseChamberState.Safe
            else -> FuseChamberState.Untested
        }
    }

/** Six windows in the seat lantern record public tests in reading order. */
@Composable
internal fun FuseCylinder(attempts: Int, burnedOut: Boolean, modifier: Modifier = Modifier) {
    val tests = stringResource(Res.string.game_fuse_tests, attempts)
    val state = stringResource(
        when {
            burnedOut -> Res.string.game_fuse_burnout
            attempts > 0 -> Res.string.game_fuse_safe_test
            else -> Res.string.game_fuse_untested
        },
    )
    val description = stringResource(Res.string.game_fuse_summary, tests, state)
    val chambers = remember(attempts, burnedOut) { fuseChambers(attempts, burnedOut) }
    val colors = ParlorTheme.colors
    val palette = remember(colors) { colors.toFusePalette() }
    Spacer(
        modifier
            .clearAndSetSemantics { contentDescription = description }
            .drawWithCache {
                val u = size.minDimension / 24f
                val frame = if (burnedOut) palette.burnout else palette.rimLight
                val shell = CornerRadius(3 * u)
                val bodyTopLeft = Offset(2 * u, 4 * u)
                val bodySize = Size(20 * u, 18 * u)
                val bodyStroke = Stroke(u)
                val handleStart = Offset(8 * u, 2 * u)
                val handleEnd = Offset(16 * u, 2 * u)
                val handleStroke = 2 * u
                val chamberRadius = 2.1f * u
                val chamberBorderStroke = Stroke(chamberRadius * 0.14f)
                val chamberSymbolStroke = chamberRadius * 0.23f
                val positions = Array(chambers.size) { index ->
                    Offset((6 + (index % 3) * 6) * u, (9 + (index / 3) * 7) * u)
                }
                onDrawBehind {
                    drawRoundRect(palette.body, bodyTopLeft, bodySize, shell)
                    drawRoundRect(frame, bodyTopLeft, bodySize, shell, style = bodyStroke)
                    drawLine(frame, handleStart, handleEnd, handleStroke, StrokeCap.Round)
                    chambers.forEachIndexed { index, chamber ->
                        drawFuseChamber(
                            state = chamber,
                            position = positions[index],
                            radius = chamberRadius,
                            palette = palette,
                            borderStroke = chamberBorderStroke,
                            symbolStroke = chamberSymbolStroke,
                        )
                    }
                }
            },
    )
}

private fun DrawScope.drawFuseChamber(
    state: FuseChamberState,
    position: Offset,
    radius: Float,
    palette: FusePalette,
    borderStroke: Stroke,
    symbolStroke: Float,
) {
    val color = when (state) {
        FuseChamberState.Untested -> palette.untested
        FuseChamberState.Safe -> palette.safe
        FuseChamberState.Burnout -> palette.burnout
    }
    drawCircle(color, radius, position)
    drawCircle(
        if (state == FuseChamberState.Untested) palette.untestedBorder else color,
        radius,
        position,
        style = borderStroke,
    )
    when (state) {
        FuseChamberState.Untested -> Unit
        FuseChamberState.Safe -> {
            drawLine(
                palette.symbolOnChamber,
                position + Offset(-0.5f, 0f) * radius,
                position + Offset(-0.1f, 0.4f) * radius,
                symbolStroke,
                StrokeCap.Round,
            )
            drawLine(
                palette.symbolOnChamber,
                position + Offset(-0.1f, 0.4f) * radius,
                position + Offset(0.5f, -0.4f) * radius,
                symbolStroke,
                StrokeCap.Round,
            )
        }
        FuseChamberState.Burnout -> {
            drawLine(
                palette.symbolOnChamber,
                position + Offset(-0.4f, -0.4f) * radius,
                position + Offset(0.4f, 0.4f) * radius,
                symbolStroke,
                StrokeCap.Round,
            )
            drawLine(
                palette.symbolOnChamber,
                position + Offset(-0.4f, 0.4f) * radius,
                position + Offset(0.4f, -0.4f) * radius,
                symbolStroke,
                StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun FuseLegend(modifier: Modifier = Modifier, compact: Boolean = false) {
    val colors = ParlorTheme.colors
    val palette = remember(colors) { colors.toFusePalette() }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
    ) {
        FuseChamberState.entries.forEach { state ->
            val label = stringResource(
                when (state) {
                    FuseChamberState.Untested -> Res.string.game_fuse_untested
                    FuseChamberState.Safe -> Res.string.game_fuse_safe_test
                    FuseChamberState.Burnout -> Res.string.game_fuse_burnout
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Spacer(
                    Modifier
                        .size(if (compact) 12.dp else 14.dp)
                        .clearAndSetSemantics { }
                        .drawWithCache {
                            val radius = size.minDimension * 0.44f
                            val borderStroke = Stroke(radius * 0.14f)
                            val symbolStroke = radius * 0.23f
                            val centerOffset = Offset(size.width / 2f, size.height / 2f)
                            onDrawBehind {
                                drawFuseChamber(state, centerOffset, radius, palette, borderStroke, symbolStroke)
                            }
                        },
                )
                Text(
                    label,
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                    color = LastLightColors.Muted,
                )
            }
        }
    }
}

@Composable
internal fun FuseExplanation(modifier: Modifier = Modifier, compact: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)) {
        Text(
            stringResource(Res.string.game_fuse_explainer_title),
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall,
            color = LastLightColors.Paper,
        )
        Text(
            stringResource(Res.string.game_fuse_hidden_point),
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
            color = LastLightColors.Muted,
        )
    }
}

/** Six wicks record the acting seat's completed tests. All untested positions use the same outline. */
@Composable
internal fun FlameFuse(attempts: Int, burnedOut: Boolean, modifier: Modifier) {
    val chambers = remember(attempts, burnedOut) { fuseChambers(attempts, burnedOut) }
    val label = stringResource(Res.string.game_fuse_tests, attempts)
    val colors = ParlorTheme.colors
    Spacer(
        modifier
            .clearAndSetSemantics { contentDescription = label }
            .drawWithCache {
                val w = size.width / chambers.size
                val h = minOf(size.height, w * 1.5f)
                val topOffset = (size.height - h) / 2f
                val outlineStroke = Stroke(1.dp.toPx())
                val dotRadius = w * .15f
                val dotCenter = Offset(w * .5f, h * .70f)
                val flame = Path().apply {
                    moveTo(w * .50f, 0f)
                    cubicTo(w * .60f, h * .40f, w, h * .54f, w * .87f, h * .76f)
                    cubicTo(w * .70f, h * 1.12f, w * .18f, h, w * .12f, h * .71f)
                    cubicTo(0f, h * .49f, w * .43f, h * .30f, w * .50f, 0f)
                    close()
                }
                onDrawBehind {
                    chambers.forEachIndexed { index, chamber ->
                        translate(index * w, topOffset) {
                            val ink = when (chamber) {
                                FuseChamberState.Safe -> colors.accentEmber
                                FuseChamberState.Burnout -> colors.semanticDanger
                                FuseChamberState.Untested -> colors.textSecondary
                            }
                            drawPath(flame, ink, style = if (chamber == FuseChamberState.Untested) outlineStroke else Fill)
                            if (chamber == FuseChamberState.Burnout) {
                                drawCircle(colors.textOnAccent, dotRadius, dotCenter)
                            }
                        }
                    }
                }
            },
    )
}
