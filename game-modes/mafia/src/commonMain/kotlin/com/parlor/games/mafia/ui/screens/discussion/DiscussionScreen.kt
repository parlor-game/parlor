package com.parlor.games.mafia.ui.screens.discussion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.discussion_alive_card
import com.parlor.games.mafia.resources.discussion_dead_card
import com.parlor.games.mafia.resources.discussion_eyebrow_format
import com.parlor.games.mafia.resources.discussion_headline
import com.parlor.games.mafia.resources.discussion_host_next
import com.parlor.games.mafia.resources.discussion_how_to
import com.parlor.games.mafia.resources.discussion_open_vote
import com.parlor.games.mafia.resources.discussion_open_vote_description
import com.parlor.games.mafia.resources.discussion_peer_next
import com.parlor.games.mafia.resources.discussion_public_table
import com.parlor.games.mafia.ui.components.MafiaTable
import org.jetbrains.compose.resources.stringResource

/**
 * Public discussion screen. Per the no-chat constraint, this only shows
 * a timer (or "untimed") and the list of living players. Conversation is
 * verbal/in-person.
 */
@Composable
fun DiscussionScreen(
    day: Int,
    aliveNames: List<String>,
    deadNames: List<String>,
    timerLabel: String?,
    isHost: Boolean,
    onOpenVote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MafiaTable(
        modifier = modifier,
        actions = if (isHost) {
            {
                ParlorButton(
                    label = stringResource(Res.string.discussion_open_vote),
                    contentDescription = stringResource(Res.string.discussion_open_vote_description),
                    onClick = onOpenVote,
                    illuminated = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            null
        },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EyebrowLabel(text = stringResource(Res.string.discussion_eyebrow_format, day))
            Text(
                text = stringResource(Res.string.discussion_headline),
                style = ParlorTheme.typography.headingLarge,
                color = ParlorTheme.colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
        }
        ContextRibbon(
            label = stringResource(Res.string.discussion_public_table),
            detail = stringResource(
                if (isHost) Res.string.discussion_host_next else Res.string.discussion_peer_next,
            ),
            tone = ParlorContextTone.Public,
        )
        if (timerLabel != null) {
            Text(
                text = timerLabel,
                style = if (LocalDensity.current.fontScale < 1.5f) ParlorTheme.typography.timerLarge
                    else ParlorTheme.typography.timerMedium,
                color = ParlorTheme.colors.accentEmber,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }
        Text(
            text = stringResource(Res.string.discussion_how_to),
            style = ParlorTheme.typography.bodyMedium,
            color = ParlorTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )

        PlayerListCard(title = stringResource(Res.string.discussion_alive_card), names = aliveNames)
        if (deadNames.isNotEmpty()) {
            PlayerListCard(
                title = stringResource(Res.string.discussion_dead_card),
                names = deadNames,
                dim = true,
            )
        }
    }
}

@Composable
private fun PlayerListCard(title: String, names: List<String>, dim: Boolean = false) {
    EyebrowLabel(text = title, accent = !dim)
    val colors = ParlorTheme.colors
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEach { name ->
            Row(
                Modifier
                    .background(colors.surfaceElevated, PlayerPillShape)
                    .semantics(mergeDescendants = true) {}
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!compactTypography) {
                    PlayerAvatar(name, Modifier.size(28.dp))
                }
                Text(
                    name,
                    color = if (dim) colors.textSecondary else colors.textPrimary,
                    style = ParlorTheme.typography.labelLarge,
                )
            }
        }
    }
}

private val PlayerPillShape = RoundedCornerShape(24.dp)
private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
