package com.parlor.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.shell.multiplayer.IncomingJoinLinks
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.getKoin

/**
 * The single Activity. Compose owns navigation; the system bars are drawn
 * edge-to-edge so the cozy-noir backdrop runs from frame to frame.
 */
class MainActivity : ComponentActivity() {
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        getKoin().get<AppLifecycleCoordinator>().notifyWindowFocus(
            focused = hasFocus,
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptInvitation(intent)
    }

    private fun acceptInvitation(intent: Intent?) {
        if (intent == null) return
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        if (intent.action == Intent.ACTION_VIEW) intent.dataString?.let(IncomingJoinLinks::accept)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prewarmer = (application as? ParlorApplication)?.settingsPrewarmer
        val settingsLoad = if (prewarmer?.loadedOrNull() == null) {
            prewarmer?.startOrJoin { getKoin().get<SettingsStore>() }
        } else {
            null
        }
        if (savedInstanceState == null) acceptInvitation(intent)
        // Roles and private actions are visible in the app. Android 13 added a
        // dedicated Recents-thumbnail control, which preserves the player's
        // ability to capture an intentional screenshot. Older supported
        // releases need FLAG_SECURE for reliable Recents privacy; its broader
        // screenshot/screen-recording restriction is the safe fallback.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        // Install Compose synchronously. Warm starts and Activity recreations
        // read the already-loaded store immediately; cold starts overlap
        // disk I/O with view setup and draw an explicit first-frame surface
        // without blocking the UI thread.
        setContent {
            val settings by produceState<SettingsStore?>(
                initialValue = prewarmer?.loadedOrNull(),
            ) {
                if (value == null) {
                    value = settingsLoad?.await()
                        ?: loadSettingsForFirstComposition { getKoin().get<SettingsStore>() }
                }
            }
            val loadedSettings = settings
            if (loadedSettings == null) {
                ParlorTheme {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ParlorTheme.colors.surfaceCanvas),
                    )
                }
            } else {
                val insetsController = remember(window) {
                    WindowCompat.getInsetsController(window, window.decorView)
                }
                val lastAppliedSystemBars = remember(window) { LastAppliedAndroidSystemBars() }
                App(loadedSettings) { isLight, _ ->
                    if (lastAppliedSystemBars.isLight != isLight) {
                        lastAppliedSystemBars.isLight = isLight
                        insetsController.isAppearanceLightStatusBars = isLight
                        insetsController.isAppearanceLightNavigationBars = isLight
                    }
                }
            }
        }
    }
}

private class LastAppliedAndroidSystemBars {
    var isLight: Boolean? = null
}

/** Keeps the first disk-backed preference load outside Android's UI dispatcher. */
@Suppress("RedundantSuspendModifier") // withContext is the owned dispatcher hop under test.
internal suspend fun loadSettingsForFirstComposition(
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    load: () -> SettingsStore,
): SettingsStore = withContext(dispatcher) { load() }
