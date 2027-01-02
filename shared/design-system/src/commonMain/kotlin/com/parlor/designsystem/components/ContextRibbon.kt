package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme

enum class ParlorContextTone { Public, Private, Host }

@Composable
fun ContextRibbon(
    label: String,
    detail: String,
    tone: ParlorContextTone,
    modifier: Modifier = Modifier,
    inverted: Boolean = false,
) {
    val colors = ParlorTheme.colors
    val marker = when (tone) {
        ParlorContextTone.Public -> colors.semanticSuccess
        ParlorContextTone.Private -> colors.accentEmber
        ParlorContextTone.Host -> colors.accentBrass
    }
    val icon = when (tone) {
        ParlorContextTone.Public -> ParlorIcons.Eye
        ParlorContextTone.Private -> ParlorIcons.Lock
        ParlorContextTone.Host -> ParlorIcons.Wifi
    }
    val ink = if (inverted) colors.coverScreenTextPrimary else colors.textPrimary
    val large = LocalDensity.current.fontScale >= 1.5f
    Column(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.background(marker.copy(alpha = 0.10f), RibbonShape)
                .border(1.dp, marker.copy(alpha = 0.28f), RibbonShape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(16.dp), tint = if (inverted) ink else marker)
            Text(label, Modifier.weight(1f, fill = large), color = ink,
                style = ParlorTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
        if (detail.isNotBlank()) {
            Text(detail, color = if (inverted) colors.coverScreenTextSecondary else colors.textSecondary,
                style = ParlorTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

private val RibbonShape = RoundedCornerShape(20.dp)
