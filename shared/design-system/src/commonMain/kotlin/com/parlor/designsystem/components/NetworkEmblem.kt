package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme

@Composable
fun NetworkEmblem(connected: Boolean = false) {
    val colors = ParlorTheme.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Icon(
            if (connected) ParlorIcons.Check else ParlorIcons.Wifi,
            contentDescription = null,
            tint = colors.accentEmber,
            modifier = Modifier.size(84.dp)
                .background(colors.surfaceInset, CircleShape)
                .background(Brush.radialGradient(listOf(colors.accentEmber.copy(alpha = 0.16f), colors.transparent)), CircleShape)
                .border(1.dp, colors.accentEmber.copy(alpha = 0.36f), CircleShape)
                .padding(19.dp),
        )
    }
}
