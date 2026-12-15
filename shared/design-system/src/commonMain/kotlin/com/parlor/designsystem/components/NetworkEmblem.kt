package com.parlor.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme

/** Decorative signal rings. The points are fixed ornaments, independent of nearby devices. */
@Composable
fun NetworkEmblem(connected: Boolean = false) {
    val colors = ParlorTheme.colors
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(116.dp)) {
            val radius = size.height / 2
            val glow = Brush.radialGradient(listOf(colors.borderGlow, colors.transparent), center, radius)
            drawCircle(glow, radius)
            for (ring in listOf(0.68f, 0.96f)) {
                drawCircle(colors.borderGlow, radius * ring, style = Stroke(1.dp.toPx()))
            }
            val point = Offset(radius * 0.768f, -radius * 0.576f)
            drawCircle(colors.accentEmber, 3.dp.toPx(), center + point)
            drawCircle(colors.accentEmber, 2.dp.toPx(), center - point)
        }
        Icon(
            if (connected) ParlorIcons.Check else ParlorIcons.Wifi,
            contentDescription = null,
            tint = colors.textOnAccent,
            modifier = Modifier.size(56.dp).background(colors.accentEmber, CircleShape).padding(12.dp),
        )
    }
}
