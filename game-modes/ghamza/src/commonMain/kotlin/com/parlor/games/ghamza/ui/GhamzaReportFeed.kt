package com.parlor.games.ghamza.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.ghamza.resources.Res
import com.parlor.games.ghamza.resources.gh_report
import org.jetbrains.compose.resources.stringResource

/** Only the public report ledger animates; outgoing private roles never remain in composition. */
@Composable
internal fun GhamzaReportFeed(state: GhamzaState) {
    val colors = ParlorTheme.colors
    val duration = if (ParlorTheme.reducedMotion) 0 else 200
    AnimatedContent(
        targetState = state.public.recentReports.takeLast(3),
        transitionSpec = { fadeIn(tween(duration)) togetherWith fadeOut(tween(duration)) },
    ) { reports ->
        if (reports.isNotEmpty()) {
            val shape = RoundedCornerShape(ParlorTheme.radii.card)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surfaceHero)
                    .border(ParlorTheme.borders.hairline, colors.borderAccent.copy(alpha = 0.5f), shape)
                    .padding(ParlorTheme.spacing.m)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
            ) {
                reports.asReversed().forEach { report ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(ParlorTheme.iconSize.xxs)
                                .clip(RoundedCornerShape(ParlorTheme.radii.pill))
                                .background(colors.accentEmber),
                        )
                        GhamzaBody(
                            text = stringResource(
                                Res.string.gh_report,
                                state.players.first { it.id == report.player }.displayName.asBidiArgument(),
                                report.attempt,
                            ),
                            emphasized = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GhamzaAttemptMarks(remaining: Int, total: Int) {
    val colors = ParlorTheme.colors
    Canvas(Modifier.size((total * 22).dp, 24.dp).clearAndSetSemantics {}) {
        val unit = 1.dp.toPx()
        repeat(total) { index ->
            val x = index * 22 * unit
            val lit = index < remaining
            val color = if (lit) colors.accentEmber else colors.textTertiary
            drawCircle(color, 9 * unit, Offset(x + 10 * unit, 12 * unit), style = if (lit) Fill else Stroke(1.5f * unit))
            val ink = if (lit) colors.textOnAccent else color
            drawCircle(ink, 1.5f * unit, Offset(x + 7 * unit, 10 * unit))
            drawLine(ink, Offset(x + 12 * unit, 10 * unit), Offset(x + 15 * unit, 9 * unit), 2 * unit, StrokeCap.Round)
            drawLine(ink, Offset(x + 8 * unit, 15 * unit), Offset(x + 12 * unit, 15 * unit), 1.5f * unit, StrokeCap.Round)
        }
    }
}
