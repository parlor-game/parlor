package com.parlor.designsystem.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

@Composable
internal actual fun rememberInvitationSharer(): (String) -> Unit {
    // ProvideAppLanguage wraps LocalContext in a resource-only configuration context,
    // so resolve the host Activity from the attached Compose view when available.
    val viewContext = LocalView.current.context
    val fallbackContext = LocalContext.current
    return remember(viewContext, fallbackContext) {
        { invite -> shareInvitation(viewContext, fallbackContext, invite) }
    }
}

private fun shareInvitation(
    viewContext: Context,
    fallbackContext: Context,
    invite: String,
) {
    val activity = viewContext.findActivity() ?: fallbackContext.findActivity()
    if (activity != null && (activity.isFinishing || activity.isDestroyed)) return
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, invite)
    val chooser = Intent.createChooser(send, null)
    val targetContext = if (activity != null) {
        activity
    } else {
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fallbackContext
    }
    tryStartActivity(targetContext, chooser)
}

private fun tryStartActivity(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
} catch (_: IllegalStateException) {
    false
}

private tailrec fun Context.findActivity(): Activity? {
    if (this is Activity) return this
    val base = (this as? ContextWrapper)?.baseContext
    return if (base == null || base === this) null else base.findActivity()
}
