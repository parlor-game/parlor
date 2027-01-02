package com.parlor.designsystem.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val DefaultLibraryViewportWidth: State<Dp> = mutableStateOf(Dp.Infinity)

/**
 * Stable [State] handle holding the enclosing [LibrarySurface] viewport width.
 * Because the [State] identity never changes, window/layout resizes never
 * invalidate composition subtrees; [LibraryTypeFit] reads `.value` only during
 * text layout measurement.
 */
internal val LocalLibraryViewportWidth = staticCompositionLocalOf<State<Dp>> { DefaultLibraryViewportWidth }

/** Fit the preferred number of lines on a small phone. At the type floor the complete text wraps. */
@Composable
fun LibraryText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Unspecified,
    preferredLines: Int = 1,
    minLines: Int = 1,
) {
    val viewportWidth = LocalLibraryViewportWidth.current
    val hasSpSize = style.fontSize.isSp && style.fontSize.value > 0f
    val size = if (hasSpSize) style.fontSize.value else 0f
    val floor = when {
        size >= 22f -> 18f
        size >= 17f -> 15f
        size >= 14f -> 14f
        else -> size
    }
    val fit = if (hasSpSize && size > floor) {
        LibraryTypeFit(
            minimum = floor.roundToInt(),
            maximum = size.roundToInt(),
            preferredLines = preferredLines,
            viewportWidth = viewportWidth,
        )
    } else {
        null
    }
    val resolvedLineHeight = resolveLibraryLineHeight(style)
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(
            color = color,
            textAlign = textAlign,
            lineHeight = resolvedLineHeight,
        ),
        autoSize = fit,
        minLines = minLines,
    )
}

internal fun resolveLibraryLineHeight(style: TextStyle): TextUnit =
    if (style.lineHeight.isSp && style.fontSize.isSp && style.fontSize.value > 0f) {
        (style.lineHeight.value / style.fontSize.value).em
    } else {
        style.lineHeight
    }

internal data class LibraryTypeFit(
    val minimum: Int,
    val maximum: Int,
    val preferredLines: Int,
    val viewportWidth: State<Dp> = DefaultLibraryViewportWidth,
) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints,
        text: AnnotatedString,
    ): TextUnit {
        val widthDp = viewportWidth.value
        if (widthDp >= NARROW_VIEWPORT_BREAKPOINT) return maximum.sp
        val fraction = ((widthDp.value - COMPACT_VIEWPORT_FLOOR_DP) / NARROW_VIEWPORT_SPAN_DP)
            .coerceIn(0f, 1f)
        // A small phone starts halfway down the display ramp, even for a short title.
        val effectiveMaximum = (minimum + (maximum - minimum) * (0.5f + fraction * 0.5f))
            .roundToInt()
            .coerceIn(minimum, maximum)
        return findFittingFontSize(minimum, effectiveMaximum) { candidate ->
            val layout = performLayout(constraints, text, candidate.sp)
            !layout.hasVisualOverflow && layout.lineCount <= preferredLines
        }.sp
    }
}

internal inline fun findFittingFontSize(
    minimum: Int,
    maximum: Int,
    fits: (Int) -> Boolean,
): Int {
    if (maximum <= minimum) return minimum
    if (fits(maximum)) return maximum
    var low = minimum
    var high = maximum - 1
    var best = minimum
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (fits(mid)) {
            best = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return best
}

private val NARROW_VIEWPORT_BREAKPOINT = 440.dp
private const val COMPACT_VIEWPORT_FLOOR_DP = 320f
private const val NARROW_VIEWPORT_SPAN_DP = 120f
