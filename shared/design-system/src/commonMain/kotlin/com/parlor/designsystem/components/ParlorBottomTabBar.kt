package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.neonShell
import io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.AdaptiveNavigationBar
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitTabBarConfiguration
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUITabBarItem
import io.github.apdelrahman1911.nativecmpkit.ui.uikit.UIKitImage

/** A destination in the shell dock, with a localized label and accessible description. */
data class ParlorBottomTab(
    val label: String,
    val contentDescription: String,
    val icon: ImageVector,
    val hasBadge: Boolean = false,
    val iosSymbol: String? = null,
    val iosSelectedSymbol: String? = null,
)

/**
 * Adaptive shell navigation bar powered by NativeCmpKit:
 * - On iOS, renders a native UIKit [UITabBar] (with iOS 26+ Liquid Glass appearance) using SF Symbols.
 * - On Android and Desktop, renders a Material 3 [NavigationBar] styled with Parlor's Obsidian & Ivory tokens.
 */
@OptIn(ExperimentalNativeCmpKitUiApi::class)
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
    val containerBackdrop = if (floating) Modifier else Modifier.background(colors.surfaceCanvas)
    val iosItems = tabs.map { tab ->
        val normalImage = tab.iosSymbol?.let(UIKitImage::SystemName) ?: UIKitImage.Vector(tab.icon)
        val selectedImage = tab.iosSelectedSymbol?.let(UIKitImage::SystemName)
        UIKitUITabBarItem(
            title = tab.label,
            image = normalImage,
            selectedImage = selectedImage,
        )
    }

    AdaptiveNavigationBar(
        modifier = modifier.fillMaxWidth().then(containerBackdrop),
        containerColor = colors.surfaceElevated,
        contentColor = colors.textPrimary,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom),
        iosItems = iosItems,
        iosSelectedIndex = selectedIndex,
        iosOnItemSelected = onTabSelected,
        iosConfiguration = UIKitTabBarConfiguration(
            selectedItemColor = colors.accentEmber,
            unselectedItemColor = colors.textTertiary,
            isTranslucent = true,
        ),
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
                            tint = contentColor,
                            modifier = Modifier.size(20.dp),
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
                    Text(
                        text = tab.label,
                        modifier = Modifier.clearAndSetSemantics {},
                        style = ParlorTheme.typography.labelMedium.copy(
                            fontSize = if (enlarged) 10.sp else 11.sp,
                            lineHeight = if (enlarged) 14.sp else 13.sp,
                        ),
                        color = contentColor,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.accentEmber,
                    selectedTextColor = colors.accentEmber,
                    unselectedIconColor = colors.textTertiary,
                    unselectedTextColor = colors.textTertiary,
                    indicatorColor = colors.accentEmber.copy(alpha = SELECTED_WASH_ALPHA),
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

private const val SELECTED_WASH_ALPHA = 0.14f
