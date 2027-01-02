package com.parlor.designsystem.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf

/** Optional convenience, never a wake lock, background task, or manual-lock override. */
@Composable
fun ScreenAwakeEffect(sessionId: String, enabled: Boolean) {
    val providedHost = LocalScreenAwakeHost.current
    val host = providedHost ?: rememberScreenAwakeHost()
    val ownsHost = providedHost == null
    DisposableEffect(host, ownsHost) {
        host.prepare()
        onDispose {
            host.setEnabled(false)
            if (ownsHost) host.close()
        }
    }
    DisposableEffect(host, sessionId) {
        onDispose { host.setEnabled(false) }
    }
    LaunchedEffect(host, sessionId, enabled) {
        host.setEnabled(enabled)
    }
}

interface ScreenAwakeHost {
    fun prepare()
    fun setEnabled(enabled: Boolean)
    fun close()
}

val LocalScreenAwakeHost = staticCompositionLocalOf<ScreenAwakeHost?> { null }

@Composable
expect fun rememberScreenAwakeHost(): ScreenAwakeHost

/** Main-thread ownership: overlapping table disposal cannot release another table's lease. */
class ScreenAwakeLeases(
    private val read: () -> Boolean,
    private val write: (Boolean) -> Unit,
) {
    private val owners = mutableSetOf<Any>()
    private var previous = false

    fun acquire(owner: Any) {
        if (!owners.add(owner)) return
        if (owners.size == 1) {
            previous = read()
            write(true)
        }
    }

    fun release(owner: Any) {
        if (owners.remove(owner) && owners.isEmpty()) write(previous)
    }
}
