package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.LocalParlorColors
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.neonShell

/** Edge-to-edge full-screen catalog canvas with soft system-bar legibility fades. */
@Composable
fun LibrarySurface(
    modifier: Modifier,
    drawNavigationBarScrim: Boolean = true,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    val colors = ParlorTheme.colors.neonShell
    CompositionLocalProvider(LocalParlorColors provides colors) {
        BoxWithConstraints(
            modifier.background(colors.surfaceCanvas).dismissKeyboardOnTap(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val viewportWidth = rememberUpdatedState(maxWidth)
            CompositionLocalProvider(LocalLibraryViewportWidth provides viewportWidth) {
                content()
            }
            SystemBarScrims(
                canvasColor = colors.surfaceCanvas,
                drawNavigationBarScrim = drawNavigationBarScrim,
            )
        }
    }
}

@Composable
fun Modifier.libraryFocusOutline(
    shape: Shape,
    verticalInset: Dp = 0.dp,
): Modifier = then(
    LibraryFocusOutlineElement(
        shape = shape,
        outerWidth = ParlorTheme.borders.strong,
        outerColor = ParlorTheme.colors.textPrimary,
        innerWidth = ParlorTheme.spacing.xs,
        innerColor = ParlorTheme.colors.surfaceCanvas,
        verticalInset = verticalInset,
    ),
)

private data class LibraryFocusOutlineElement(
    val shape: Shape,
    val outerWidth: Dp,
    val outerColor: Color,
    val innerWidth: Dp,
    val innerColor: Color,
    val verticalInset: Dp,
) : ModifierNodeElement<LibraryFocusOutlineNode>() {
    override fun create(): LibraryFocusOutlineNode = LibraryFocusOutlineNode(
        shape = shape,
        outerWidth = outerWidth,
        outerColor = outerColor,
        innerWidth = innerWidth,
        innerColor = innerColor,
        verticalInset = verticalInset,
    )

    override fun update(node: LibraryFocusOutlineNode) {
        val invalidateOutline = node.shape != shape || node.verticalInset != verticalInset
        node.shape = shape
        node.outerWidth = outerWidth
        node.outerColor = outerColor
        node.innerWidth = innerWidth
        node.innerColor = innerColor
        node.verticalInset = verticalInset
        if (invalidateOutline) {
            node.clearOutlineCache()
        }
        if (node.isFocused) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "libraryFocusOutline"
        properties["shape"] = shape
        properties["verticalInset"] = verticalInset
    }
}

private class LibraryFocusOutlineNode(
    var shape: Shape,
    var outerWidth: Dp,
    var outerColor: Color,
    var innerWidth: Dp,
    var innerColor: Color,
    var verticalInset: Dp,
) : Modifier.Node(), FocusEventModifierNode, DrawModifierNode {
    var isFocused: Boolean = false
        private set
    private var cachedSize: Size = Size.Unspecified
    private var cachedLayoutDirection: LayoutDirection? = null
    private var cachedOutline: Outline? = null
    private val outlinePath = Path()

    fun clearOutlineCache() {
        cachedSize = Size.Unspecified
        cachedLayoutDirection = null
        cachedOutline = null
    }

    override fun onFocusEvent(focusState: FocusState) {
        val focused = focusState.isFocused
        if (isFocused != focused) {
            isFocused = focused
            invalidateDraw()
        }
    }

    override fun onDetach() {
        isFocused = false
        clearOutlineCache()
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!isFocused) return
        val insetPx = verticalInset.toPx()
        val drawHeight = (size.height - insetPx * 2f).coerceAtLeast(0f)
        if (size.width <= 0f || drawHeight <= 0f) return
        val outlineSize = Size(size.width, drawHeight)
        val outline = resolveOutline(outlineSize)
        val innerStroke = Stroke(width = innerWidth.toPx() * 2f)
        val outerStroke = Stroke(width = outerWidth.toPx() * 2f)
        translate(top = insetPx) {
            when (outline) {
                is Outline.Rectangle -> {
                    clipRect(right = outlineSize.width, bottom = outlineSize.height) {
                        drawRect(color = innerColor, size = outlineSize, style = innerStroke)
                        drawRect(color = outerColor, size = outlineSize, style = outerStroke)
                    }
                }
                is Outline.Rounded, is Outline.Generic -> {
                    clipPath(outlinePath) {
                        drawPath(path = outlinePath, color = innerColor, style = innerStroke)
                        drawPath(path = outlinePath, color = outerColor, style = outerStroke)
                    }
                }
            }
        }
    }

    private fun ContentDrawScope.resolveOutline(outlineSize: Size): Outline {
        val existing = cachedOutline
        if (existing != null && cachedSize == outlineSize && cachedLayoutDirection == layoutDirection) {
            return existing
        }
        val outline = shape.createOutline(outlineSize, layoutDirection, this)
        cachedSize = outlineSize
        cachedLayoutDirection = layoutDirection
        cachedOutline = outline
        outlinePath.reset()
        when (outline) {
            is Outline.Rounded -> outlinePath.addRoundRect(outline.roundRect)
            is Outline.Generic -> outlinePath.addPath(outline.path)
            is Outline.Rectangle -> Unit
        }
        return outline
    }
}
