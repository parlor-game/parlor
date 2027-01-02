package com.parlor.transport.p2p

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Owned by one session collector, not by the lifetime of the transport kit. */
internal class ForegroundReconnectFallback(scope: CoroutineScope, resume: suspend () -> Unit) {
    private val waiting = MutableStateFlow(true)
    private val job = scope.launch {
        delay(NATIVE_RECONNECT_GRACE_MS)
        if (waiting.compareAndSet(true, false)) resume()
    }

    fun cancelIfWaiting() {
        // Once promotion begins, a late Connected emission must not cancel it
        // between retirement and installing the secure resume job. The room
        // rechecks physical/lifecycle ownership before committing retirement;
        // Leave/replacement still cancel this entire session-owned child.
        if (waiting.compareAndSet(true, false)) job.cancel()
    }

    internal companion object {
        // Keep P2pKit's native retry interval strictly shorter than the fallback
        // grace so brief LAN blips recover on the existing session instead of
        // forcing mDNS re-discovery, credential resume, and a host pause.
        const val P2P_NATIVE_RECONNECT_MAX_ATTEMPTS: Int = 10
        const val P2P_NATIVE_RECONNECT_RETRY_DELAY_MS: Long = 1_000L
        const val NATIVE_RECONNECT_GRACE_MS: Long = 4_000L

        // Detect silent Wi-Fi drops and half-open TCP sockets within <=10s
        // (strictly inside the 15s brief-background retention window).
        const val P2P_KEEPALIVE_PING_INTERVAL_MS: Long = 3_000L
        const val P2P_KEEPALIVE_TIMEOUT_MS: Long = 10_000L
    }
}
