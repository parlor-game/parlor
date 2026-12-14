package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.parlor.designsystem.theme.ParlorTheme

@Composable
fun EyebrowLabel(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = true,
    textAlign: TextAlign? = null,
    ink: Color = if (accent) ParlorTheme.colors.accentEmber else ParlorTheme.colors.textSecondary,
) {
    Text(
        text = text.uppercase(),
        style = ParlorTheme.typography.labelSmall,
        color = ink,
        textAlign = textAlign,
        modifier = if (accent) {
            modifier.background(ParlorTheme.colors.accentEmber.copy(alpha = 0.08f), RoundedCornerShape(ParlorTheme.radii.subtle))
                .padding(horizontal = ParlorTheme.spacing.s, vertical = ParlorTheme.spacing.xs)
        } else {
            modifier
        },
    )
}
