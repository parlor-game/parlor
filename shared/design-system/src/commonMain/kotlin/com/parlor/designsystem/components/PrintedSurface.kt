package com.parlor.designsystem.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The foil arcs follow the binding edge. The illustration itself never mirrors. */
fun Modifier.printedSurface(pigment: Color): Modifier = drawWithCache {
    val spine = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width
    val origin = Offset(spine, size.height * 0.5f)
    val ink = Brush.radialGradient(
        colors = listOf(lerp(pigment, Color.White, 0.12f), pigment, lerp(pigment, Color.Black, 0.32f)),
        center = origin,
        radius = size.maxDimension.coerceAtLeast(1f),
    )
    val hairline = Stroke(1.dp.toPx())
    val foil = Color.White.copy(alpha = 0.10f)
    onDrawBehind {
        drawRect(ink)
        repeat(4) { ring ->
            drawCircle(foil, (68 + ring * 9).dp.toPx(), origin, style = hairline)
        }
    }
}

/** A low-contrast wash on opaque stock. Drawn behind content so text and artwork keep their original ink. */
fun Modifier.stockWash(tint: Color, strength: Float = 0.08f): Modifier = drawWithCache {
    val wash = Brush.verticalGradient(
        listOf(tint.copy(alpha = strength), tint.copy(alpha = 0f)),
    )
    onDrawBehind { drawRect(wash) }
}
