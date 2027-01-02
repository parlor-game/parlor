package com.parlor.games.ghamza.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.state.Player
import com.parlor.games.ghamza.domain.WinkReport
import com.parlor.games.ghamza.resources.Res
import com.parlor.games.ghamza.resources.gh_report
import org.jetbrains.compose.resources.stringResource

/** Only the public report ledger animates; outgoing private roles never remain in composition. */
@Composable
internal fun GhamzaReportFeed(
    reports: List<WinkReport>,
    playersById: Map<PlayerId, Player>,
) {
    val recent = remember(reports) { reports.takeLast(MAX_VISIBLE_REPORTS) }
    val latest = recent.lastOrNull() ?: return
    val older = remember(recent) { recent.dropLast(1).asReversed() }
    val colors = ParlorTheme.colors
    val cardRadius = ParlorTheme.radii.card
    val shape = remember(cardRadius) { RoundedCornerShape(cardRadius) }
    val duration = if (ParlorTheme.reducedMotion) 0 else FEED_ANIMATION_MS

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceHero)
            .border(ParlorTheme.borders.hairline, colors.borderAccent.copy(alpha = 0.5f), shape)
            .padding(ParlorTheme.spacing.m),
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
    ) {
        // Keep the newest report row stably mounted so assistive tech announces only the new entry.
        GhamzaReportRow(
            report = latest,
            playersById = playersById,
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        )
        AnimatedContent(
            targetState = older,
            transitionSpec = { fadeIn(tween(duration)) togetherWith fadeOut(tween(duration)) },
        ) { previousReports ->
            if (previousReports.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
                    previousReports.forEach { report ->
                        GhamzaReportRow(report = report, playersById = playersById)
                    }
                }
            }
        }
    }
}

@Composable
private fun GhamzaReportRow(
    report: WinkReport,
    playersById: Map<PlayerId, Player>,
    modifier: Modifier = Modifier,
) {
    val displayName = playersById[report.player]?.displayName?.asBidiArgument().orEmpty()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(ParlorTheme.iconSize.xxs)
                .clip(CircleShape)
                .background(ParlorTheme.colors.accentEmber),
        )
        GhamzaBody(
            text = stringResource(Res.string.gh_report, displayName, report.attempt),
            emphasized = true,
        )
    }
}

@Composable
internal fun GhamzaAttemptMarks(remaining: Int, total: Int) {
    val colors = ParlorTheme.colors
    val remainingState = rememberUpdatedState(remaining)
    val accentState = rememberUpdatedState(colors.accentEmber)
    val mutedState = rememberUpdatedState(colors.textTertiary)
    val onAccentState = rememberUpdatedState(colors.textOnAccent)
    Spacer(
        modifier = Modifier
            .size((total * 22).dp, 24.dp)
            .clearAndSetSemantics {}
            .drawWithCache {
                val unit = 1.dp.toPx()
                val unlitStroke = Stroke(1.5f * unit)
                val radius = 9 * unit
                val eyeRadius = 1.5f * unit
                val winkStroke = 2 * unit
                val mouthStroke = 1.5f * unit
                val isRtl = layoutDirection == LayoutDirection.Rtl
                onDrawBehind {
                    val litCount = remainingState.value
                    val accent = accentState.value
                    val muted = mutedState.value
                    val onAccent = onAccentState.value
                    repeat(total) { index ->
                        val slot = if (isRtl) total - 1 - index else index
                        val x = slot * 22 * unit
                        val lit = index < litCount
                        val color = if (lit) accent else muted
                        drawCircle(
                            color = color,
                            radius = radius,
                            center = Offset(x + 11 * unit, 12 * unit),
                            style = if (lit) Fill else unlitStroke,
                        )
                        val ink = if (lit) onAccent else color
                        drawCircle(ink, eyeRadius, Offset(x + 8 * unit, 10 * unit))
                        drawLine(
                            color = ink,
                            start = Offset(x + 13 * unit, 10 * unit),
                            end = Offset(x + 16 * unit, 9 * unit),
                            strokeWidth = winkStroke,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = ink,
                            start = Offset(x + 9 * unit, 15 * unit),
                            end = Offset(x + 13 * unit, 15 * unit),
                            strokeWidth = mouthStroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
    )
}

private const val MAX_VISIBLE_REPORTS = 3
private const val FEED_ANIMATION_MS = 200
