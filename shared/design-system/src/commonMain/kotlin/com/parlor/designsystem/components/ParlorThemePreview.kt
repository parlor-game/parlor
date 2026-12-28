package com.parlor.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.designsystem.tokens.CozyNoirPalette
import com.parlor.designsystem.tokens.LightCozyNoirPalette
import com.parlor.designsystem.tokens.ParlorColors

/** Split the preview in system mode so both appearances are visible. */
@Composable
fun ParlorThemePreview(mode: ThemeMode, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.clip(RoundedCornerShape(9.dp)).graphicsLayer { scaleX = if (rtl) -1f else 1f }) {
        drawPreview(if (mode == ThemeMode.Light) LightCozyNoirPalette else CozyNoirPalette)
        if (mode == ThemeMode.System) {
            clipRect(right = size.width / 2) { drawPreview(LightCozyNoirPalette) }
        }
    }
}

private fun DrawScope.drawPreview(palette: ParlorColors) {
    val gutter = size.width * .09f
    val radius = CornerRadius(5.dp.toPx())
    drawRect(palette.surfaceCanvas)
    drawRoundRect(palette.textPrimary, Offset(gutter, size.height * .13f), Size(size.width * .44f, size.height * .08f), radius)
    drawRoundRect(palette.surfaceHero, Offset(gutter, size.height * .32f), Size(size.width - 2 * gutter, size.height * .54f), radius)
    drawCircle(palette.accentEmber, size.minDimension * .14f, Offset(size.width * .7f, size.height * .59f))
    drawRoundRect(palette.textSecondary, Offset(gutter * 2, size.height * .47f), Size(size.width * .28f, size.height * .07f), radius)
    drawRoundRect(palette.accentEmber, Offset(gutter * 2, size.height * .62f), Size(size.width * .19f, size.height * .09f), radius)
}
