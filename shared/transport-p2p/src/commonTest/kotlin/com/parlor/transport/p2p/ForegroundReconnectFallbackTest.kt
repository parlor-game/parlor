package com.parlor.transport.p2p

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundReconnectFallbackTest {
    @Test
    fun nativeGraceAllowsNativeReconnectAttemptsBeforeFallback() {
        assertTrue(
            ForegroundReconnectFallback.NATIVE_RECONNECT_GRACE_MS >
                ForegroundReconnectFallback.P2P_NATIVE_RECONNECT_RETRY_DELAY_MS,
        )
    }

    @Test
    fun nativeRecoveryBeforeDeadlineCancelsTheFallback() = runTest {
        var calls = 0
        val fallback = ForegroundReconnectFallback(backgroundScope) { calls++ }
        runCurrent()
        advanceTimeBy(ForegroundReconnectFallback.NATIVE_RECONNECT_GRACE_MS - 1L)
        fallback.cancelIfWaiting()
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(0, calls)
    }

    @Test
    fun lateConnectedCannotInterruptAClaimedRetirementTransaction() = runTest {
        val release = CompletableDeferred<Unit>()
        var started = false
        var completed = false
        val fallback = ForegroundReconnectFallback(backgroundScope) {
            started = true
            release.await()
            completed = true
        }
        runCurrent()
        advanceTimeBy(ForegroundReconnectFallback.NATIVE_RECONNECT_GRACE_MS)
        runCurrent()
        assertTrue(started)
        fallback.cancelIfWaiting()
        release.complete(Unit)
        runCurrent()
        assertTrue(completed)
    }

    @Test
    fun closingTheOwningSessionStillCancelsAnAlreadyClaimedFallback() = runTest {
        val release = CompletableDeferred<Unit>()
        var started = false
        var completed = false
        val owner = backgroundScope.launch {
            ForegroundReconnectFallback(this) {
                started = true
                release.await()
                completed = true
            }
            awaitCancellation()
        }
        runCurrent()
        advanceTimeBy(ForegroundReconnectFallback.NATIVE_RECONNECT_GRACE_MS)
        runCurrent()
        assertTrue(started)
        owner.cancelAndJoin()
        release.complete(Unit)
        runCurrent()
        assertFalse(completed)
    }
}
