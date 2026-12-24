package com.parlor.designsystem.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf

/** Optional convenience, never a wake lock, background task, or manual-lock override. */
@Composable
fun ScreenAwakeEffect(sessionId: String, enabled: Boolean) {
    val provided = LocalScreenAwakeHost.current
    val owned = provided == null
    val host = provided ?: rememberScreenAwakeHost()
    DisposableEffect(host, owned) {
        host.prepare()
        onDispose {
            host.setEnabled(false)
            if (owned) host.close()
        }
    }
    DisposableEffect(host, sessionId) {
        onDispose { host.setEnabled(false) }
    }
    SideEffect { host.setEnabled(enabled) }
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
