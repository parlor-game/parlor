// Adapted from PartyDeck Standard, commit df649e6c896203bdf93130f6497e229757d5da30.
package com.parlor.games.lastlight.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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

/** Printed artwork only; the caller owns the card's accessible name and action. */
@Composable
internal fun CardFace(
    rank: CardRank,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier
            .clip(shape)
            .background(LastLightColors.CardPaper)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) LastLightColors.Citron else LastLightColors.Outline,
                shape = shape,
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

@Composable
internal fun CardBack(modifier: Modifier = Modifier) {
    Canvas(modifier.clearAndSetSemantics {}) {
        val u = size.width / 32
        val h = size.height
        val etching = Color(0xFFF3C589)
        drawRoundRect(Color(0xFF653725), cornerRadius = CornerRadius(2 * u))
        drawRoundRect(etching, Offset(u, u), Size(size.width - 2 * u, h - 2 * u),
            CornerRadius(2 * u), style = Stroke(.7f * u))
        val diamond = Path().apply {
            moveTo(center.x, h * .12f)
            lineTo(size.width - 4 * u, center.y)
            lineTo(center.x, h * .88f)
            lineTo(4 * u, center.y)
            close()
        }
        drawPath(diamond, etching, style = Stroke(.7f * u))
        drawCircle(Color(0xFF402723), 7 * u)
        drawRoundRect(etching, center - Offset(3.5f * u, 4 * u), Size(7 * u, 9 * u),
            CornerRadius(u), style = Stroke(1.1f * u))
        drawLine(etching, center - Offset(2 * u, 6 * u), center + Offset(2 * u, -6 * u), u)
        drawOval(Color(0xFFFFAF5C), center - Offset(1.5f * u, u), Size(3 * u, 4 * u))
    }
}

@Composable
internal fun SelectionMark(modifier: Modifier = Modifier) {
    val accent = LastLightColors.Citron
    val onAccent = LastLightColors.OnAccent
    Canvas(modifier.clearAndSetSemantics { }) {
        drawCircle(accent)
        val stroke = size.minDimension * 0.11f
        drawLine(
            color = onAccent,
            start = Offset(size.width * 0.25f, size.height * 0.51f),
            end = Offset(size.width * 0.44f, size.height * 0.69f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = onAccent,
            start = Offset(size.width * 0.44f, size.height * 0.69f),
            end = Offset(size.width * 0.77f, size.height * 0.32f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
