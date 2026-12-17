package com.parlor.app.shell.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.DialogProperties
import com.parlor.app.ResumeDeletionState
import com.parlor.app.ResumeDeletionTarget
import com.parlor.app.resources.Res
import com.parlor.app.resources.resume_delete_busy
import com.parlor.app.resources.resume_delete_cancel
import com.parlor.app.resources.resume_delete_confirm
import com.parlor.app.resources.resume_delete_failed
import com.parlor.app.resources.resume_delete_local_body
import com.parlor.app.resources.resume_delete_multiplayer_body
import com.parlor.app.resources.resume_delete_title
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.theme.ParlorTheme
import io.github.apdelrahman1911.nativecmpkit.ui.dialog.AdaptiveAlertDialog
import io.github.apdelrahman1911.nativecmpkit.ui.dialog.uikit.AlertDialogIosActionStyle
import org.jetbrains.compose.resources.stringResource

/** Shared confirmation is scrollable at accessibility font sizes and never exposes private state. */
@Composable
internal fun ResumeDeletionDialog(
    state: ResumeDeletionState,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val request = state.request ?: return
    val titleText = stringResource(Res.string.resume_delete_title)
    val bodyText = stringResource(
        if (request.target is ResumeDeletionTarget.Local) Res.string.resume_delete_local_body
        else Res.string.resume_delete_multiplayer_body,
    )
    val confirmLabel = stringResource(Res.string.resume_delete_confirm)
    val cancelLabel = stringResource(Res.string.resume_delete_cancel)
    val statusText = when {
        state.failed -> stringResource(Res.string.resume_delete_failed)
        state.busy -> stringResource(Res.string.resume_delete_busy)
        else -> null
    }
    val iosMessage = buildString {
        append(request.label)
        append("\n\n")
        append(bodyText)
        if (statusText != null) {
            append("\n\n")
            append(statusText)
        }
    }
    AdaptiveAlertDialog(
        onConfirm = { if (!state.busy) onConfirm() },
        onDismiss = { if (!state.busy) onCancel() },
        confirmText = confirmLabel,
        dismissText = cancelLabel,
        title = titleText,
        text = iosMessage,
        iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
        iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        properties = DialogProperties(
            dismissOnBackPress = !state.busy,
            dismissOnClickOutside = !state.busy,
        ),
        materialTitle = { Text(titleText) },
        materialText = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            ) {
                Text(request.label)
                Text(bodyText)
                if (statusText != null) {
                    Text(
                        text = statusText,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag("resume-delete-status"),
                    )
                }
            }
        },
        materialConfirmButton = {
            ParlorButton(
                label = confirmLabel,
                contentDescription = confirmLabel,
                variant = ParlorButtonVariant.Destructive,
                onClick = onConfirm,
                enabled = !state.busy,
                modifier = Modifier.testTag("resume-delete-confirm"),
            )
        },
        materialDismissButton = {
            ParlorButton(
                label = cancelLabel,
                contentDescription = cancelLabel,
                onClick = onCancel,
                enabled = !state.busy,
                variant = ParlorButtonVariant.Ghost,
                modifier = Modifier.testTag("resume-delete-cancel"),
            )
        },
    )
}
