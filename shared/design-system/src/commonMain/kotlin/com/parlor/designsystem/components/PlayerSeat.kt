package com.parlor.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme

private val PortraitStock = listOf(Color(0xFFC8DEAB), Color(0xFFD9C9F2), Color(0xFFF5CE94), Color(0xFFBBD9DF))
private val PortraitInk = Color(0xFF352B29)
private val Complexions = listOf(Color(0xFFB77E57), Color(0xFFE3B994), Color(0xFFB68A6B), Color(0xFFDA9C70))

/** Decorative print selected from a public display label. */
@Composable
fun PlayerAvatar(name: String, modifier: Modifier = Modifier) {
    val index = name.hashCode().mod(PortraitStock.size)
    val frame = RoundedCornerShape(14.dp)
    Canvas(modifier.size(40.dp).border(1.dp, ParlorTheme.colors.borderAccent, frame)
        .padding(3.dp).clip(RoundedCornerShape(11.dp)).background(PortraitStock[index])) {
        val unit = size.minDimension / PORTRAIT_VIEWPORT
        fun point(x: Int, y: Int) = Offset(x * unit, y * unit)
        drawCircle(PortraitInk, 17 * unit, point(20, 45))
        drawCircle(PortraitInk, 12 * unit, point(20, 17))
        drawCircle(Complexions[index], 10 * unit, point(20, 21))
        drawCircle(PortraitInk, 5 * unit, point(15 + index, 11))
        drawCircle(PortraitInk, unit, point(16, 20))
        drawCircle(PortraitInk, unit, point(24, 20))
        drawLine(PortraitInk, point(18, 26), point(22, 25), unit)
    }
}

private const val PORTRAIT_VIEWPORT = 40f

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
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(colors.surfaceHigher, RoundedCornerShape(12.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}
