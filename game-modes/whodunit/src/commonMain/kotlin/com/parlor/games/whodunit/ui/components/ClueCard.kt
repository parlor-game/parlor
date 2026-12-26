package com.parlor.games.whodunit.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.TablePill
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.TabletopStock
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.case_public_evidence
import com.parlor.games.whodunit.resources.round_clue_eyebrow_label
import org.jetbrains.compose.resources.stringResource

@Composable
fun ClueCard(
    text: String,
    eyebrow: String = stringResource(Res.string.round_clue_eyebrow_label),
    modifier: Modifier = Modifier,
    showTab: Boolean = true,
) {
    val paper = TabletopStock.Paper
    val ink = TabletopStock.Ink
    val rule = TabletopStock.Rule
    val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 12.dp, bottomStart = 12.dp)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showTab) TablePill(stringResource(Res.string.case_public_evidence), TabletopStock.Tab, ink)
        Column(
            Modifier.fillMaxWidth().background(paper, shape).border(1.dp, rule, shape)
                .drawBehind {
                    val line = 1.dp.toPx()
                    val margin = 12.dp.toPx()
                    drawLine(rule, Offset(margin, size.height - margin), Offset(size.width - margin, size.height - margin), line)
                    drawLine(rule, Offset(margin, size.height - margin / 2), Offset(size.width - margin, size.height - margin / 2), line)
                }.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(eyebrow, Modifier.weight(1f).semantics { heading() }, color = ink, style = ParlorTheme.typography.labelMedium)
                Canvas(Modifier.size(16.dp, 26.dp)) {
                    drawRoundRect(ink, Offset(size.width * .23f, 1.dp.toPx()), Size(size.width * .58f, size.height * .86f),
                        CornerRadius(4.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                    drawLine(ink, Offset(size.width * .53f, size.height * .25f),
                        Offset(size.width * .53f, size.height * .68f), 1.5.dp.toPx())
                }
            }
            Text(text, color = ink, style = ParlorTheme.typography.headingMedium)
        }
    }
}
