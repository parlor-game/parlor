package com.parlor.app.shell.results

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.parlor.app.resources.Res
import com.parlor.app.resources.share_copied
import com.parlor.app.resources.share_unavailable
import com.parlor.app.share.rememberPlatformShareBridge
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorToastSeverity
import com.parlor.designsystem.components.ParlorToastState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

internal enum class ShareResult { Finished, Copied, Unavailable }

internal fun interface PlatformShareBridge {
    /** Completes when a native sheet returns or a clipboard write finishes. */
    suspend fun share(payload: PublicSharePayload, chooserTitle: String): ShareResult
}

internal class ResultShareAction(
    private val scope: CoroutineScope,
    private val share: suspend (PublicSharePayload, String) -> Unit,
) {
    var inFlight by mutableStateOf(false)
        private set

    fun request(payload: PublicSharePayload, title: String) {
        if (!inFlight) {
            inFlight = true
            val started = TimeSource.Monotonic.markNow()
            scope.launch {
                try {
                    try {
                        share(payload, title)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                        // Platform share sheets may throw (e.g. ActivityNotFoundException); never crash appScope.
                        Unit
                    }
                    delay(SHARE_TAP_INTERVAL - started.elapsedNow())
                } finally {
                    inFlight = false
                }
            }
        }
    }
}

internal val LocalResultShareAction = staticCompositionLocalOf<ResultShareAction?> { null }

/** Owned by the app so masking or recomposing a result screen cannot release the share lock. */
@Composable
internal fun rememberResultShareAction(
    bridge: PlatformShareBridge = rememberPlatformShareBridge(),
    toast: ParlorToastState = LocalParlorToastState.current,
): ResultShareAction {
    val scope = rememberCoroutineScope()
    val currentBridge by rememberUpdatedState(bridge)
    val copied by rememberUpdatedState(stringResource(Res.string.share_copied))
    val unavailable by rememberUpdatedState(stringResource(Res.string.share_unavailable))
    return remember(scope, toast) {
        ResultShareAction(scope) { payload, title ->
            val result = try {
                currentBridge.share(payload, title)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                // Convert unexpected platform share sheet failures into a non-fatal toast.
                ShareResult.Unavailable
            }
            when (result) {
                ShareResult.Copied -> toast.show(copied)
                ShareResult.Unavailable -> toast.show(unavailable, ParlorToastSeverity.Warning)
                ShareResult.Finished -> Unit
            }
        }
    }
}

private val SHARE_TAP_INTERVAL = 450.milliseconds
