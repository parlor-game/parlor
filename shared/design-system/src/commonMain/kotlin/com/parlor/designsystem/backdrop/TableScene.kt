package com.parlor.designsystem.backdrop

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Decorative, non-interactive prints. The drawing never receives player or round data. */
enum class TablePrint { Skyline, Orbit, Ledger, Waves, Sparks, Felt }

fun Modifier.tableScene(print: TablePrint, pigment: Color): Modifier = clipToBounds().drawWithCache {
    val w = size.width
    val h = size.height
    val unit = size.minDimension.coerceAtLeast(1f)
    val ink = pigment.copy(alpha = 0.09f)
    val dpPx = 1.dp.toPx()
    val line = Stroke(dpPx)
    when (print) {
        TablePrint.Skyline -> {
            val (buildings, windows) = buildSkylinePaths(w, h, unit)
            onDrawBehind {
                drawPath(buildings, ink)
                drawPath(windows, ink)
            }
        }
        TablePrint.Orbit -> {
            val path = buildOrbitPath(w, h, unit)
            onDrawBehind { drawPath(path, ink, style = line) }
        }
        TablePrint.Ledger -> {
            val path = buildLedgerPath(w, h, unit)
            onDrawBehind { drawPath(path, ink, style = line) }
        }
        TablePrint.Waves -> {
            val path = buildWavesPath(w, h, unit)
            onDrawBehind { drawPath(path, ink, style = line) }
        }
        TablePrint.Sparks -> {
            val path = buildSparksPath(w, h, unit, dpPx)
            onDrawBehind { drawPath(path, ink, style = line) }
        }
        TablePrint.Felt -> {
            val path = buildFeltPath(w, h, unit)
            onDrawBehind { drawPath(path, ink, style = line) }
        }
    }
}

private fun buildSkylinePaths(w: Float, h: Float, unit: Float): Pair<Path, Path> {
    val buildings = Path()
    val windows = Path()
    val block = w / 15f
    repeat(15) { i ->
        val left = i * block
        val roof = h - unit * (0.09f + (i * 7 % 11) * 0.022f)
        buildings.addRect(Rect(left, roof, left + block, h))
        repeat(4) { floor ->
            if ((i + floor) % 3 != 0) {
                val winLeft = (i + 0.3f) * block
                val winTop = roof + (floor + 1) * block * 0.5f
                windows.addRect(Rect(winLeft, winTop, winLeft + block * 0.18f, winTop + block * 0.22f))
            }
        }
    }
    return buildings to windows
}

private fun buildOrbitPath(w: Float, h: Float, unit: Float): Path = Path().apply {
    val cx = w * 0.86f
    val cy = h * 0.9f
    repeat(6) { i ->
        val r = unit * (0.12f + i * 0.085f)
        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
    }
}

private fun buildLedgerPath(w: Float, h: Float, unit: Float): Path = Path().apply {
    val pivotX = w * 0.5f
    val pivotY = h * 0.5f
    val angle = -12.0 * PI / 180.0
    val cosA = cos(angle).toFloat()
    val sinA = sin(angle).toFloat()
    fun addRotatedLine(x1: Float, y1: Float, x2: Float, y2: Float) {
        val dx1 = x1 - pivotX
        val dy1 = y1 - pivotY
        val dx2 = x2 - pivotX
        val dy2 = y2 - pivotY
        moveTo(pivotX + dx1 * cosA - dy1 * sinA, pivotY + dx1 * sinA + dy1 * cosA)
        lineTo(pivotX + dx2 * cosA - dy2 * sinA, pivotY + dx2 * sinA + dy2 * cosA)
    }
    repeat(16) { i ->
        val y = h - unit * i / 18f
        addRotatedLine(w * 0.32f, y, w + unit, y)
    }
    addRotatedLine(w * 0.42f, h - unit, w * 0.42f, h)
}

private fun buildWavesPath(w: Float, h: Float, unit: Float): Path = Path().apply {
    val left = -w * 0.35f
    val right = left + w * 1.7f
    val ovalHeight = unit * 0.85f
    repeat(9) { i ->
        val top = h - unit * (0.2f + i * 0.03f)
        addOval(Rect(left, top, right, top + ovalHeight))
    }
}

private fun buildSparksPath(w: Float, h: Float, unit: Float, dpPx: Float): Path = Path().apply {
    repeat(38) { i ->
        val px = w * ((i * 37) % 97) / 97f
        val py = h - unit * ((i * 43) % 83) / 100f
        val arm = (2 + i % 5) * dpPx
        moveTo(px - arm, py)
        lineTo(px + arm, py)
        moveTo(px, py - arm)
        lineTo(px, py + arm)
    }
}

private fun buildFeltPath(w: Float, h: Float, unit: Float): Path = Path().apply {
    val cx = w * 0.5f
    val cy = h * 0.5f
    repeat(3) { i ->
        val r = unit * (0.24f + i * 0.03f)
        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
    }
}
