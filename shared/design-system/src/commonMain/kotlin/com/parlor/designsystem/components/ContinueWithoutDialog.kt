package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ForceDarkStatusBar
import com.parlor.designsystem.theme.ParlorTheme

/**
 * Confirmation modal for the host's destructive "Continue without
 * [name]" lifecycle action. Individual games decide whether that action drops
 * a setup seat or ends an active hidden-role game; either outcome is costly,
 * so the transition always requires a second explicit tap.
 *
 * Localization: every text comes in pre-formatted. The "%1$s" in the
 * EN/AR strings is interpolated by the caller against the offline
 * player's display name. Button order respects platform convention
 * (Cancel start, Confirm end in LTR; logical start/end placement mirrors in
 * RTL through the ambient layout direction).
 */
@Composable
fun ContinueWithoutDialog(
    title: String,
    body: String,
    cancelLabel: String,
    confirmLabel: String,
    confirmContentDescription: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ForceDarkStatusBar()
    val colors = ParlorTheme.colors
    val elevatedRadius = ParlorTheme.radii.elevated
    val cardShape = remember(elevatedRadius) { RoundedCornerShape(elevatedRadius) }
    val fontScale = LocalDensity.current.fontScale
    val dialogPadding = if (fontScale >= DIALOG_LARGE_TEXT_SCALE) {
        ParlorTheme.spacing.m
    } else {
        ParlorTheme.spacing.l
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.coverScreen)
            .semantics { paneTitle = title },
        contentAlignment = Alignment.Center,
    ) {
        // Consume backdrop pointer events so taps outside the confirmation card
        // cannot pass through to underlying UI while the modal is open.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                                .changes
                                .forEach { change -> change.consume() }
                        }
                    }
                },
        )
        Column(
            modifier = Modifier
                .parlorSafeContentPadding(dialogPadding)
                .fillMaxWidth()
                .clip(cardShape)
                .background(colors.surfaceElevated)
                .verticalScroll(rememberScrollState())
                .padding(dialogPadding),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
        ) {
            Text(
                text = title,
                style = ParlorTheme.typography.displayMedium,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = body,
                style = ParlorTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            ContinueWithoutActions(
                cancelLabel = cancelLabel,
                confirmLabel = confirmLabel,
                confirmContentDescription = confirmContentDescription,
                onCancel = onCancel,
                onConfirm = onConfirm,
                fontScale = fontScale,
            )
        }
    }
}

@Composable
private fun ContinueWithoutActions(
    cancelLabel: String,
    confirmLabel: String,
    confirmContentDescription: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    fontScale: Float,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (shouldStackDialogButtons(maxWidth, fontScale)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.s),
            ) {
                ParlorButton(
                    label = cancelLabel,
                    contentDescription = cancelLabel,
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ParlorButtonVariant.Ghost,
                )
                ParlorButton(
                    label = confirmLabel,
                    contentDescription = confirmContentDescription,
                    onClick = onConfirm,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ParlorButtonVariant.Destructive,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
            ) {
                ParlorButton(
                    label = cancelLabel,
                    contentDescription = cancelLabel,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    variant = ParlorButtonVariant.Ghost,
                )
                ParlorButton(
                    label = confirmLabel,
                    contentDescription = confirmContentDescription,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    variant = ParlorButtonVariant.Destructive,
                )
            }
        }
    }
}

internal fun shouldStackDialogButtons(maxWidth: Dp, fontScale: Float): Boolean {
    val effectiveScale = fontScale.coerceAtLeast(1f)
    return fontScale >= DIALOG_REFLOW_FONT_SCALE ||
        maxWidth / effectiveScale < DialogButtonRowMinWidth
}

private const val DIALOG_LARGE_TEXT_SCALE: Float = 1.5f
private const val DIALOG_REFLOW_FONT_SCALE: Float = 1.3f
private val DialogButtonRowMinWidth: Dp = 340.dp
