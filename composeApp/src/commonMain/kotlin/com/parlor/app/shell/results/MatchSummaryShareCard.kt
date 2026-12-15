package com.parlor.app.shell.results

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.share_action
import com.parlor.app.resources.share_action_description
import com.parlor.app.resources.share_privacy_note
import com.parlor.app.shell.game.LocalTableArt
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MatchSummaryShareCard(outcome: PublicMatchOutcome) {
    formatMatchShareCard(outcome)?.let { SummaryShareCard(it, LocalTableArt.current) }
}

@Composable
internal fun SummaryShareCard(content: ShareCardContent, artwork: ParlorArtwork? = null) {
    val share = LocalResultShareAction.current
    val colors = ParlorTheme.colors
    val ink = if (artwork == null) colors.textPrimary else colors.coverScreenTextPrimary
    Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
        ParlorCard(Modifier.fillMaxWidth(), contentPadding = 0.dp) {
            Column(Modifier.fillMaxWidth().background(artwork?.pigment ?: colors.surfaceElevated)) {
                artwork?.let {
                    CatalogCover(it, Modifier.fillMaxWidth().padding(6.dp).height(124.dp).clip(RoundedCornerShape(14.dp)))
                }
                TicketPerforation()
                Column(Modifier.padding(ParlorTheme.spacing.m), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(content.heading, Modifier.semantics { heading() }, color = ink, style = ParlorTheme.typography.headingMedium)
                    content.details.forEach { line ->
                        Text(line, color = ink, style = ParlorTheme.typography.headingLarge)
                    }
                    TicketStripes(ink)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(ParlorIcons.Lock, null, tint = colors.textSecondary)
            Text(stringResource(Res.string.share_privacy_note), style = ParlorTheme.typography.bodySmall, color = colors.textSecondary)
        }
        if (share != null) {
            val label = stringResource(Res.string.share_action)
            ParlorButton(label, { share.request(content.payload, label) }, stringResource(Res.string.share_action_description),
                modifier = Modifier.fillMaxWidth(), enabled = !share.inFlight, icon = ParlorIcons.Share)
        }
    }
}

@Composable
private fun TicketPerforation() {
    val canvas = ParlorTheme.colors.surfaceCanvas
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        drawCircle(canvas, size.height / 2, Offset(0f, center.y))
        drawCircle(canvas, size.height / 2, Offset(size.width, center.y))
        drawLine(canvas, Offset(0f, center.y), Offset(size.width, center.y),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
    }
}

/** Fixed ornaments independent of the share payload and room identity. */
@Composable
private fun TicketStripes(ink: Color) {
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val step = 8.dp.toPx()
        var start = 0f
        while (start < size.width) {
            drawRect(ink, Offset(start, 0f), Size(2.dp.toPx(), size.height))
            drawRect(ink, Offset(start + 4.dp.toPx(), 0f), Size(1.dp.toPx(), size.height))
            start += step
        }
    }
}
