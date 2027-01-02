package com.parlor.games.lastlight.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.TablePrint
import com.parlor.designsystem.backdrop.tableScene
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.designsystem.tokens.isLight
import com.parlor.games.lastlight.domain.model.CardRank
import com.parlor.games.lastlight.ui.theme.LastLightColors
import com.parlor.games.lastlight.ui.theme.LastLightTheme
import kotlin.math.abs

internal val LocalTableBackdropPresent = staticCompositionLocalOf { false }

/** One edge-to-edge painting for chrome, private handoff, play and results. */
@Composable
internal fun TableBackdrop(modifier: Modifier = Modifier, felt: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    if (felt && ParlorTheme.colors.isLight) {
        ParlorTheme(themeMode = ThemeMode.Dark, reducedMotion = ParlorTheme.reducedMotion) {
            LastLightTheme { TableBackdrop(modifier, felt = true, content = content) }
        }
        return
    }
    val colors = ParlorTheme.colors
    val isRoot = !LocalTableBackdropPresent.current
    val backdrop = if (!isRoot) {
        modifier
    } else {
        (if (felt) modifier.tableFelt().tableScene(TablePrint.Sparks, colors.accentEmber)
            else modifier.background(colors.surfaceCanvas).tableScene(TablePrint.Sparks, colors.accentEmber)).testTag("game-table-backdrop")
    }
    Box(backdrop) {
        if (isRoot && felt) {
            Box(Modifier.matchParentSize().statusBarsPadding().tableRail())
        }
        CompositionLocalProvider(
            LocalTableBackdropPresent provides true,
            LocalContentColor provides colors.textPrimary,
        ) { content() }
    }
}

/** Contained panels share the table palette without restarting the full-screen lighting. */
@Composable
internal fun TablePanel(
    modifier: Modifier = Modifier,
    accent: Color = LastLightColors.Divider,
    padding: Dp = 18.dp,
    opaque: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(ParlorTheme.radii.elevated)
    Column(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                val fill = Brush.linearGradient(
                    listOf(
                        colors.surfaceElevated.copy(alpha = 1f),
                        if (opaque) {
                            colors.surfaceHero.copy(alpha = 1f)
                        } else {
                            colors.surfaceHero.copy(alpha = 0.88f)
                        },
                    ),
                )
                onDrawBehind { drawRect(fill) }
            }
            .border(ParlorTheme.borders.hairline, accent, shape)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/** Static lighting, not an infinite animation or a clock-driven composition. */
private fun Modifier.tableFelt(): Modifier = drawWithCache {
    val felt = Brush.radialGradient(
        listOf(Color(0xFF41203F), Color(0xFF221835), Color(0xFF130E24)),
        radius = size.maxDimension.coerceAtLeast(1f) * .62f,
    )
    onDrawBehind { drawRect(felt) }
}

private fun Modifier.tableRail(): Modifier = drawWithCache {
    val rail = 6.dp.toPx()
    val corner = CornerRadius(22.dp.toPx())
    val stroke = Stroke(1.dp.toPx())
    onDrawBehind {
        drawRoundRect(
            Color(0x47FFA289),
            Offset(rail, rail),
            Size((size.width - rail * 2).coerceAtLeast(0f), (size.height - rail * 2).coerceAtLeast(0f)),
            corner,
            style = stroke,
        )
    }
}

@Composable
internal fun TableRankSeal(rank: CardRank, modifier: Modifier = Modifier) {
    val accent = ParlorTheme.colors.accentEmber
    val onAccent = ParlorTheme.colors.textOnAccent
    Box(modifier.clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val radius = size.minDimension / 2f
                    val strokePx = 1.dp.toPx()
                    val stroke = Stroke(strokePx)
                    val outerColor = accent.copy(alpha = 0.55f)
                    val outerRadius = radius - strokePx
                    val innerRadius = radius * 0.78f
                    val ringColor = onAccent.copy(alpha = 0.22f)
                    val ringRadius = radius * 0.68f
                    onDrawBehind {
                        drawCircle(outerColor, outerRadius, style = stroke)
                        drawCircle(accent, innerRadius)
                        drawCircle(ringColor, ringRadius, style = stroke)
                    }
                },
        )
        RankSymbol(rank, Modifier.fillMaxSize(0.56f), tint = onAccent)
    }
}

/** Shows only the public size of the latest claim; an opening round has no pretend played cards. */
@Composable
internal fun ClaimPile(count: Int, modifier: Modifier = Modifier) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val borderColor = ParlorTheme.colors.surfacePaper.copy(alpha = 0.65f)
    Box(
        modifier
            .clearAndSetSemantics { }
            .drawWithCache {
                if (count <= 0) {
                    onDrawBehind { }
                } else {
                    val cardW = size.width * 0.42f
                    val cardH = cardW * 1.5f
                    val cardCache = buildCardBackCache(cardW, cardH)
                    val yStepPx = 2.dp.toPx()
                    val borderCorner = CornerRadius(4.dp.toPx())
                    val borderStroke = Stroke(1.dp.toPx())
                    val shadowOffset = Offset(0f, 2.dp.toPx())
                    val shadowColor = Color.Black.copy(alpha = 0.30f)
                    val centerX = size.width / 2f
                    val centerY = size.height / 2f
                    val lefts = FloatArray(count)
                    val tops = FloatArray(count)
                    val angles = FloatArray(count)
                    for (index in 0 until count) {
                        val position = index - (count - 1) / 2f
                        lefts[index] = centerX + cardW * (position * 0.34f) * direction - cardW / 2f
                        tops[index] = centerY + yStepPx * abs(position) - cardH / 2f
                        angles[index] = position * 13f * direction
                    }
                    onDrawBehind {
                        for (index in 0 until count) {
                            withTransform({
                                translate(left = lefts[index], top = tops[index])
                                rotate(degrees = angles[index], pivot = cardCache.center)
                            }) {
                                drawRoundRect(shadowColor, shadowOffset, cardCache.size, borderCorner)
                                drawCachedCardBack(cardCache)
                                drawRoundRect(
                                    borderColor,
                                    size = cardCache.size,
                                    cornerRadius = borderCorner,
                                    style = borderStroke,
                                )
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        repeat(count) { index ->
            Box(Modifier.size(1.dp).testTag("game-claim-back-$index"))
        }
    }
}
