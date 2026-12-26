package com.parlor.designsystem.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.text
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ForceDarkStatusBar
import com.parlor.designsystem.theme.LocalDarkStatusBarController
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import parlor.shared.design_system.generated.resources.Res
import parlor.shared.design_system.generated.resources.session_exit_affordance
import parlor.shared.design_system.generated.resources.session_exit_affordance_description
import parlor.shared.design_system.generated.resources.session_exit_host_body
import parlor.shared.design_system.generated.resources.session_exit_host_confirm
import parlor.shared.design_system.generated.resources.session_exit_host_confirm_description
import parlor.shared.design_system.generated.resources.session_exit_host_title
import parlor.shared.design_system.generated.resources.session_exit_local_body
import parlor.shared.design_system.generated.resources.session_exit_local_confirm
import parlor.shared.design_system.generated.resources.session_exit_local_confirm_description
import parlor.shared.design_system.generated.resources.session_exit_local_title
import parlor.shared.design_system.generated.resources.session_exit_peer_body
import parlor.shared.design_system.generated.resources.session_exit_peer_confirm
import parlor.shared.design_system.generated.resources.session_exit_peer_confirm_description
import parlor.shared.design_system.generated.resources.session_exit_peer_title
import parlor.shared.design_system.generated.resources.session_exit_stay
import parlor.shared.design_system.generated.resources.session_exit_stay_description

enum class SessionExitKind { Local, Host, Peer }

enum class SessionExitBackAction { ExitImmediately, Confirm }

/**
 * Pure shell policy used by every game. Local sessions only call this once a
 * controller exists, so Back must preserve the save transaction. Multiplayer
 * setup can exit immediately; after start, destructive membership/room
 * cleanup requires an explicit confirmation.
 */
fun sessionExitBackAction(
    kind: SessionExitKind,
    gameHasStarted: Boolean,
): SessionExitBackAction = when {
    kind == SessionExitKind.Local -> SessionExitBackAction.Confirm
    gameHasStarted -> SessionExitBackAction.Confirm
    else -> SessionExitBackAction.ExitImmediately
}

/** Visible, 52dp-minimum escape route for game surfaces with no native Back. */
@Composable
fun SessionExitAffordance(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ParlorButtonVariant = ParlorButtonVariant.Secondary,
) {
    ParlorButton(
        label = stringResource(Res.string.session_exit_affordance),
        contentDescription = stringResource(Res.string.session_exit_affordance_description),
        onClick = onClick,
        modifier = modifier,
        variant = variant,
    )
}

/**
 * Draws the session exit action over an edge-to-edge surface while reserving
 * its measured height in every descendant [parlorSafeContentPadding] call.
 * This keeps backgrounds full-screen without allowing scrollable content to
 * begin underneath the floating action, including at large font scales.
 */
@Composable
fun SessionExitOverlay(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable () -> Unit,
) {
    val edgeSpacing = ParlorTheme.spacing.m
    val density = LocalDensity.current
    var measuredHeightPx by remember { mutableIntStateOf(0) }
    val measuredHeight = with(density) { measuredHeightPx.toDp() }
    val contentTop = sessionExitContentTop(
        edgeSpacing = edgeSpacing,
        affordanceHeight = maxOf(measuredHeight, ParlorButtonMinimumHeight),
    )

    Box(modifier = modifier.fillMaxSize()) {
        if (visible) {
            ProvideParlorSafeContentMinimumTop(contentTop, content)
        } else {
            content()
        }
        if (visible) {
            val darkSurface = LocalDarkStatusBarController.current?.isForcedDark == true
            val colors = ParlorTheme.colors
            val barBg = if (darkSurface) {
                colors.coverScreen
            } else {
                colors.surfaceCanvas.copy(alpha = SESSION_EXIT_BAR_ALPHA)
            }
            val barDivider = if (darkSurface) {
                colors.coverScreenTextTertiary.copy(alpha = DARK_BAR_DIVIDER_ALPHA)
            } else {
                colors.borderSubtle
            }
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(barBg)
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = edgeSpacing, vertical = ParlorTheme.spacing.s),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val measure = Modifier.onSizeChanged { measuredHeightPx = it.height }
                    if (title == null) {
                        if (darkSurface) {
                            DarkSessionLeaveButton(onClick = onClick, modifier = measure)
                        } else {
                            SessionExitAffordance(onClick = onClick, modifier = measure)
                        }
                    } else {
                        Row(
                            measure.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val leave = AnnotatedString(stringResource(Res.string.session_exit_affordance))
                            val desc = stringResource(Res.string.session_exit_affordance_description)
                            if (darkSurface) {
                                DarkSessionBackButton(
                                    onClick = onClick,
                                    contentDescription = desc,
                                    leaveText = leave,
                                )
                            } else {
                                ParlorIconButton(
                                    icon = ParlorIcons.Back,
                                    contentDescription = desc,
                                    onClick = onClick,
                                    modifier = Modifier.semantics { text = leave },
                                )
                            }
                            Text(
                                title,
                                Modifier.weight(1f),
                                color = if (darkSurface) colors.coverScreenTextPrimary else colors.textPrimary,
                                style = ParlorTheme.typography.headingMedium,
                            )
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(barDivider))
            }
        }
    }
}

@Composable
private fun DarkSessionBackButton(
    onClick: () -> Unit,
    contentDescription: String,
    leaveText: AnnotatedString,
) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(ParlorTheme.radii.pill)
    Box(
        modifier = Modifier
            .size(ParlorTheme.spacing.xxl)
            .clip(shape)
            .background(colors.coverScreenTextPrimary.copy(alpha = DARK_BUTTON_FILL_ALPHA))
            .border(
                ParlorTheme.borders.hairline,
                colors.coverScreenTextTertiary.copy(alpha = DARK_BUTTON_BORDER_ALPHA),
                shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                this.text = leaveText
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ParlorIcons.Back,
            contentDescription = null,
            tint = colors.coverScreenTextPrimary,
            modifier = Modifier.size(ParlorTheme.iconSize.l),
        )
    }
}

@Composable
private fun DarkSessionLeaveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(DarkLeaveButtonCornerRadius)
    val label = stringResource(Res.string.session_exit_affordance)
    val description = stringResource(Res.string.session_exit_affordance_description)
    Box(
        modifier = modifier
            .heightIn(min = ParlorButtonMinimumHeight)
            .clip(shape)
            .background(colors.coverScreenTextPrimary.copy(alpha = DARK_BUTTON_FILL_ALPHA))
            .border(
                ParlorTheme.borders.hairline,
                colors.coverScreenTextTertiary.copy(alpha = DARK_BUTTON_BORDER_ALPHA),
                shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = description }
            .padding(horizontal = ParlorTheme.spacing.xl, vertical = ParlorTheme.spacing.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ParlorTheme.typography.labelLarge,
            color = colors.coverScreenTextPrimary,
            textAlign = TextAlign.Center,
        )
    }
}

internal fun sessionExitContentTop(
    edgeSpacing: Dp,
    affordanceHeight: Dp,
): Dp = edgeSpacing + affordanceHeight + edgeSpacing

private const val SESSION_EXIT_BAR_ALPHA = 0.96f
private const val DARK_BAR_DIVIDER_ALPHA = 0.25f
private const val DARK_BUTTON_FILL_ALPHA = 0.14f
private const val DARK_BUTTON_BORDER_ALPHA = 0.35f
private val DarkLeaveButtonCornerRadius = 14.dp

/**
 * Opaque session-exit confirmation. Callers render this *instead of* the game
 * surface so private role/action semantics and pixels are not left exposed
 * behind a modal. The caller owns the save/revoke/terminate transaction.
 */
@Composable
fun SessionExitConfirmation(
    kind: SessionExitKind,
    onStay: () -> Unit,
    onExit: () -> Unit,
    exitInFlight: Boolean,
    destructive: Boolean,
    modifier: Modifier = Modifier,
) {
    ForceDarkStatusBar()
    val copy = kind.resources()
    val title = stringResource(copy.title)
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ParlorTheme.colors.coverScreen)
            .semantics { paneTitle = title }
            .verticalScroll(rememberScrollState())
            .parlorSafeContentPadding(ParlorTheme.spacing.xl),
        verticalArrangement = Arrangement.spacedBy(
            ParlorTheme.spacing.l,
            Alignment.CenterVertically,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = ParlorTheme.typography.displayMedium,
            color = ParlorTheme.colors.coverScreenTextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        Text(
            text = stringResource(copy.body),
            style = ParlorTheme.typography.bodyLarge,
            color = ParlorTheme.colors.coverScreenTextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        ParlorButton(
            label = stringResource(Res.string.session_exit_stay),
            contentDescription = stringResource(Res.string.session_exit_stay_description),
            onClick = onStay,
            enabled = !exitInFlight,
            modifier = Modifier.fillMaxWidth(),
            variant = ParlorButtonVariant.CoverSecondary,
        )
        ParlorButton(
            label = stringResource(copy.confirm),
            contentDescription = stringResource(copy.confirmDescription),
            onClick = onExit,
            enabled = !exitInFlight,
            loading = exitInFlight,
            modifier = Modifier.fillMaxWidth(),
            variant = if (destructive) {
                ParlorButtonVariant.Destructive
            } else {
                ParlorButtonVariant.Primary
            },
        )
    }
}

private data class SessionExitResources(
    val title: StringResource,
    val body: StringResource,
    val confirm: StringResource,
    val confirmDescription: StringResource,
)

/** Game-owned presentation can reuse the same save/revocation warnings as the shared exit screen. */
data class SessionExitCopy(
    val title: String,
    val body: String,
    val confirm: String,
    val confirmDescription: String,
    val stay: String,
    val stayDescription: String,
)

@Composable
fun sessionExitCopy(kind: SessionExitKind): SessionExitCopy {
    val copy = kind.resources()
    return SessionExitCopy(
        title = stringResource(copy.title),
        body = stringResource(copy.body),
        confirm = stringResource(copy.confirm),
        confirmDescription = stringResource(copy.confirmDescription),
        stay = stringResource(Res.string.session_exit_stay),
        stayDescription = stringResource(Res.string.session_exit_stay_description),
    )
}

private fun SessionExitKind.resources(): SessionExitResources = when (this) {
    SessionExitKind.Local -> SessionExitResources(
        title = Res.string.session_exit_local_title,
        body = Res.string.session_exit_local_body,
        confirm = Res.string.session_exit_local_confirm,
        confirmDescription = Res.string.session_exit_local_confirm_description,
    )
    SessionExitKind.Host -> SessionExitResources(
        title = Res.string.session_exit_host_title,
        body = Res.string.session_exit_host_body,
        confirm = Res.string.session_exit_host_confirm,
        confirmDescription = Res.string.session_exit_host_confirm_description,
    )
    SessionExitKind.Peer -> SessionExitResources(
        title = Res.string.session_exit_peer_title,
        body = Res.string.session_exit_peer_body,
        confirm = Res.string.session_exit_peer_confirm,
        confirmDescription = Res.string.session_exit_peer_confirm_description,
    )
}
