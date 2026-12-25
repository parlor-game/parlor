package com.parlor.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

    val isForcedDark: Boolean
        get() = activeCount > 0

    fun acquire() {
        activeCount += 1
    }

    fun release() {
        if (activeCount > 0) {
            activeCount -= 1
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
