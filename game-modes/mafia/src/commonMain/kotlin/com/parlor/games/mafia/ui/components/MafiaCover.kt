package com.parlor.games.mafia.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import com.parlor.designsystem.components.ParlorPrivacyCover
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.designsystem.theme.ParlorAccentScope
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.handoff_confirm_description_format
import com.parlor.games.mafia.resources.handoff_confirm_format
import com.parlor.games.mafia.resources.handoff_keep_hidden
import com.parlor.games.mafia.resources.handoff_pass_to_format
import com.parlor.games.mafia.resources.handoff_private_turn
import org.jetbrains.compose.resources.stringResource

/**
 * Hard privacy cover shown before any role or night action is composed. The
 * named player must use the explicit confirmation button; private content is
 * not used in this cover's text, semantics, or drawing.
 */
@Composable
fun MafiaCandlelitCover(
    playerName: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ParlorAccentScope(ParlorAccent.Indigo) {
        val isolatedName = playerName.asBidiArgument()
        ParlorPrivacyCover(
            artwork = ParlorArtwork.Moon,
            scrollModifier = Modifier.verticalScroll(rememberScrollState()),
            label = stringResource(Res.string.handoff_private_turn),
            title = stringResource(Res.string.handoff_pass_to_format, isolatedName).uppercase(),
            subtitle = stringResource(Res.string.handoff_keep_hidden),
            revealLabel = stringResource(Res.string.handoff_confirm_format, isolatedName),
            revealDescription = stringResource(Res.string.handoff_confirm_description_format, isolatedName),
            onReveal = onDismiss,
            modifier = modifier,
        )
    }
}

@Composable
private fun PrivacyGlyph() {
    val coverColor = ParlorTheme.colors.coverScreen
    val pillRadius = ParlorTheme.radii.pill
    val pillShape = remember(pillRadius) { RoundedCornerShape(pillRadius) }
    Box(
        modifier = Modifier
            .size(ParlorTheme.spacing.xxxl)
            .clip(pillShape)
            .background(PrivacyGlyphSurface)
            .border(
                ParlorTheme.borders.hairline,
                PrivacyGlyphColor.copy(alpha = PRIVACY_GLYPH_BORDER_ALPHA),
                pillShape,
            )
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(ParlorTheme.iconSize.xl)
                .drawWithCache {
                    val strokeWidth = size.minDimension * PRIVACY_GLYPH_STROKE_RATIO
                    val ovalStroke = Stroke(width = strokeWidth)
                    val ovalTopLeft = Offset(0f, size.height * 0.22f)
                    val ovalSize = Size(size.width, size.height * 0.56f)
                    val pupilRadius = size.minDimension * 0.11f
                    val slashStart = Offset(size.width * 0.08f, size.height * 0.08f)
                    val slashEnd = Offset(size.width * 0.92f, size.height * 0.92f)
                    val maskStrokeWidth = strokeWidth * 2.8f
                    onDrawBehind {
                        drawOval(
                            color = PrivacyGlyphColor,
                            topLeft = ovalTopLeft,
                            size = ovalSize,
                            style = ovalStroke,
                        )
                        drawCircle(
                            color = PrivacyGlyphColor,
                            radius = pupilRadius,
                        )
                        drawLine(
                            color = coverColor,
                            start = slashStart,
                            end = slashEnd,
                            strokeWidth = maskStrokeWidth,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = PrivacyGlyphColor,
                            start = slashStart,
                            end = slashEnd,
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round,
                        )
                    }
                },
        )
    }
}

@Composable
fun MafiaHideScreen(
    line: String,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ParlorTheme.colors.coverScreen)
            .clickable(role = Role.Button, onClickLabel = line, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(ParlorTheme.spacing.xxl)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PrivacyGlyph()
            Text(
                text = line,
                style = ParlorTheme.typography.bodyLarge,
                color = ParlorTheme.colors.coverScreenTextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val PrivacyGlyphColor = Color(0xFFD6CBFF)
private val PrivacyGlyphSurface = Color(0xFF1D1929)
private const val PRIVACY_GLYPH_BORDER_ALPHA = 0.38f
private const val PRIVACY_GLYPH_STROKE_RATIO = 0.055f
