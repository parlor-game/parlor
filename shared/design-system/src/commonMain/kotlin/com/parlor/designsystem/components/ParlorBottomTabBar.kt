package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.actionFill
import com.parlor.designsystem.tokens.actionInk
import com.parlor.designsystem.tokens.neonShell
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveNavigationBar
import io.github.nativra.ui.navigation.UIKitTabBarConfiguration
import io.github.nativra.ui.navigation.UIKitUITabBarItem
import io.github.nativra.ui.uikit.UIKitImage

/** A destination in the shell dock, with a localized label and accessible description. */
@Immutable
data class ParlorBottomTab(
    val label: String,
    val contentDescription: String,
    val icon: ImageVector,
    val hasBadge: Boolean = false,
    val iosSymbol: String? = null,
    val iosSelectedSymbol: String? = null,
)

/**
 * Adaptive shell navigation bar powered by Nativra:
 * - On iOS, renders a native UIKit [UITabBar] (with iOS 26+ Liquid Glass appearance) using SF Symbols.
 * - On Android and Desktop, renders a Material 3 [NavigationBar] styled with Parlor's Obsidian & Ivory tokens.
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun ParlorBottomTabBar(
    tabs: List<ParlorBottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
) {
    val colors = ParlorTheme.colors.neonShell
    val enlarged = LocalDensity.current.fontScale >= 1.5f
    val safeEdges = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
    val nativeFloating = floating && usesNativeFloatingTabBar
    val dock = modifier.parlorDockContainer(
        floating = floating,
        nativeFloating = nativeFloating,
        safeEdges = safeEdges,
    )
    val iosItems = remember(tabs) {
        tabs.map { tab ->
            val normalImage = tab.iosSymbol?.let(UIKitImage::SystemName) ?: UIKitImage.Vector(tab.icon)
            val selectedImage = tab.iosSelectedSymbol?.let(UIKitImage::SystemName)
            UIKitUITabBarItem(
                title = tab.label,
                image = normalImage,
                selectedImage = selectedImage,
            )
        }
    }
    val iosConfiguration = remember(colors.accentEmber, colors.textTertiary) {
        UIKitTabBarConfiguration(
            selectedItemColor = colors.accentEmber,
            unselectedItemColor = colors.textTertiary,
            isTranslucent = true,
        )
    }

    AdaptiveNavigationBar(
        modifier = dock,
        containerColor = if (nativeFloating) Color.Transparent else colors.surfaceElevated,
        contentColor = colors.textPrimary,
        tonalElevation = 0.dp,
        windowInsets = if (floating) ZeroWindowInsets else safeEdges,
        iosItems = iosItems,
        iosSelectedIndex = selectedIndex,
        iosOnItemSelected = onTabSelected,
        iosConfiguration = iosConfiguration,
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            val contentColor = if (selected) colors.accentEmber else colors.textTertiary
            NavigationBarItem(
                selected = selected,
                onClick = { onTabSelected(index) },
                icon = {
                    Box {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = if (selected) colors.actionInk else contentColor,
                            modifier = Modifier.size(24.dp),
                        )
                        if (tab.hasBadge) {
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(x = 5.dp)
                                    .size(5.dp).background(colors.accentEmber, CircleShape),
                            )
                        }
                    }
                },
                label = {
                    val lines = if (enlarged && tab.label.any { it.isWhitespace() }) 2 else 1
                    val autoSize = when {
                        !enlarged -> CompactTabLabelFit
                        lines == 2 -> EnlargedMultiLineTabLabelFit
                        else -> EnlargedSingleLineTabLabelFit
                    }
                    BasicText(
                        text = tab.label,
                        modifier = Modifier.clearAndSetSemantics {},
                        style = ParlorTheme.typography.labelMedium.copy(
                            color = contentColor,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            lineHeight = 1.2.em,
                        ),
                        autoSize = autoSize,
                        maxLines = lines,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.accentEmber,
                    selectedTextColor = colors.accentEmber,
                    unselectedIconColor = colors.textTertiary,
                    unselectedTextColor = colors.textTertiary,
                    indicatorColor = colors.actionFill,
                ),
                modifier = Modifier
                    .heightIn(min = ParlorTheme.spacing.xxl)
                    .semantics {
                        contentDescription = tab.contentDescription
                    },
            )
        }
    }
}

@Composable
private fun Modifier.parlorDockContainer(
    floating: Boolean,
    nativeFloating: Boolean,
    safeEdges: WindowInsets,
): Modifier {
    val colors = ParlorTheme.colors.neonShell
    val canvas = colors.surfaceCanvas
    return when {
        nativeFloating -> {
            // Native UIKit UITabBar on iOS already provides its own floating capsule;
            // avoid drawing a second Compose rounded pill bar underneath it.
            drawWithCache {
                val fade = 24.dp.toPx()
                val brush = Brush.verticalGradient(
                    0f to canvas.copy(alpha = 0f),
                    0.6f to canvas.copy(alpha = 0.72f),
                    1f to canvas,
                    startY = -fade,
                    endY = size.height,
                )
                val topLeft = Offset(0f, -fade)
                val rectSize = Size(size.width, size.height + fade)
                onDrawBehind {
                    drawRect(brush = brush, topLeft = topLeft, size = rectSize)
                }
            }.windowInsetsPadding(safeEdges).fillMaxWidth()
        }
        floating -> {
            drawWithCache {
                // Soften the last visible row as it passes under the floating navigation.
                val fade = 28.dp.toPx()
                val brush = Brush.verticalGradient(
                    0f to canvas.copy(alpha = 0f),
                    0.52f to canvas.copy(alpha = 0.85f),
                    1f to canvas,
                    startY = -fade,
                    endY = size.height,
                )
                val topLeft = Offset(0f, -fade)
                val rectSize = Size(size.width, size.height + fade)
                onDrawBehind {
                    drawRect(brush = brush, topLeft = topLeft, size = rectSize)
                }
            }.windowInsetsPadding(safeEdges).widthIn(max = 520.dp).fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .shadow(12.dp, FloatingDockShape).clip(FloatingDockShape).background(colors.surfaceElevated)
        }
        else -> fillMaxWidth().background(colors.surfaceCanvas)
    }
}

private val ZeroWindowInsets = WindowInsets(0, 0, 0, 0)
private val FloatingDockShape = RoundedCornerShape(36.dp)
private val CompactTabLabelFit = LibraryTypeFit(minimum = 9, maximum = 11, preferredLines = 1)
private val EnlargedSingleLineTabLabelFit = LibraryTypeFit(minimum = 8, maximum = 11, preferredLines = 1)
private val EnlargedMultiLineTabLabelFit = LibraryTypeFit(minimum = 8, maximum = 11, preferredLines = 2)
