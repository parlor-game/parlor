package com.parlor.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import com.parlor.app.di.allModules
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.shell.multiplayer.IncomingJoinLinks
import com.parlor.designsystem.theme.IosInterfaceStyleOverride
import com.parlor.designsystem.theme.IosStatusBarStyleOverride
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.designsystem.theme.resolveIosInterfaceStyle
import com.parlor.designsystem.theme.resolveIosStatusBarStyle
import com.parlor.networking.transport.RoomTransport
import com.parlor.storage.settings.SettingsStore
import kotlin.concurrent.Volatile
import org.koin.compose.koinInject
import org.koin.core.context.startKoin
import org.koin.mp.KoinPlatform
import platform.Foundation.NSLock
import platform.UIKit.UIScreen
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController

/**
 * iOS Compose Multiplatform entry. The Xcode wrapper (iosApp project) calls
 * this from SwiftUI / AppDelegate to host the Compose root view.
 *
 * The Koin start guard prevents a re-start if the iOS lifecycle invokes us
 * twice (e.g., on hot-reload).
 */
@Suppress("FunctionName", "Unused")
fun MainViewController(): UIViewController = createMainViewController(onStatusBarStyleChange = null)

@Suppress("FunctionName", "Unused")
fun MainViewController(
    onStatusBarStyleChange: (String) -> Unit,
): UIViewController = createMainViewController(onStatusBarStyleChange = onStatusBarStyleChange)

private fun createMainViewController(
    onStatusBarStyleChange: ((String) -> Unit)?,
): UIViewController = ComposeUIViewController(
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
        val themeInterfaceStyle = when (resolveIosInterfaceStyle(themeMode)) {
            IosInterfaceStyleOverride.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
            IosInterfaceStyleOverride.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            IosInterfaceStyleOverride.Unspecified -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
        }
        val lastApplied = remember { LastAppliedIosSystemBars() }
        App(settings) { isLight, isForcedDark ->
            val currentBars = AppliedIosSystemBars(
                themeMode = themeMode,
                isLight = isLight,
                isForcedDark = isForcedDark,
            )
            if (lastApplied.bars == currentBars) return@App
            lastApplied.bars = currentBars

            val statusBarStyle = resolveIosStatusBarStyle(
                isLightStatusBar = isLight,
                themeMode = themeMode,
                isForcedDark = isForcedDark,
            )
            // Keep Compose's controller pinned to the real app/OS trait BEFORE darkening the
            // host UIWindow for SwiftUI's root UIHostingController status bar, so isSystemInDarkTheme()
            // never flips Light mode into Dark mode during ForceDarkStatusBar() overlays.
            val contentStyle = if (themeMode == ThemeMode.System && isForcedDark) {
                controller.viewIfLoaded?.window?.windowScene?.screen?.traitCollection?.userInterfaceStyle
                    ?: UIScreen.mainScreen.traitCollection.userInterfaceStyle
            } else {
                themeInterfaceStyle
            }
            if (controller.overrideUserInterfaceStyle != contentStyle) {
                controller.overrideUserInterfaceStyle = contentStyle
            }
            val statusBarTag = statusBarStyle.iosStyleTag()
            if (onStatusBarStyleChange != null) {
                if (lastApplied.statusBarTag != statusBarTag) {
                    lastApplied.statusBarTag = statusBarTag
                    onStatusBarStyleChange.invoke(statusBarTag)
                } else {
                    syncHostInterfaceStyles(
                        controller = controller,
                        contentStyle = contentStyle,
                        isForcedDark = isForcedDark,
                        themeInterfaceStyle = themeInterfaceStyle,
                    )
                }
            } else {
                syncHostInterfaceStyles(
                    controller = controller,
                    contentStyle = contentStyle,
                    isForcedDark = isForcedDark,
                    themeInterfaceStyle = themeInterfaceStyle,
                )
            }
        }
    }
}

private data class AppliedIosSystemBars(
    val themeMode: ThemeMode,
    val isLight: Boolean,
    val isForcedDark: Boolean,
)

private class LastAppliedIosSystemBars {
    var bars: AppliedIosSystemBars? = null
    var statusBarTag: String? = null
}

private fun syncHostInterfaceStyles(
    controller: UIViewController,
    contentStyle: UIUserInterfaceStyle,
    isForcedDark: Boolean,
    themeInterfaceStyle: UIUserInterfaceStyle,
) {
    val windowStyle = if (isForcedDark) {
        UIUserInterfaceStyle.UIUserInterfaceStyleDark
    } else {
        themeInterfaceStyle
    }
    controller.parentViewController?.let { parent ->
        if (parent.overrideUserInterfaceStyle != contentStyle) {
            parent.overrideUserInterfaceStyle = contentStyle
        }
    }
    controller.viewIfLoaded?.window?.let { window ->
        if (window.overrideUserInterfaceStyle != windowStyle) {
            window.overrideUserInterfaceStyle = windowStyle
        }
    }
}

private fun IosStatusBarStyleOverride.iosStyleTag(): String = when (this) {
    IosStatusBarStyleOverride.Default -> "default"
    IosStatusBarStyleOverride.LightContent -> "light"
    IosStatusBarStyleOverride.DarkContent -> "dark"
}

private val koinStartLock = NSLock()

@Volatile
private var koinStarted: Boolean = false

private fun startKoinOnce() {
    if (koinStarted) return
    koinStartLock.lock()
    try {
        if (koinStarted) return
        startKoin { modules(allModules) }
        koinStarted = true
    } finally {
        koinStartLock.unlock()
    }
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

/** Reports whether a multiplayer room is active so SwiftUI can request bounded background grace. */
@Suppress("FunctionName", "Unused")
fun HasActiveMultiplayerRoom(): Boolean {
    if (!koinStarted) return false
    return KoinPlatform.getKoin().get<RoomTransport>().hasActiveRoom
}

/** Forces immediate hard suspension when iOS notifies that background execution time is expiring. */
@Suppress("FunctionName", "Unused")
fun NotifyAppBackgroundTimeExpiring() {
    if (!koinStarted) return
    KoinPlatform.getKoin().get<RoomTransport>().notifyAppBackgroundTimeExpiring()
}

/** Registers the callback fired when background transport teardown or retention settles. */
@Suppress("FunctionName", "Unused")
fun RegisterBackgroundWorkSettledCallback(onSettled: () -> Unit) {
    startKoinOnce()
    KoinPlatform.getKoin().get<RoomTransport>().setOnBackgroundWorkSettled(onSettled)
}

private fun lifecycleCoordinator(): AppLifecycleCoordinator =
    KoinPlatform.getKoin().get()

@Suppress("FunctionName", "Unused")
fun AcceptJoinLink(url: String) {
    IncomingJoinLinks.accept(url)
}
