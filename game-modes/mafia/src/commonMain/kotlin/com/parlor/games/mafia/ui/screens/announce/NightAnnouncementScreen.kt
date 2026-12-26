package com.parlor.games.mafia.ui.screens.announce

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.SectionDivider
import com.parlor.designsystem.components.TablePill
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.mafia.domain.state.Role
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.night_announcement_continue
import com.parlor.games.mafia.resources.night_announcement_continue_description
import com.parlor.games.mafia.resources.night_announcement_eyebrow_format
import com.parlor.games.mafia.resources.night_announcement_killed_format
import com.parlor.games.mafia.resources.night_announcement_no_kill
import com.parlor.games.mafia.resources.night_announcement_public
import com.parlor.games.mafia.resources.night_announcement_revealed_role_format
import com.parlor.games.mafia.resources.night_announcement_saved
import com.parlor.games.mafia.ui.components.MafiaTable
import com.parlor.games.mafia.ui.screens.reveal.roleDisplayName
import org.jetbrains.compose.resources.stringResource

/**
 * Public announcement of last night's outcome. Shown together to everyone:
 * the victim's name (or "no one died") and, only if `revealRoleOnDeath`,
 * their role.
 *
 * The Detective's private inspection result is delivered SEPARATELY on a
 * private handoff segment — it must NEVER appear here.
 */
@Composable
fun NightAnnouncementScreen(
    day: Int,
    killedPlayerName: String?,
    revealedRole: Role?,
    wasSaved: Boolean,
    onAcknowledged: (() -> Unit)?,
    waitingLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    val compactTypography = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    val headlineColor = when {
        killedPlayerName != null -> ParlorTheme.colors.semanticDanger
        wasSaved -> ParlorTheme.colors.semanticSuccess
        else -> ParlorTheme.colors.textPrimary
    }
    MafiaTable(
        modifier = modifier,
        actions = if (onAcknowledged != null || waitingLabel != null) {
            {
                if (onAcknowledged != null) {
                    ParlorButton(
                        label = stringResource(Res.string.night_announcement_continue),
                        contentDescription = stringResource(
                            Res.string.night_announcement_continue_description,
                        ),
                        onClick = onAcknowledged,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (waitingLabel != null) {
                    Text(
                        text = waitingLabel,
                        style = ParlorTheme.typography.bodyMedium,
                        color = ParlorTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            null
        },
    ) {
        ContextRibbon(
            label = stringResource(Res.string.night_announcement_eyebrow_format, day),
            detail = stringResource(Res.string.night_announcement_public),
            tone = ParlorContextTone.Public,
        )
        ParlorCard(Modifier.fillMaxWidth(), contentPadding = 20.dp) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)) {
                if (!compactTypography) {
                    Canvas(Modifier.fillMaxWidth().height(96.dp).clearAndSetSemantics {}) {
                        val dawn = Color(0xFFE49B49)
                        val sun = Offset(size.width / 2, size.height * .78f)
                        val radius = size.height * .40f
                        drawArc(dawn, 180f, 180f, false, sun - Offset(radius, radius),
                            Size(radius * 2, radius * 2), style = Stroke(2.dp.toPx()))
                        for (ray in -3..3) {
                            rotate(ray * 24f, sun) {
                                drawLine(dawn, sun - Offset(0f, radius * 1.3f), sun - Offset(0f, radius * 1.65f), 2.dp.toPx())
                            }
                        }
                        drawLine(dawn, Offset(0f, sun.y), Offset(size.width, sun.y), 2.dp.toPx())
                        drawLine(dawn, Offset(radius, sun.y + 7.dp.toPx()), Offset(size.width - radius, sun.y + 7.dp.toPx()), 1.dp.toPx())
                    }
                }
                val headline = when {
                    killedPlayerName != null -> stringResource(
                        Res.string.night_announcement_killed_format,
                        killedPlayerName.asBidiArgument(),
                    )
                    wasSaved -> stringResource(Res.string.night_announcement_saved)
                    else -> stringResource(Res.string.night_announcement_no_kill)
                }
                Text(
                    text = headline,
                    style = if (compactTypography) {
                        ParlorTheme.typography.headingLarge
                    } else {
                        ParlorTheme.typography.displayLarge
                    },
                    textAlign = TextAlign.Center,
                    color = headlineColor,
                    modifier = Modifier.semantics { heading() },
                )
                if (killedPlayerName != null && revealedRole != null) {
                    SectionDivider()
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PlayerAvatar(killedPlayerName, Modifier.size(40.dp))
                            Text(killedPlayerName, color = ParlorTheme.colors.textPrimary, style = ParlorTheme.typography.headingMedium)
                        }
                        Box(Modifier.align(Alignment.CenterVertically)) {
                            TablePill(
                                stringResource(Res.string.night_announcement_revealed_role_format, roleDisplayName(revealedRole)),
                                ParlorTheme.colors.surfaceInset, ParlorTheme.colors.textPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
