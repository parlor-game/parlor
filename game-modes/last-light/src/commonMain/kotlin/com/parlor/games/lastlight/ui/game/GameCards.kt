// Adapted from PartyDeck Standard, commit df649e6c896203bdf93130f6497e229757d5da30.
package com.parlor.games.lastlight.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.games.lastlight.domain.model.CardRank
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.game_claim_crowns
import com.parlor.games.lastlight.resources.game_claim_moons
import com.parlor.games.lastlight.resources.game_claim_stars
import com.parlor.games.lastlight.resources.game_claim_wilds
import com.parlor.games.lastlight.resources.game_rank_crown
import com.parlor.games.lastlight.resources.game_rank_moon
import com.parlor.games.lastlight.resources.game_rank_star
import com.parlor.games.lastlight.resources.game_rank_wild
import com.parlor.games.lastlight.resources.rank_crown
import com.parlor.games.lastlight.resources.rank_moon
import com.parlor.games.lastlight.resources.rank_star
import com.parlor.games.lastlight.resources.rank_wild
import com.parlor.games.lastlight.ui.theme.LastLightColors
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun rankName(rank: CardRank): String = stringResource(
    when (rank) {
        CardRank.CROWN -> Res.string.game_rank_crown
        CardRank.MOON -> Res.string.game_rank_moon
        CardRank.STAR -> Res.string.game_rank_star
        CardRank.WILD -> Res.string.game_rank_wild
    },
)

@Composable
internal fun rankClaim(rank: CardRank, count: Int): String = pluralStringResource(
    when (rank) {
        CardRank.CROWN -> Res.plurals.game_claim_crowns
        CardRank.MOON -> Res.plurals.game_claim_moons
        CardRank.STAR -> Res.plurals.game_claim_stars
        CardRank.WILD -> Res.plurals.game_claim_wilds
    },
    count,
    count,
)

@Composable
internal fun RankSymbol(
    rank: CardRank,
    modifier: Modifier = Modifier,
    tint: Color = LastLightColors.CardInk,
) {
    Icon(
        painter = painterResource(
            when (rank) {
                CardRank.CROWN -> Res.drawable.rank_crown
                CardRank.MOON -> Res.drawable.rank_moon
                CardRank.STAR -> Res.drawable.rank_star
                CardRank.WILD -> Res.drawable.rank_wild
            },
        ),
        contentDescription = null,
        tint = tint,
        modifier = modifier,
    )
}

private val CardFaceShape = RoundedCornerShape(9.dp)
private val CardBackBase = Color(0xFFB83755)
private val CardBackEtching = Color(0xFFFFF0C5)
private val CardBackMedallion = Color(0xFF281938)
private val CardBackFlame = Color(0xFFFFAF5C)

/** Printed artwork only; the caller owns the card's accessible name and action. */
@Composable
internal fun CardFace(
    rank: CardRank,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    Box(
        modifier
            .clip(CardFaceShape)
            .background(LastLightColors.CardPaper)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) LastLightColors.Citron else LastLightColors.Outline,
                shape = CardFaceShape,
            )
            .clearAndSetSemantics { },
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                RankSymbol(rank, Modifier.size(38.dp), tint = LastLightColors.CardInk)
            }
            Text(
                text = rankName(rank),
                color = LastLightColors.CardInk,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
        if (selected) {
            SelectionMark(Modifier.align(Alignment.TopEnd).padding(4.dp).size(17.dp))
        }
    }
}

internal class CachedCardBack(
    val size: Size,
    val center: Offset,
    val outerCorner: CornerRadius,
    val innerOffset: Offset,
    val innerSize: Size,
    val thinStroke: Stroke,
    val diamond: Path,
    val medallionRadius: Float,
    val lanternOffset: Offset,
    val lanternSize: Size,
    val lanternCorner: CornerRadius,
    val lanternStroke: Stroke,
    val capStart: Offset,
    val capEnd: Offset,
    val capWidth: Float,
    val flameOffset: Offset,
    val flameSize: Size,
)

internal fun buildCardBackCache(width: Float, height: Float): CachedCardBack {
    val u = width / 32f
    val center = Offset(width / 2f, height / 2f)
    val diamond = Path().apply {
        moveTo(center.x, height * .12f)
        lineTo(width - 4 * u, center.y)
        lineTo(center.x, height * .88f)
        lineTo(4 * u, center.y)
        close()
    }
    return CachedCardBack(
        size = Size(width, height),
        center = center,
        outerCorner = CornerRadius(2 * u),
        innerOffset = Offset(u, u),
        innerSize = Size(width - 2 * u, height - 2 * u),
        thinStroke = Stroke(.7f * u),
        diamond = diamond,
        medallionRadius = 7 * u,
        lanternOffset = center - Offset(3.5f * u, 4 * u),
        lanternSize = Size(7 * u, 9 * u),
        lanternCorner = CornerRadius(u),
        lanternStroke = Stroke(1.1f * u),
        capStart = center - Offset(2 * u, 6 * u),
        capEnd = center + Offset(2 * u, -6 * u),
        capWidth = u,
        flameOffset = center - Offset(1.5f * u, u),
        flameSize = Size(3 * u, 4 * u),
    )
}

internal fun DrawScope.drawCachedCardBack(cache: CachedCardBack) {
    drawRoundRect(CardBackBase, size = cache.size, cornerRadius = cache.outerCorner)
    drawRoundRect(
        CardBackEtching,
        cache.innerOffset,
        cache.innerSize,
        cache.outerCorner,
        style = cache.thinStroke,
    )
    drawPath(cache.diamond, CardBackEtching, style = cache.thinStroke)
    drawCircle(CardBackMedallion, cache.medallionRadius, cache.center)
    drawRoundRect(
        CardBackEtching,
        cache.lanternOffset,
        cache.lanternSize,
        cache.lanternCorner,
        style = cache.lanternStroke,
    )
    drawLine(CardBackEtching, cache.capStart, cache.capEnd, cache.capWidth)
    drawOval(CardBackFlame, cache.flameOffset, cache.flameSize)
}

@Composable
internal fun CardBack(modifier: Modifier = Modifier) {
    Spacer(
        modifier
            .clearAndSetSemantics { }
            .drawWithCache {
                val cache = buildCardBackCache(size.width, size.height)
                onDrawBehind { drawCachedCardBack(cache) }
            },
    )
}

@Composable
internal fun SelectionMark(modifier: Modifier = Modifier) {
    val accent = LastLightColors.Citron
    val onAccent = LastLightColors.OnAccent
    Spacer(
        modifier
            .clearAndSetSemantics { }
            .drawWithCache {
                val stroke = size.minDimension * 0.11f
                val start = Offset(size.width * 0.25f, size.height * 0.51f)
                val mid = Offset(size.width * 0.44f, size.height * 0.69f)
                val end = Offset(size.width * 0.77f, size.height * 0.32f)
                onDrawBehind {
                    drawCircle(accent)
                    drawLine(onAccent, start, mid, strokeWidth = stroke, cap = StrokeCap.Round)
                    drawLine(onAccent, mid, end, strokeWidth = stroke, cap = StrokeCap.Round)
                }
            },
    )
}
