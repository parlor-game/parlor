package com.parlor.sdk.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay

/**
 * Pause-aware periodic ticker for countdowns and timed table beats.
 *
 * Suspends when [active] is false and resumes cleanly when [active] becomes
 * true. Updating [onTick] does not restart the active tick interval.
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
        while (true) {
            delay(intervalMillis)
            currentOnTick()
        }
    }
}
