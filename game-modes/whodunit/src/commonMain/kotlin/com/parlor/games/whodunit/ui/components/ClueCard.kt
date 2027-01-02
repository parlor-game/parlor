package com.parlor.games.whodunit.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.TablePill
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.icons.ParlorArtwork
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
    caseDirection: TextDirection = TextDirection.Content,
) {
    val paper = TabletopStock.Paper
    val ink = TabletopStock.Ink
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showTab) TablePill(stringResource(Res.string.case_public_evidence), TabletopStock.Tab, ink)
        Column(
            Modifier.fillMaxWidth().background(paper, CLUE_CARD_SHAPE).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(eyebrow, Modifier.weight(1f).semantics { heading() }, color = ink, style = ParlorTheme.typography.labelLarge)
                CatalogArtworkBadge(ParlorArtwork.CaseFile, Modifier.size(42.dp))
            }
            Text(
                text = text,
                color = ink,
                style = ParlorTheme.typography.headingMedium.copy(textDirection = caseDirection),
            )
        }
    }
}

private val CLUE_CARD_SHAPE = RoundedCornerShape(20.dp)
