package com.parlor.games.whodunit.ui.timer

import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.state.WhodunitState
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Real-time ticker for the discussion timer.
 *
 * Drives `TimerTicked` / `TimerExpired` once per [tickInterval] while a timer
 * with the given [timerId] is active and unpaused. Pulls live state from
 * [currentState] on every iteration so a pause that arrives mid-delay is
 * honoured immediately on the next tick.
 *
 * Behaviour:
 *  - **Stops** when the timer is cleared (`state.public.timer == null`) or a
 *    different timer id appears — the next round's ticker should start as a
 *    separate `LaunchedEffect`, not piggy-back on this one.
 *  - **Skips ticks** while either `state.public.paused` (session-wide) or
 *    `timer.paused` (per-timer) is true. The visible countdown freezes
 *    without restarting the coroutine.
 *  - **Submits `TimerExpired`** when `remainingSeconds <= 1` so the reducer
 *    clears the timer cleanly and the round can advance.
 *  - **Excludes Leave-confirmation time**: the local organizer/host flow removes
 *    the containing game presentation while confirming Leave. Its effect is
 *    cancelled, not moved into a retained runtime. Stay starts a fresh delay
 *    from the unchanged remaining seconds; no elapsed-time catch-up is applied.
 *    Existing session/per-timer pauses remain owned by their original actions.
 *
 * Cancellation: the caller is expected to cancel this via the enclosing
 * coroutine scope (e.g. when the `LaunchedEffect` key changes or the
 * composition leaves). The loop respects cooperative cancellation through
 * [delay].
 */
suspend fun runDiscussionTickerLoop(
    currentState: () -> WhodunitState,
    submitAction: suspend (WhodunitAction) -> Unit,
    timerId: String,
    tickInterval: Duration = 1.seconds,
) {
    while (true) {
        delay(tickInterval)
        val state = currentState()
        val timer = state.public.timer
        if (timer == null || timer.timerId != timerId) {
            return
        }
        if (state.public.paused || timer.paused) {
            continue
        }
        if (timer.remainingSeconds <= 1) {
            submitAction(WhodunitAction.TimerExpired)
            return
        }
        submitAction(WhodunitAction.TimerTicked(timer.remainingSeconds - 1))
    }
}
