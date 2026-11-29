package com.parlor.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIContentSizeCategoryAccessibilityExtraExtraExtraLarge
import platform.UIKit.UIContentSizeCategoryAccessibilityExtraExtraLarge
import platform.UIKit.UIContentSizeCategoryAccessibilityExtraLarge
import platform.UIKit.UIContentSizeCategoryAccessibilityLarge
import platform.UIKit.UIContentSizeCategoryAccessibilityMedium
import platform.UIKit.UIContentSizeCategoryDidChangeNotification
import platform.UIKit.UIContentSizeCategoryExtraExtraExtraLarge
import platform.UIKit.UIContentSizeCategoryExtraExtraLarge
import platform.UIKit.UIContentSizeCategoryExtraLarge
import platform.UIKit.UIContentSizeCategoryExtraSmall
import platform.UIKit.UIContentSizeCategoryMedium
import platform.UIKit.UIContentSizeCategoryNewValueKey
import platform.UIKit.UIContentSizeCategorySmall

@Composable
internal fun IosDynamicType(content: @Composable () -> Unit) {
    val sceneDensity = LocalDensity.current
    var liveFontScale by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(Unit) {
        val notifications = NSNotificationCenter.defaultCenter
        val observer = notifications.addObserverForName(
            name = UIContentSizeCategoryDidChangeNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { notification ->
            val category = notification?.userInfo?.get(UIContentSizeCategoryNewValueKey) as? String
            if (category != null) liveFontScale = fontScaleForCategory(category)
        }
        onDispose { notifications.removeObserver(observer) }
    }

    val density = Density(sceneDensity.density, liveFontScale ?: sceneDensity.fontScale)
    CompositionLocalProvider(LocalDensity provides density, content = content)
}

// Match the Compose iOS category scale at launch so live and cold layouts agree.
// Remove this bridge when the Compose scene itself propagates live font scale.
private fun fontScaleForCategory(category: String): Float = when (category) {
    UIContentSizeCategoryExtraSmall -> EXTRA_SMALL_FONT_SCALE
    UIContentSizeCategorySmall -> SMALL_FONT_SCALE
    UIContentSizeCategoryMedium -> MEDIUM_FONT_SCALE
    UIContentSizeCategoryExtraLarge -> EXTRA_LARGE_FONT_SCALE
    UIContentSizeCategoryExtraExtraLarge -> EXTRA_EXTRA_LARGE_FONT_SCALE
    UIContentSizeCategoryExtraExtraExtraLarge -> EXTRA_EXTRA_EXTRA_LARGE_FONT_SCALE
    UIContentSizeCategoryAccessibilityMedium -> ACCESSIBILITY_MEDIUM_FONT_SCALE
    UIContentSizeCategoryAccessibilityLarge -> ACCESSIBILITY_LARGE_FONT_SCALE
    UIContentSizeCategoryAccessibilityExtraLarge -> ACCESSIBILITY_EXTRA_LARGE_FONT_SCALE
    UIContentSizeCategoryAccessibilityExtraExtraLarge -> ACCESSIBILITY_EXTRA_EXTRA_LARGE_FONT_SCALE
    UIContentSizeCategoryAccessibilityExtraExtraExtraLarge -> ACCESSIBILITY_EXTRA_EXTRA_EXTRA_LARGE_FONT_SCALE
    else -> 1f
}

private const val EXTRA_SMALL_FONT_SCALE = 0.8f
private const val SMALL_FONT_SCALE = 0.85f
private const val MEDIUM_FONT_SCALE = 0.9f
private const val EXTRA_LARGE_FONT_SCALE = 1.1f
private const val EXTRA_EXTRA_LARGE_FONT_SCALE = 1.2f
private const val EXTRA_EXTRA_EXTRA_LARGE_FONT_SCALE = 1.3f
private const val ACCESSIBILITY_MEDIUM_FONT_SCALE = 1.4f
private const val ACCESSIBILITY_LARGE_FONT_SCALE = 1.5f
private const val ACCESSIBILITY_EXTRA_LARGE_FONT_SCALE = 1.6f
private const val ACCESSIBILITY_EXTRA_EXTRA_LARGE_FONT_SCALE = 1.7f
private const val ACCESSIBILITY_EXTRA_EXTRA_EXTRA_LARGE_FONT_SCALE = 1.8f
