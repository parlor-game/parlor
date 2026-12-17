package com.parlor.designsystem.components

import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.parlor.designsystem.theme.ParlorTheme
import io.github.apdelrahman1911.nativecmpkit.ui.toggle.AdaptiveSwitch

/**
 * Adaptive toggle switch powered by NativeCmpKit: renders a Liquid Glass / Cupertino
 * switch on iOS and a Material 3 switch on Android and Desktop.
 */
@Composable
fun ParlorSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    uncheckedTrackColor: Color = ParlorTheme.colors.surfaceInset,
    colors: SwitchColors = parlorSwitchColors(uncheckedTrackColor = uncheckedTrackColor),
) {
    AdaptiveSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
    )
}

@Composable
fun parlorSwitchColors(
    uncheckedTrackColor: Color = ParlorTheme.colors.surfaceInset,
): SwitchColors {
    val colors = ParlorTheme.colors
    return SwitchDefaults.colors(
        checkedThumbColor = colors.textOnAccent,
        checkedTrackColor = colors.accentEmber,
        checkedBorderColor = colors.accentEmber,
        uncheckedThumbColor = colors.textSecondary,
        uncheckedTrackColor = uncheckedTrackColor,
        uncheckedBorderColor = colors.borderElevated,
    )
}
