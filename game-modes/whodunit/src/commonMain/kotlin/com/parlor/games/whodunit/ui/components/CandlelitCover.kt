package com.parlor.games.whodunit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.parlor.designsystem.components.ParlorPrivacyCover
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ForceDarkStatusBar
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.private_screen_label
import com.parlor.games.whodunit.resources.setup_intro_continue
import org.jetbrains.compose.resources.stringResource

/**
 * Pass-the-phone cover screen. Pure-black body in both light and dark
 * modes so the previous player's dossier is fully occluded before the
 * next player takes the device. A tap dismisses.
 */
@Composable
fun CandlelitCover(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
) {
    ParlorPrivacyCover(
        artwork = ParlorArtwork.CaseFile,
        scrollModifier = Modifier.verticalScroll(rememberScrollState()),
        label = stringResource(Res.string.private_screen_label),
        title = title,
        subtitle = subtitle,
        revealLabel = stringResource(Res.string.setup_intro_continue),
        onReveal = onDismiss,
        modifier = modifier,
        footer = footer,
    )
}

/** Black hide screen — minimal text, single tap to advance. */
@Composable
fun HideScreen(
    line: String,
    onTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
) {
    ForceDarkStatusBar()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ParlorTheme.colors.coverScreen)
            .parlorSafeContentPadding(ParlorTheme.spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(
                    if (onTap != null) {
                        Modifier.clickable(role = Role.Button, onClick = onTap)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = line,
                    style = ParlorTheme.typography.bodyLarge,
                    color = ParlorTheme.colors.coverScreenTextTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (footer != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = ParlorTheme.spacing.l),
                contentAlignment = Alignment.Center,
            ) {
                footer()
            }
        }
    }
}
