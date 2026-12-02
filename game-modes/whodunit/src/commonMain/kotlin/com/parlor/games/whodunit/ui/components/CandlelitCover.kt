package com.parlor.games.whodunit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.ContextRibbon
import com.parlor.designsystem.components.ParlorContextTone
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.TabletopStock
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.private_do_not_pass
import com.parlor.games.whodunit.resources.private_screen_label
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
) {
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(ParlorTheme.radii.card)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ParlorTheme.colors.coverScreen)
            .clickable(role = Role.Button, onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.l),
            verticalArrangement = Arrangement.spacedBy(
                ParlorTheme.spacing.xl,
                Alignment.CenterVertically,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .background(colors.coverScreenTextPrimary.copy(alpha = 0.09f), shape)
                    .border(ParlorTheme.borders.hairline, colors.coverScreenTextTertiary.copy(alpha = 0.55f), shape)
                    .padding(ParlorTheme.spacing.l),
                verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(ParlorIcons.Lock, null, Modifier.size(32.dp), TabletopStock.Seal)
                ContextRibbon(
                    label = stringResource(Res.string.private_screen_label),
                    detail = stringResource(Res.string.private_do_not_pass),
                    tone = ParlorContextTone.Private,
                    inverted = true,
                )
                Text(
                    text = title,
                    style = ParlorTheme.typography.headingLarge,
                    color = ParlorTheme.colors.coverScreenTextPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = subtitle,
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.coverScreenTextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Black hide screen — minimal text, single tap to advance. */
@Composable
fun HideScreen(
    line: String,
    onTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ParlorTheme.colors.coverScreen)
            .then(
                if (onTap != null) {
                    Modifier.clickable(role = Role.Button, onClick = onTap)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = line,
            style = ParlorTheme.typography.bodyLarge,
            color = ParlorTheme.colors.coverScreenTextTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(ParlorTheme.spacing.xxl)
                .verticalScroll(rememberScrollState()),
        )
    }
}
