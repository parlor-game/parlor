package com.parlor.games.dominoes.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.ParlorColors

@Immutable
internal data class DominoTilePalette(
    val shadow: Color,
    val bevel: Color,
    val ivoryTop: Color,
    val ivoryBottom: Color,
    val highlight: Color,
    val divider: Color,
    val brassPin: Color,
    val backFrame: Color,
    val backDiamond: Color,
    val pipRim: Color,
    val pipCore: Color,
    val pipSheen: Color,
)

private val PIP_OFFSETS: Array<Array<Offset>> = arrayOf(
    emptyArray(),
    arrayOf(Offset.Zero),
    arrayOf(Offset(-1f, -1f), Offset(1f, 1f)),
    arrayOf(Offset.Zero, Offset(-1f, -1f), Offset(1f, 1f)),
    arrayOf(Offset(-1f, -1f), Offset(1f, 1f), Offset(1f, -1f), Offset(-1f, 1f)),
    arrayOf(Offset.Zero, Offset(-1f, -1f), Offset(1f, 1f), Offset(1f, -1f), Offset(-1f, 1f)),
    arrayOf(
        Offset(-1f, -1f),
        Offset(1f, 1f),
        Offset(1f, -1f),
        Offset(-1f, 1f),
        Offset(-1f, 0f),
        Offset(1f, 0f),
    ),
)

private fun ParlorColors.toTilePalette() = DominoTilePalette(
    shadow = overlayScrim.copy(alpha = 0.28f),
    bevel = textNarration.copy(alpha = 0.72f),
    ivoryTop = surfacePaper,
    ivoryBottom = Color(0xFFCCEBF1),
    highlight = surfacePaper.copy(alpha = 0.72f),
    divider = textOnPaperSecondary.copy(alpha = 0.45f),
    brassPin = accentEmber,
    backFrame = textOnPaperSecondary.copy(alpha = 0.65f),
    backDiamond = accentEmberDeep,
    pipRim = textOnPaperSecondary.copy(alpha = 0.45f),
    pipCore = textOnPaper,
    pipSheen = textOnPaperSecondary,
)

@Composable
internal fun rememberDominoTilePalette(): DominoTilePalette {
    val colors = ParlorTheme.colors
    return remember(colors) { colors.toTilePalette() }
}

@Composable
internal fun DominoTileFace(
    left: Int,
    right: Int,
    modifier: Modifier,
    covered: Boolean = false,
    vertical: Boolean = false,
) {
    val palette = rememberDominoTilePalette()
    Spacer(
        modifier.drawWithCache {
            val art = CachedDominoTile(
                size = size,
                palette = palette,
                covered = covered,
                vertical = vertical,
            )
            onDrawBehind { drawCachedDominoTile(art, left, right) }
        },
    )
}

internal class CachedDominoBack(
    length: Float,
    thickness: Float,
    val palette: DominoTilePalette,
) {
    val start: Offset = Offset(-length / 2f, -thickness / 2f)
    val shadowOffset: Offset = start + Offset(thickness * 0.05f, thickness * 0.12f)
    val bevelOffset: Offset = start + Offset(0f, thickness * 0.07f)
    val face: Size = Size(length, thickness * 0.94f)
    val corner: CornerRadius = CornerRadius(thickness * 0.13f)
    val highlightOffset: Offset = start + Offset(thickness * 0.025f, thickness * 0.025f)
    val highlightSize: Size = Size(face.width - thickness * 0.05f, face.height - thickness * 0.05f)
    val ivoryBrush: Brush = Brush.linearGradient(
        listOf(palette.ivoryTop, palette.ivoryBottom),
        start,
        start + Offset(length, thickness),
    )
    val highlightStroke: Stroke = Stroke(thickness * 0.025f)
    private val inset: Float = thickness * 0.16f
    val backFrameOffset: Offset = start + Offset(inset, inset)
    val backFrameSize: Size = Size(length - inset * 2f, thickness * 0.94f - inset * 2f)
    val backFrameCorner: CornerRadius = CornerRadius(inset * 0.6f)
    val backDiamondStroke: Stroke = Stroke(thickness * 0.035f)
    val diamondPath: Path = Path().apply {
        moveTo(0f, -thickness * 0.23f)
        lineTo(thickness * 0.24f, 0f)
        lineTo(0f, thickness * 0.19f)
        lineTo(-thickness * 0.24f, 0f)
        close()
    }
}

internal fun DrawScope.drawCachedDominoBack(
    art: CachedDominoBack,
    center: Offset,
    rotationDegrees: Float,
) {
    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = rotationDegrees, pivot = Offset.Zero)
    }) {
        drawRoundRect(art.palette.shadow, art.shadowOffset, art.face, art.corner)
        drawRoundRect(art.palette.bevel, art.bevelOffset, art.face, art.corner)
        drawRoundRect(art.ivoryBrush, art.start, art.face, art.corner)
        drawRoundRect(
            art.palette.highlight,
            art.highlightOffset,
            art.highlightSize,
            art.corner,
            style = art.highlightStroke,
        )
        drawRoundRect(
            art.palette.backFrame,
            art.backFrameOffset,
            art.backFrameSize,
            art.backFrameCorner,
            style = art.highlightStroke,
        )
        drawPath(art.diamondPath, art.palette.backDiamond, style = art.backDiamondStroke)
    }
}

private class CachedDominoTile(
    size: Size,
    val palette: DominoTilePalette,
    val covered: Boolean,
    vertical: Boolean,
) {
    val rotation: Float = if (vertical) 90f else 0f
    private val length: Float = if (vertical) size.height else size.width
    val thickness: Float = if (vertical) size.width else size.height
    private val center: Offset = Offset(size.width / 2f, size.height / 2f)
    val start: Offset = center - Offset(length / 2f, thickness / 2f)
    val shadowOffset: Offset = start + Offset(thickness * 0.05f, thickness * 0.12f)
    val bevelOffset: Offset = start + Offset(0f, thickness * 0.07f)
    val face: Size = Size(length, thickness * 0.94f)
    val corner: CornerRadius = CornerRadius(thickness * 0.13f)
    val highlightOffset: Offset = start + Offset(thickness * 0.025f, thickness * 0.025f)
    val highlightSize: Size = Size(face.width - thickness * 0.05f, face.height - thickness * 0.05f)
    val ivoryBrush: Brush = Brush.linearGradient(
        listOf(palette.ivoryTop, palette.ivoryBottom),
        start,
        start + Offset(length, thickness),
    )
    val highlightStroke: Stroke = Stroke(thickness * 0.025f)
    private val inset: Float = thickness * 0.16f
    val backFrameOffset: Offset = start + Offset(inset, inset)
    val backFrameSize: Size = Size(length - inset * 2f, thickness * 0.94f - inset * 2f)
    val backFrameCorner: CornerRadius = CornerRadius(inset * 0.6f)
    val backDiamondStroke: Stroke? = if (covered) Stroke(thickness * 0.035f) else null
    val diamondPath: Path? = if (covered) {
        Path().apply {
            moveTo(center.x, center.y - thickness * 0.23f)
            lineTo(center.x + thickness * 0.24f, center.y)
            lineTo(center.x, center.y + thickness * 0.19f)
            lineTo(center.x - thickness * 0.24f, center.y)
            close()
        }
    } else {
        null
    }
    val dividerStart: Offset = Offset(center.x, start.y + thickness * 0.15f)
    val dividerEnd: Offset = Offset(center.x, start.y + thickness * 0.8f)
    val dividerWidth: Float = thickness * 0.035f
    val brassCenter: Offset = center - Offset(0f, thickness * 0.03f)
    val brassRadius: Float = thickness * 0.048f
    val leftPipOrigin: Offset = start + Offset(length * 0.25f, thickness * 0.47f)
    val rightPipOrigin: Offset = start + Offset(length * 0.75f, thickness * 0.47f)
}

/** Vector-drawn ivory, recessed pips, a brass pin and a raised edge; all artwork is code-native. */
private fun DrawScope.drawCachedDominoTile(art: CachedDominoTile, left: Int, right: Int) {
    rotate(art.rotation) {
        drawRoundRect(art.palette.shadow, art.shadowOffset, art.face, art.corner)
        drawRoundRect(art.palette.bevel, art.bevelOffset, art.face, art.corner)
        drawRoundRect(art.ivoryBrush, art.start, art.face, art.corner)
        drawRoundRect(
            art.palette.highlight,
            art.highlightOffset,
            art.highlightSize,
            art.corner,
            style = art.highlightStroke,
        )
        if (art.covered) {
            drawRoundRect(
                art.palette.backFrame,
                art.backFrameOffset,
                art.backFrameSize,
                art.backFrameCorner,
                style = art.highlightStroke,
            )
            val diamondPath = art.diamondPath
            val diamondStroke = art.backDiamondStroke
            if (diamondPath != null && diamondStroke != null) {
                drawPath(diamondPath, art.palette.backDiamond, style = diamondStroke)
            }
        } else {
            drawLine(art.palette.divider, art.dividerStart, art.dividerEnd, art.dividerWidth)
            drawCircle(art.palette.brassPin, art.brassRadius, art.brassCenter)
            drawPips(left, art.leftPipOrigin, art.thickness, art.palette)
            drawPips(right, art.rightPipOrigin, art.thickness, art.palette)
        }
    }
}

private fun DrawScope.drawPips(number: Int, origin: Offset, unit: Float, palette: DominoTilePalette) {
    if (number !in PIP_OFFSETS.indices) return
    val spread = unit * 0.24f
    val rimRadius = unit * 0.085f
    val coreRadius = unit * 0.075f
    val sheenRadius = unit * 0.045f
    val rimOffset = Offset(0f, unit * 0.018f)
    val sheenOffset = Offset(unit * 0.009f, unit * 0.008f)
    PIP_OFFSETS[number].forEach { point ->
        val position = origin + point * spread
        drawCircle(palette.pipRim, rimRadius, position + rimOffset)
        drawCircle(palette.pipCore, coreRadius, position)
        drawCircle(palette.pipSheen, sheenRadius, position - sheenOffset)
    }
}
