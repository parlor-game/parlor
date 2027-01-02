package com.parlor.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/**
 * Severity buckets that map to a Parlor color from [com.parlor.designsystem.tokens.ParlorColors].
 */
enum class ParlorToastSeverity { Info, Success, Warning, Danger }

/**
 * One toast — created by features, rendered by [ParlorToastHost].
 *
 * `text` is already-localized; `severity` picks the leading-edge accent.
 * `id` identifies one presentation lifetime, including its exit animation.
 * The state coalesces adjacent equal text; IDs are not message deduplication keys.
 */
data class ParlorToast(
    val id: Long,
    val text: String,
    val severity: ParlorToastSeverity = ParlorToastSeverity.Info,
)

/**
 * State holder for the toast queue. One instance per app — install it
 * at the App root via [LocalParlorToastState]. Features emit via
 * `show(...)`; the host composable consumes [toasts] for rendering.
 *
 * The queue auto-expires entries after [defaultDurationMs]. Same-text
 * back-to-back toasts coalesce on insertion — the test for "Alice
 * disconnected" + "Alice disconnected" yields one toast, not two.
 */
class ParlorToastState(
    private val defaultDurationMs: Long = 3_500L,
) {
    private val _toasts: MutableStateFlow<List<ParlorToast>> = MutableStateFlow(emptyList())
    private val lastIdentity = MutableStateFlow(0L)
    val toasts: StateFlow<List<ParlorToast>> = _toasts
    fun show(text: String, severity: ParlorToastSeverity = ParlorToastSeverity.Info) {
        // Allocate outside the retryable queue update. A just-dismissed toast
        // can still own a composition/effect when the empty frame is conflated.
        // Never recycle its identity, even when the live queue is empty.
        val identity = lastIdentity.updateAndGet { previous ->
            check(previous < Long.MAX_VALUE) { "Toast identity space exhausted" }
            previous + 1L
        }
        _toasts.update { current ->
            if (current.lastOrNull()?.text == text) return@update current
            (current + ParlorToast(identity, text, severity)).takeLast(MAX_QUEUED_TOASTS)
        }
    }

    /** Internal — the host invokes this when its dismissal timer fires. */
    internal fun dismiss(id: Long) {
        _toasts.update { current -> current.filterNot { it.id == id } }
    }

    /** Read so the host can compute the dismiss delay. */
    internal fun duration(): Long = defaultDurationMs

    private companion object {
        /** A flood cannot retain an unbounded amount of localized UI text. */
        const val MAX_QUEUED_TOASTS: Int = 4
    }
}

/**
 * CompositionLocal that gives any descendant Composable a handle to the
 * app-wide toast queue. Wrap your App root in:
 *
 * ```
 * val toasts = remember { ParlorToastState() }
 * CompositionLocalProvider(LocalParlorToastState provides toasts) {
 *     Box { App(); ParlorToastHost(toasts) }
 * }
 * ```
 */
val LocalParlorToastState = compositionLocalOf<ParlorToastState> {
    error("LocalParlorToastState not provided — wrap the App root with one.")
}

/**
 * Renders the queue. Stack toasts bottom-up so the newest sits closest
 * to the user. Each toast auto-dismisses after its duration; users
 * cannot dismiss manually for the first pass — feature would have to
 * lean on a different primitive if interactive dismissal mattered.
 */
@Composable
fun ParlorToastHost(
    state: ParlorToastState = LocalParlorToastState.current,
    modifier: Modifier = Modifier,
) {
    val toasts by state.toasts.collectAsState()
    if (toasts.isEmpty()) return
    val motion = ParlorTheme.motion
    val enterFade = fadeIn(
        animationSpec = tween(motion.durationFast, easing = motion.easingStandard),
    )
    val exitFade = fadeOut(
        animationSpec = tween(motion.durationFast, easing = motion.easingStandard),
    )
    val enterTransition = if (ParlorTheme.reducedMotion) {
        enterFade
    } else {
        enterFade + slideInVertically(
            animationSpec = tween(motion.durationFast, easing = motion.easingStandard),
            initialOffsetY = { it / 2 },
        )
    }
    val exitTransition = if (ParlorTheme.reducedMotion) {
        exitFade
    } else {
        exitFade + slideOutVertically(
            animationSpec = tween(motion.durationFast, easing = motion.easingStandard),
            targetOffsetY = { it / 2 },
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                toastHostSafeAreaInsets(
                    navigationBars = WindowInsets.navigationBars,
                    displayCutout = WindowInsets.displayCutout,
                    ime = WindowInsets.ime,
                ),
            )
            .padding(ParlorTheme.spacing.l),
        verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val reducedMotion = ParlorTheme.reducedMotion
        toasts.forEach { toast ->
            // Per-toast auto-dismiss keyed on the stable toast id, so EVERY
            // queued toast expires — not just the newest. The previous single
            // LaunchedEffect keyed on toasts.lastOrNull() left older toasts
            // stranded forever (see PROBLEMS_PARLOR.md → ds-01).
            key(state, toast.id) {
                val visibleState = remember(toast.id) {
                    MutableTransitionState(reducedMotion).apply { targetState = true }
                }
                LaunchedEffect(toast.id) {
                    delay(state.duration())
                    visibleState.targetState = false
                    delay(motion.durationFast.toLong())
                    state.dismiss(toast.id)
                }
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter = enterTransition,
                    exit = exitTransition,
                ) {
                    ToastChip(toast)
                }
            }
        }
    }
}

internal fun toastHostSafeAreaInsets(
    navigationBars: WindowInsets,
    displayCutout: WindowInsets,
    ime: WindowInsets = WindowInsets(0, 0, 0, 0),
): WindowInsets = navigationBars
    .union(displayCutout)
    .union(ime)
    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)

@Composable
private fun ToastChip(toast: ParlorToast) {
    val accent: Color = when (toast.severity) {
        ParlorToastSeverity.Info -> ParlorTheme.colors.accentBrass
        ParlorToastSeverity.Success -> ParlorTheme.colors.semanticSuccess
        ParlorToastSeverity.Warning -> ParlorTheme.colors.accentEmber
        ParlorToastSeverity.Danger -> ParlorTheme.colors.semanticDanger
    }
    Box(
        modifier = Modifier
            .clip(ToastChipShape)
            .background(ParlorTheme.colors.surfaceElevated)
            .border(ParlorTheme.borders.hairline, accent.copy(alpha = 0.4f), ToastChipShape)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(
                horizontal = ParlorTheme.spacing.l,
                vertical = ParlorTheme.spacing.s,
            ),
    ) {
        Text(
            text = toast.text,
            style = ParlorTheme.typography.bodyMedium,
            color = accent,
        )
    }
}

private val ToastChipShape = RoundedCornerShape(24.dp)
