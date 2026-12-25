package com.parlor.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import com.parlor.app.di.allModules
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.shell.multiplayer.IncomingJoinLinks
import com.parlor.designsystem.theme.IosInterfaceStyleOverride
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.designsystem.theme.resolveIosInterfaceStyle
import com.parlor.storage.settings.SettingsStore
import kotlin.concurrent.Volatile
import org.koin.compose.koinInject
import org.koin.core.context.startKoin
import org.koin.mp.KoinPlatform
import platform.UIKit.UIUserInterfaceStyle

/**
 * iOS Compose Multiplatform entry. The Xcode wrapper (iosApp project) calls
 * this from SwiftUI / AppDelegate to host the Compose root view.
 *
 * The Koin start guard prevents a re-start if the iOS lifecycle invokes us
 * twice (e.g., on hot-reload).
 */
@Suppress("FunctionName", "Unused")
fun MainViewController() = ComposeUIViewController(
    configure = {
        // Input screens own IME padding and focused-field scrolling. Moving the
        // whole scene as well can push chrome offscreen and leave a second gap.
        onFocusBehavior = OnFocusBehavior.DoNothing
        startKoinOnce()
    },
) {
    IosDynamicType {
        val controller = LocalUIViewController.current
        val settings: SettingsStore = koinInject()
        val themeModeTag by settings.themeMode.collectAsState(initial = ThemeMode.Default.tag)
        val themeMode = ThemeMode.fromTag(themeModeTag)
        App(settings) { _, isForcedDark ->
            val style = when (resolveIosInterfaceStyle(themeMode, isForcedDark)) {
                IosInterfaceStyleOverride.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
                IosInterfaceStyleOverride.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
                IosInterfaceStyleOverride.Unspecified -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            }
            controller.overrideUserInterfaceStyle = style
            controller.parentViewController?.overrideUserInterfaceStyle = style
            controller.viewIfLoaded?.window?.overrideUserInterfaceStyle = style
        }
    }
}

@Volatile
private var koinStarted: Boolean = false

private fun startKoinOnce() {
    if (koinStarted) return
    startKoin { modules(allModules) }
    koinStarted = true
}

/** SwiftUI scenePhase bridge; lifecycle policy remains common Kotlin code. */
@Suppress("FunctionName", "Unused")
fun NotifyAppBackgrounded() {
    startKoinOnce()
    lifecycleCoordinator().notifyBackgrounded()
}

@Suppress("FunctionName", "Unused")
fun NotifyAppForegrounded() {
    startKoinOnce()
    lifecycleCoordinator().notifyActive()
}

/** Covers private UI without suspending the still-foreground LAN session. */
@Suppress("FunctionName", "Unused")
fun NotifyAppInactive() {
    startKoinOnce()
    lifecycleCoordinator().notifyInactive()
}

private fun lifecycleCoordinator(): AppLifecycleCoordinator =
    KoinPlatform.getKoin().get()

@Suppress("FunctionName", "Unused")
fun AcceptJoinLink(url: String) {
    IncomingJoinLinks.accept(url)
}
