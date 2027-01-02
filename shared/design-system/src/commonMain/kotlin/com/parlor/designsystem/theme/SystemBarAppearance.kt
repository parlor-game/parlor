package com.parlor.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Reference-counted coordinator for full-screen dark surfaces (privacy covers,
 * exit confirmations, dark-table games) that remain dark even while the user's
 * app theme is [ThemeMode.Light].
 *
 * Root platform shells provide an instance via [LocalDarkStatusBarController]
 * and inspect [isForcedDark] when choosing light vs. dark system status-bar
 * icon contrast.
 */
@Stable
class DarkStatusBarController {
    var activeCount: Int by mutableIntStateOf(0)
        private set

    var isForcedDark: Boolean by mutableStateOf(false)
        private set

    fun acquire() {
        val next = activeCount + 1
        activeCount = next
        if (next == 1) {
            isForcedDark = true
        }
    }

    fun release() {
        if (activeCount > 0) {
            val next = activeCount - 1
            activeCount = next
            if (next == 0) {
                isForcedDark = false
            }
        }
    }
}

val LocalDarkStatusBarController = staticCompositionLocalOf<DarkStatusBarController?> { null }

/**
 * Requests light (dark-background) status-bar icon contrast for the lifetime of
 * this composable while [enabled] is true. Multiple concurrent surfaces stack
 * via [DarkStatusBarController]'s reference count so dismissing an overlay does
 * not strip a dark status bar still needed by the screen underneath.
 */
@Composable
fun ForceDarkStatusBar(enabled: Boolean = true) {
    if (!enabled) return
    val controller = LocalDarkStatusBarController.current ?: return
    DisposableEffect(controller) {
        controller.acquire()
        onDispose { controller.release() }
    }
}

/** Platform-neutral UIKit `UIUserInterfaceStyle` override choice for iOS root shells. */
enum class IosInterfaceStyleOverride {
    Light,
    Dark,
    Unspecified,
}

/** Platform-neutral UIKit `UIStatusBarStyle` override choice for iOS root shells. */
enum class IosStatusBarStyleOverride {
    Default,
    LightContent,
    DarkContent,
}

/**
 * Resolves the iOS interface-style override strictly from Parlor's user-chosen [themeMode].
 *
 * Full-screen dark surfaces ([ForceDarkStatusBar]) must never override `UIUserInterfaceStyle`
 * under [ThemeMode.System] because mutating `overrideUserInterfaceStyle` feeds back into
 * UIKit's `traitCollection` and Compose's `isSystemInDarkTheme()`, flipping the whole app
 * into Dark Mode. Status-bar icon contrast is resolved separately via [resolveIosStatusBarStyle].
 */
fun resolveIosInterfaceStyle(
    themeMode: ThemeMode,
): IosInterfaceStyleOverride = when (themeMode) {
    ThemeMode.Dark -> IosInterfaceStyleOverride.Dark
    ThemeMode.Light -> IosInterfaceStyleOverride.Light
    ThemeMode.System -> IosInterfaceStyleOverride.Unspecified
}

/**
 * Resolves the iOS status-bar icon style for Parlor's active surface.
 *
 * Returns [IosStatusBarStyleOverride.Default] for resting [ThemeMode.System] surfaces so the
 * hosting `UIWindow` stays `.unspecified` and tracks live OS Light/Dark transitions; returns
 * [IosStatusBarStyleOverride.LightContent] whenever [isForcedDark] or [ThemeMode.Dark] is active.
 */
fun resolveIosStatusBarStyle(
    @Suppress("UNUSED_PARAMETER") isLightStatusBar: Boolean,
    themeMode: ThemeMode,
    isForcedDark: Boolean,
): IosStatusBarStyleOverride = when {
    isForcedDark -> IosStatusBarStyleOverride.LightContent
    themeMode == ThemeMode.Dark -> IosStatusBarStyleOverride.LightContent
    themeMode == ThemeMode.Light -> IosStatusBarStyleOverride.DarkContent
    else -> IosStatusBarStyleOverride.Default
}
