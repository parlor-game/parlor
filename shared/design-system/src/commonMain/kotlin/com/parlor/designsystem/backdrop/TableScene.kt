package com.parlor.designsystem.backdrop

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

/** Decorative, non-interactive prints. The drawing never receives player or round data. */
enum class TablePrint { Skyline, Orbit, Ledger, Waves, Sparks, Felt }

fun Modifier.tableScene(print: TablePrint, pigment: Color): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val unit = size.minDimension.coerceAtLeast(1f)
    val light = Brush.radialGradient(
        listOf(pigment.copy(alpha = 0.17f), pigment.copy(alpha = 0f)),
        center = Offset(w * .82f, h * .78f),
        radius = unit * .94f,
    )
    val ink = pigment.copy(alpha = .09f)
    val line = Stroke(1.dp.toPx())
    onDrawBehind {
        drawRect(light)
        when (print) {
            TablePrint.Skyline -> {
                val block = w / 15
                repeat(15) { i ->
                    val roof = h - unit * (.09f + (i * 7 % 11) * .022f)
                    drawRect(ink, Offset(i * block, roof), Size(block, h - roof))
                    repeat(4) { floor ->
                        if ((i + floor) % 3 != 0) {
                            drawRect(ink, Offset((i + .3f) * block, roof + (floor + 1) * block * .5f),
                                Size(block * .18f, block * .22f))
                        }
                    }
                }
            }
            TablePrint.Orbit -> repeat(6) { i ->
                drawCircle(ink, unit * (.12f + i * .085f), Offset(w * .86f, h * .9f), style = line)
            }
            TablePrint.Ledger -> rotate(-12f) {
                repeat(16) { i ->
                    val y = h - unit * i / 18
                    drawLine(ink, Offset(w * .32f, y), Offset(w + unit, y), line.width)
                }
                drawLine(ink, Offset(w * .42f, h - unit), Offset(w * .42f, h), line.width)
            }
            TablePrint.Waves -> repeat(9) { i ->
                drawOval(ink, Offset(-w * .35f, h - unit * (.2f + i * .03f)),
                    Size(w * 1.7f, unit * .85f), style = line)
            }
            TablePrint.Sparks -> repeat(38) { i ->
                val point = Offset(w * ((i * 37) % 97) / 97, h - unit * ((i * 43) % 83) / 100)
                val arm = (2 + i % 5).dp.toPx()
                drawLine(ink, point - Offset(arm, 0f), point + Offset(arm, 0f), line.width)
                drawLine(ink, point - Offset(0f, arm), point + Offset(0f, arm), line.width)
            }
            TablePrint.Felt -> repeat(3) { i ->
                val radius = unit * (.24f + i * .03f)
                drawCircle(ink, radius, center, style = line)
            }
        }
    }
}
