package com.parlor.app.shell.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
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
import com.parlor.designsystem.theme.ParlorTheme
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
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
            ResumeDeletionConfirmButton(
                label = confirmLabel,
                enabled = !state.busy,
                onClick = onConfirm,
            )
        },
        materialDismissButton = {
            ResumeDeletionCancelButton(
                label = cancelLabel,
                enabled = !state.busy,
                onClick = onCancel,
            )
        },
    )
}

@Composable
private fun ResumeDeletionConfirmButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(ParlorTheme.radii.subtle),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.semanticDanger,
            contentColor = colors.textOnAccent,
            disabledContainerColor = colors.surfaceHigher,
            disabledContentColor = colors.textSecondary,
        ),
        contentPadding = PaddingValues(horizontal = spacing.m, vertical = spacing.s),
        modifier = Modifier
            .heightIn(min = spacing.xxl)
            .testTag("resume-delete-confirm")
            .semantics { contentDescription = label },
    ) {
        Text(text = label, style = ParlorTheme.typography.labelLarge)
    }
}

@Composable
private fun ResumeDeletionCancelButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val spacing = ParlorTheme.spacing
    TextButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(ParlorTheme.radii.subtle),
        colors = ButtonDefaults.textButtonColors(
            contentColor = colors.textSecondary,
            disabledContentColor = colors.textTertiary,
        ),
        contentPadding = PaddingValues(horizontal = spacing.rowGap, vertical = spacing.s),
        modifier = Modifier
            .heightIn(min = spacing.xxl)
            .testTag("resume-delete-cancel")
            .semantics { contentDescription = label },
    ) {
        Text(text = label, style = ParlorTheme.typography.labelLarge)
    }
}
