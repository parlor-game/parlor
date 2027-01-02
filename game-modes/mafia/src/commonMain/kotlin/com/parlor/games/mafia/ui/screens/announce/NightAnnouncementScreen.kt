package com.parlor.games.mafia.ui.screens.announce

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
                    val dawn = ParlorTheme.colors.accentBrass
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .clearAndSetSemantics {}
                            .drawWithCache {
                                val strokePx = 2.dp.toPx()
                                val thinStrokePx = 1.dp.toPx()
                                val sun = Offset(size.width / 2f, size.height * 0.78f)
                                val radius = size.height * 0.40f
                                val arcTopLeft = sun - Offset(radius, radius)
                                val arcSize = Size(radius * 2f, radius * 2f)
                                val arcStroke = Stroke(strokePx)
                                val rayStart = sun - Offset(0f, radius * 1.3f)
                                val rayEnd = sun - Offset(0f, radius * 1.65f)
                                val horizonStart = Offset(0f, sun.y)
                                val horizonEnd = Offset(size.width, sun.y)
                                val subHorizonY = sun.y + 7.dp.toPx()
                                val subHorizonStart = Offset(radius, subHorizonY)
                                val subHorizonEnd = Offset(size.width - radius, subHorizonY)
                                onDrawBehind {
                                    drawArc(dawn, 180f, 180f, false, arcTopLeft, arcSize, style = arcStroke)
                                    for (ray in -3..3) {
                                        rotate(ray * 24f, sun) {
                                            drawLine(dawn, rayStart, rayEnd, strokePx)
                                        }
                                    }
                                    drawLine(dawn, horizonStart, horizonEnd, strokePx)
                                    drawLine(dawn, subHorizonStart, subHorizonEnd, thinStrokePx)
                                }
                            },
                    )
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
                            if (!compactTypography) {
                                PlayerAvatar(killedPlayerName, Modifier.size(40.dp))
                            }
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
