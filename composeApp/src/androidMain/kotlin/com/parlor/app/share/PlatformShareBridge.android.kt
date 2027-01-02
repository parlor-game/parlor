package com.parlor.app.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.parlor.app.shell.results.PlatformShareBridge
import com.parlor.app.shell.results.PublicSharePayload
import com.parlor.app.shell.results.ShareResult
import kotlinx.coroutines.CompletableDeferred
import java.util.UUID

@Composable
internal actual fun rememberPlatformShareBridge(): PlatformShareBridge {
    // ProvideAppLanguage wraps LocalContext in a resource-only configuration context,
    // which hides MainActivity from LocalActivityResultRegistryOwner's LocalContext lookup.
    val activity = LocalView.current.context.findActivity()
    val registryOwner = LocalActivityResultRegistryOwner.current ?: (activity as? ActivityResultRegistryOwner)
    if (activity == null || registryOwner == null) {
        return remember { PlatformShareBridge { _, _ -> ShareResult.Unavailable } }
    }
    val pending = remember(activity) { AndroidShareResult() }
    val key = rememberSaveable { "parlor_share_${UUID.randomUUID()}" }
    val launcherHolder = remember(registryOwner) { arrayOfNulls<ActivityResultLauncher<Intent>>(1) }
    DisposableEffect(registryOwner, key) {
        val launcher = registryOwner.activityResultRegistry.register(
            key,
            ActivityResultContracts.StartActivityForResult(),
        ) {
            pending.completeCurrent(ShareResult.Finished)
        }
        launcherHolder[0] = launcher
        onDispose {
            launcherHolder[0] = null
            launcher.unregister()
            pending.cancelPending()
        }
    }
    return remember(activity, registryOwner, pending) {
        PlatformShareBridge { payload, title ->
            val launcher = launcherHolder[0]
            val resumed = activity !is LifecycleOwner || activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (launcher == null || activity.isFinishing || activity.isDestroyed || !resumed) {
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

internal class AndroidShareResult {
    private var activeCompletion: CompletableDeferred<ShareResult>? = null

    fun completeCurrent(result: ShareResult) {
        activeCompletion?.complete(result)
    }

    fun cancelPending() {
        val current = activeCompletion
        activeCompletion = null
        current?.complete(ShareResult.Unavailable)
    }

    @Suppress("RedundantSuspendModifier") // CompletableDeferred.await is a real suspension point; KMP Detekt false-positive.
    suspend fun launch(openChooser: () -> Unit): ShareResult {
        val result = CompletableDeferred<ShareResult>()
        val superseded = activeCompletion
        activeCompletion = result
        superseded?.complete(ShareResult.Unavailable)
        return try {
            if (tryOpen(openChooser)) {
                result.await()
            } else {
                ShareResult.Unavailable
            }
        } finally {
            if (activeCompletion === result) {
                activeCompletion = null
            }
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
