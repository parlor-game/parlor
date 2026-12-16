package com.parlor.app.shell.results

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.parlor.app.resources.Res
import com.parlor.app.resources.share_action
import com.parlor.app.resources.share_action_description
import com.parlor.app.resources.share_privacy_note
import com.parlor.app.shell.game.LocalTableArt
import com.parlor.designsystem.components.CatalogCover
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorResultsHero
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParlorResultsHero(
            title = content.details.firstOrNull() ?: content.heading,
            eyebrow = content.heading.takeIf { content.details.isNotEmpty() },
            eyebrowHeading = true,
            subtitle = content.details.getOrNull(1).orEmpty(),
            stats = content.details.drop(2),
            artwork = {
                artwork?.let {
                    CatalogCover(it, Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(14.dp)))
                }
            },
        )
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
