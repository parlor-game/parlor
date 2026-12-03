package com.parlor.app.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.parlor.app.shell.results.PlatformShareBridge
import com.parlor.app.shell.results.PublicSharePayload
import com.parlor.app.shell.results.ShareResult
import kotlinx.coroutines.CompletableDeferred

@Composable
internal actual fun rememberPlatformShareBridge(): PlatformShareBridge {
    // The locale provider wraps LocalContext in a resource-only configuration context.
    val activity = LocalView.current.context.findActivity()
    if (activity == null || LocalActivityResultRegistryOwner.current == null) {
        return remember { PlatformShareBridge { _, _ -> ShareResult.Unavailable } }
    }
    val pending = remember(activity) { AndroidShareResult() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        pending.completion?.complete(Unit)
    }
    return remember(activity, launcher) {
        PlatformShareBridge { payload, title ->
            val resumed = activity !is LifecycleOwner || activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (activity.isFinishing || activity.isDestroyed || !resumed) {
                ShareResult.Unavailable
            } else {
                pending.launch { launcher.launch(createShareChooser(payload, title)) }
            }
        }
    }
}

internal fun createShareChooser(payload: PublicSharePayload, title: String): Intent =
    Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, payload.text)
    }, title)

private tailrec fun Context.findActivity(): Activity? {
    if (this is Activity) return this
    val base = (this as? ContextWrapper)?.baseContext
    return if (base == null || base === this) null else base.findActivity()
}

private class AndroidShareResult {
    var completion: CompletableDeferred<Unit>? = null
        private set

    @Suppress("RedundantSuspendModifier") // CompletableDeferred.await is a real suspension point; KMP Detekt false-positive.
    suspend fun launch(openChooser: () -> Unit): ShareResult {
        val result = CompletableDeferred<Unit>()
        completion = result
        return try {
            if (tryOpen(openChooser)) {
                result.await()
                ShareResult.Finished
            } else {
                ShareResult.Unavailable
            }
        } finally {
            completion = null
        }
    }

    private fun tryOpen(openChooser: () -> Unit): Boolean = try {
        openChooser()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalStateException) {
        false
    }
}
