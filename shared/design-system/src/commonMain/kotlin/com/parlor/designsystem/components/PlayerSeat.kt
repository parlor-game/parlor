package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme

private val PortraitStock = listOf(
    Color(0xFFB3BEE7), Color(0xFFBBA9E3), Color(0xFFE9BE8D), Color(0xFF90C5DF),
    Color(0xFFDAA6C4), Color(0xFF90C6C7), Color(0xFFE5A395), Color(0xFFE2CF91),
)
private val PortraitInk = Color(0xFF191633)
private val AvatarCircleShape = RoundedCornerShape(percent = 50)
private val AvatarSquircleShape = RoundedCornerShape(percent = 34)
private val SeatStatusShape = RoundedCornerShape(12.dp)

/** A decorative face derived solely from the public display label. */
@Composable
fun PlayerAvatar(name: String, modifier: Modifier = Modifier) {
    val seed = name.hashCode()
    val color = PortraitStock[seed.mod(PortraitStock.size)]
    val wink = seed.mod(3) == 0
    val round = seed.mod(5) < 2
    val frame = if (round) AvatarCircleShape else AvatarSquircleShape
    Spacer(
        modifier
            .size(40.dp)
            .clip(frame)
            .background(color)
            .drawWithCache {
                val u = size.minDimension / 40f
                val leftEye = Offset(13f * u, 16f * u)
                val rightEye = Offset(27f * u, 16f * u)
                val winkStart = Offset(23f * u, 17f * u)
                val winkEnd = Offset(29f * u, 15f * u)
                val smileTopLeft = Offset(12f * u, 17f * u)
                val smileSize = Size(16f * u, 12f * u)
                val eyeRadius = 2.5f * u
                val smileStroke = Stroke(eyeRadius)
                onDrawBehind {
                    drawCircle(PortraitInk, eyeRadius, leftEye)
                    if (wink) {
                        drawLine(PortraitInk, winkStart, winkEnd, eyeRadius)
                    } else {
                        drawCircle(PortraitInk, eyeRadius, rightEye)
                    }
                    drawArc(
                        PortraitInk,
                        15f,
                        150f,
                        false,
                        smileTopLeft,
                        smileSize,
                        style = smileStroke,
                    )
                }
            },
    )
}

@Composable
fun <T> AdaptiveCardGrid(items: List<T>, columns: Int = 2, content: @Composable (T) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = if (LocalDensity.current.fontScale >= GRID_REFLOW || maxWidth < 280.dp) 1 else columns
        val gap = ParlorTheme.spacing.s
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            items.chunked(count).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    row.forEach { item ->
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            propagateMinConstraints = true,
                        ) { content(item) }
                    }
                    repeat(count - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private const val GRID_REFLOW = 1.5f

@Composable
fun PlayerSeat(name: String, status: String, modifier: Modifier = Modifier) {
    val colors = ParlorTheme.colors
    val largeText = LocalDensity.current.fontScale >= GRID_REFLOW
    ParlorCard(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        contentPadding = ParlorTheme.spacing.s,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PlayerAvatar(name, Modifier.size(34.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = colors.textPrimary,
                    style = ParlorTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = status,
                    color = colors.textSecondary,
                    style = ParlorTheme.typography.bodySmall,
                    maxLines = if (largeText) 2 else 1,
                    softWrap = largeText,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(colors.surfaceHigher, SeatStatusShape)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}
