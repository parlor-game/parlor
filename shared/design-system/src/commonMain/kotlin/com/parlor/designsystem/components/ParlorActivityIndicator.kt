package com.parlor.designsystem.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.parlor.designsystem.theme.ParlorTheme
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator

/**
 * Indeterminate activity status that remains semantically indeterminate while
 * replacing continuous rotation with a static open ring under reduced motion.
 */
@Composable
fun ParlorActivityIndicator(
    modifier: Modifier = Modifier,
    color: Color = ParlorTheme.colors.accentEmber,
    trackColor: Color = ParlorTheme.colors.borderSubtle,
    strokeWidth: Dp = ParlorTheme.borders.strong,
) {
    val semanticModifier = modifier.semantics {
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }
    if (ParlorTheme.reducedMotion) {
        Spacer(
            modifier = semanticModifier.drawWithCache {
                val stroke = strokeWidth.toPx()
                val inset = stroke / 2f
                val arcSize = Size(
                    width = (size.width - stroke).coerceAtLeast(0f),
                    height = (size.height - stroke).coerceAtLeast(0f),
                )
                val style = Stroke(width = stroke)
                val topLeft = Offset(inset, inset)
                onDrawBehind {
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = style,
                    )
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = STATIC_ACTIVITY_SWEEP_DEGREES,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = style,
                    )
                }
            },
        )
    } else {
        AdaptiveCircularProgressIndicator(
            modifier = semanticModifier,
            color = color,
            trackColor = trackColor,
            strokeWidth = strokeWidth,
        )
    }
}

private const val STATIC_ACTIVITY_SWEEP_DEGREES: Float = 270f
