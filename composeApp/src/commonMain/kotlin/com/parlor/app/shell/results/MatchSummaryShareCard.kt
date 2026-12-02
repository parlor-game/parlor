package com.parlor.app.shell.results

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.parlor.app.resources.Res
import com.parlor.app.resources.share_action
import com.parlor.app.resources.share_action_description
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.results.PublicMatchOutcome
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MatchSummaryShareCard(outcome: PublicMatchOutcome) {
    formatMatchShareCard(outcome)?.let { SummaryShareCard(it) }
}

@Composable
internal fun SummaryShareCard(content: ShareCardContent) {
    val share = LocalResultShareAction.current
    ParlorCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s)) {
            Text(
                content.heading,
                Modifier.semantics { heading() },
                color = ParlorTheme.colors.textPrimary,
                style = ParlorTheme.typography.headingMedium,
            )
            content.details.forEach { line ->
                Text(line, color = ParlorTheme.colors.textSecondary, style = ParlorTheme.typography.bodyMedium)
            }
            if (share != null) {
                val label = stringResource(Res.string.share_action)
                ParlorButton(
                    label = label,
                    onClick = { share.request(content.payload, label) },
                    contentDescription = stringResource(Res.string.share_action_description),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !share.inFlight,
                    variant = ParlorButtonVariant.Secondary,
                )
            }
        }
    }
}
