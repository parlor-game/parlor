package com.parlor.sdk.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Pause-aware periodic ticker for countdowns and timed table beats.
 *
 * Suspends when [active] is false and resumes cleanly when [active] becomes
 * true. Updating [onTick] does not restart the active tick interval.
 * Uses monotonic deadline scheduling to prevent cumulative delay drift.
 */
@Composable
fun GameTickEffect(
    active: Boolean,
    intervalMillis: Long,
    onTick: () -> Unit,
) {
    require(intervalMillis > 0L) { "Tick interval must be positive" }
    val currentOnTick by rememberUpdatedState(onTick)
    LaunchedEffect(active, intervalMillis) {
        if (!active) return@LaunchedEffect
        val interval = intervalMillis.milliseconds
        var nextDeadline = TimeSource.Monotonic.markNow() + interval
        while (true) {
            val remaining = (-nextDeadline.elapsedNow()).coerceIn(Duration.ZERO, interval)
            if (remaining > Duration.ZERO) {
                delay(remaining)
            }
            currentOnTick()
            nextDeadline += interval
            if (nextDeadline.elapsedNow() >= interval) {
                // Re-anchor after suspension/backgrounding instead of firing a catch-up burst.
                nextDeadline = TimeSource.Monotonic.markNow() + interval
            }
        }
    }
}
