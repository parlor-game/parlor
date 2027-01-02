package com.parlor.app

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.parlor.app.di.allModules
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.core.result.Result
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.room.NetError
import com.parlor.session.lobby.ProcessPartySessionOwner
import com.parlor.session.multidevice.MultiplayerSessionRole
import com.parlor.session.multidevice.ProcessMultiplayerSessionOwner
import com.parlor.session.multidevice.routeOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.startKoin
import org.koin.core.qualifier.named
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

/**
 * Desktop (JVM) entry. Single Compose window, cozy-noir from frame to frame.
 */
fun main(args: Array<String>) {
    if (args.contentEquals(arrayOf("--verify-distribution"))) {
        verifyDesktopDistribution()
        return
    }
    val koinApplication = startKoin { modules(allModules) }
    val coordinator = DesktopShutdownCoordinator(
        sessionOwner = koinApplication.koin.get(),
        partyOwner = koinApplication.koin.get(),
        sessionScope = koinApplication.koin.get(named("multiplayerSession")),
        transportScope = koinApplication.koin.get(named("p2pTransport")),
        closeKoin = koinApplication::close,
    )
    val lifecycle = koinApplication.koin.get<AppLifecycleCoordinator>()
    val shutdownHook = Thread(coordinator::shutdownAndCloseKoin, "parlor-desktop-shutdown-hook")
    Runtime.getRuntime().addShutdownHook(shutdownHook)

    try {
        application {
            var windowVisible by remember { mutableStateOf(true) }
            Window(
                visible = windowVisible,
                onCloseRequest = {
                    // Hide immediately on the AWT EDT and run bounded LAN teardown
                    // on a background thread so closing never freezes the UI or
                    // deadlocks with EDT-bound disposal.
                    windowVisible = false
                    coordinator.beginAsyncWindowClose {
                        SwingUtilities.invokeLater { exitApplication() }
                    }
                },
                title = "Parlor",
            ) {
                DisposableEffect(window, lifecycle) {
                    val listener = object : WindowAdapter() {
                        override fun windowGainedFocus(event: WindowEvent) = lifecycle.notifyActive()
                        override fun windowLostFocus(event: WindowEvent) = lifecycle.notifyInactive()
                        override fun windowIconified(event: WindowEvent) = lifecycle.notifyBackgrounded()
                        override fun windowDeiconified(event: WindowEvent) = lifecycle.notifyForegrounded()
                    }
                    window.addWindowFocusListener(listener)
                    window.addWindowListener(listener)
                    if (window.isFocused) lifecycle.notifyActive()
                    onDispose {
                        window.removeWindowFocusListener(listener)
                        window.removeWindowListener(listener)
                        lifecycle.notifyBackgrounded()
                    }
                }
                App()
            }
        }
    } finally {
        try {
            Runtime.getRuntime().removeShutdownHook(shutdownHook)
        } catch (_: IllegalStateException) {
            // JVM shutdown is already in progress.
        }
        coordinator.shutdownAndCloseKoin()
    }
}

private class DesktopShutdownCoordinator(
    private val sessionOwner: ProcessMultiplayerSessionOwner,
    private val partyOwner: ProcessPartySessionOwner,
    private val sessionScope: CoroutineScope,
    private val transportScope: CoroutineScope,
    private val closeKoin: () -> Unit,
) {
    private val shutdownStarted = AtomicBoolean(false)
    private val shutdownCompleted = CountDownLatch(1)
    private val windowCloseDispatched = AtomicBoolean(false)
    private val koinClosed = AtomicBoolean(false)

    fun beginAsyncWindowClose(onComplete: () -> Unit) {
        if (!windowCloseDispatched.compareAndSet(false, true)) return
        Thread(
            {
                try {
                    runShutdownOnce()
                } finally {
                    onComplete()
                }
            },
            "parlor-desktop-shutdown",
        ).start()
    }

    fun shutdownAndCloseKoin() {
        runShutdownOnce()
        if (koinClosed.compareAndSet(false, true)) {
            closeKoin()
        }
    }

    private fun runShutdownOnce() {
        if (shutdownStarted.compareAndSet(false, true)) {
            try {
                runBlocking {
                    shutdownDesktopMultiplayer(
                        sessionOwner = sessionOwner,
                        sessionScope = sessionScope,
                        transportScope = transportScope,
                        partyOwner = partyOwner,
                    )
                }
            } finally {
                shutdownCompleted.countDown()
            }
        } else {
            try {
                shutdownCompleted.await(DESKTOP_SHUTDOWN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }
}

/**
 * Desktop owns real LAN resources. Give logical Leave transactions for both
 * standalone multiplayer and party sessions a bounded opportunity to notify
 * peers/revoke credentials, then always cancel the process scopes so a stalled
 * transport cannot block the exit path or launch new work.
 */
internal suspend fun shutdownDesktopMultiplayer(
    sessionOwner: ProcessMultiplayerSessionOwner,
    sessionScope: CoroutineScope,
    transportScope: CoroutineScope,
    timeoutMillis: Long = DESKTOP_SHUTDOWN_TIMEOUT_MILLIS,
    partyOwner: ProcessPartySessionOwner? = null,
): Result<Unit, NetError> = try {
    withTimeoutOrNull(timeoutMillis) {
        val multiplayerResult = sessionOwner.state.value.routeOrNull?.let { route ->
            val reason = when (route.role) {
                MultiplayerSessionRole.Host -> SessionEndReason.HostLeft
                MultiplayerSessionRole.Peer -> SessionEndReason.Cancelled
            }
            sessionOwner.leaveRoute(route, reason)
        } ?: Result.Success(Unit)
        val partyResult = partyOwner?.session?.value?.let { partySession ->
            partyOwner.leave(partySession)
        } ?: Result.Success(Unit)
        when {
            multiplayerResult is Result.Failure -> multiplayerResult
            partyResult is Result.Failure -> partyResult
            else -> Result.Success(Unit)
        }
    } ?: Result.Failure(NetError.Timeout)
} finally {
    sessionScope.cancel("Desktop application is closing")
    transportScope.cancel("Desktop application is closing")
}

private const val DESKTOP_SHUTDOWN_TIMEOUT_MILLIS: Long = 5_000L
