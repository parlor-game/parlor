package com.parlor.games.lastlight.ui.flow.passandplay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.ParlorOptionChipRow
import com.parlor.designsystem.components.ParlorSettingDivider
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.components.PlayerAvatar
import com.parlor.designsystem.components.bringIntoViewOnFocus
import com.parlor.designsystem.components.parlorImePadding
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.game_hand_hidden
import com.parlor.games.lastlight.resources.local_action_rejected
import com.parlor.games.lastlight.resources.local_back
import com.parlor.games.lastlight.resources.local_handoff_body
import com.parlor.games.lastlight.resources.local_handoff_continue
import com.parlor.games.lastlight.resources.local_handoff_title
import com.parlor.games.lastlight.resources.local_loading
import com.parlor.games.lastlight.resources.local_player_label
import com.parlor.games.lastlight.resources.local_recovery_body
import com.parlor.games.lastlight.resources.local_recovery_discard
import com.parlor.games.lastlight.resources.local_recovery_discard_failed
import com.parlor.games.lastlight.resources.local_recovery_retry
import com.parlor.games.lastlight.resources.local_recovery_title
import com.parlor.games.lastlight.resources.local_seats
import com.parlor.games.lastlight.resources.local_setup_body
import com.parlor.games.lastlight.resources.local_setup_duplicate
import com.parlor.games.lastlight.resources.local_setup_eyebrow
import com.parlor.games.lastlight.resources.local_setup_start
import com.parlor.games.lastlight.resources.local_setup_title
import com.parlor.networking.room.RoomInputPolicy
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LastLightLocalSetupScreen(
    names: List<String>,
    onNamesChanged: (List<String>) -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
    actionsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val normalized = names.map(RoomInputPolicy::normalizeDisplayName)
    val duplicate = normalized.filter(String::isNotBlank).let { it.size != it.toSet().size }
    val largeText = LocalDensity.current.fontScale >= 1.3f
    LocalPage(modifier) {
        if (!largeText) {
            CatalogArtworkBadge(artwork = ParlorArtwork.Cards, modifier = Modifier.size(56.dp))
        }
        EyebrowLabel(stringResource(Res.string.local_setup_eyebrow))
        LocalHeading(stringResource(Res.string.local_setup_title))
        ParlorSettingSection(stringResource(Res.string.local_seats)) {
            ParlorOptionChipRow(
                options = (2..6).map { it.toString() },
                selectedIndex = names.size - 2,
                enabled = actionsEnabled,
                onSelect = { index -> onNamesChanged(List(index + 2) { names.getOrNull(it).orEmpty() }) },
            )
            ParlorSettingDivider()
            names.forEachIndexed { index, name ->
                PlayerNameField(
                    index = index,
                    value = name,
                    isLast = index == names.lastIndex,
                    enabled = actionsEnabled,
                    onValueChange = { next -> onNamesChanged(names.toMutableList().also { it[index] = next }) },
                )
            }
            if (duplicate) {
                Text(
                    stringResource(Res.string.local_setup_duplicate),
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.semanticDanger,
                )
            }
        }
        LocalButton(
            Res.string.local_setup_start,
            onStart,
            actionsEnabled && names.size in 2..6 && RoomInputPolicy.areValidDistinctDisplayNames(normalized),
        )
        ParlorCard(Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            Text(stringResource(Res.string.local_setup_body), style = ParlorTheme.typography.bodyMedium,
                color = ParlorTheme.colors.textSecondary)
        }
        LocalButton(Res.string.local_back, onBack, actionsEnabled, secondary = true)
    }
}

@Composable
private fun PlayerNameField(
    index: Int,
    value: String,
    isLast: Boolean,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(RoomInputPolicy.sanitizeDisplayNameInput(it)) },
        label = { Text(stringResource(Res.string.local_player_label, index + 1)) },
        enabled = enabled,
        singleLine = true,
        textStyle = ParlorTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = if (isLast) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Next) },
            onDone = { focusManager.clearFocus(); keyboardController?.hide() },
        ),
        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
    )
}

@Composable
internal fun LastLightHandoffScreen(
    playerName: String,
    enabled: Boolean,
    rejected: Boolean,
    onTakeDevice: () -> Unit,
) {
    val colors = ParlorTheme.colors
    val title = stringResource(Res.string.local_handoff_title, playerName)
    val continueLabel = stringResource(Res.string.local_handoff_continue, playerName)
    val cardShape = RoundedCornerShape(24.dp)
    val largeText = LocalDensity.current.fontScale >= 1.4f
    val lanternGlow = Brush.verticalGradient(
        listOf(colors.accentEmber.copy(alpha = 0.18f), SealedLanternCardSurface, SealedLanternCardSurface),
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.coverScreen)
            .semantics { paneTitle = title },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(lanternGlow)
                    .border(1.5.dp, colors.accentEmber.copy(alpha = 0.55f), cardShape)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accentEmber.copy(alpha = 0.16f))
                            .border(1.dp, colors.accentEmber.copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(ParlorIcons.Lock, null, Modifier.size(14.dp), tint = colors.coverScreenTextPrimary)
                        Text(
                            text = stringResource(Res.string.game_hand_hidden).uppercase(),
                            style = ParlorTheme.typography.labelSmall,
                            color = colors.coverScreenTextPrimary,
                        )
                    }
                    if (!largeText) {
                        CatalogArtworkBadge(artwork = ParlorArtwork.Lantern, modifier = Modifier.size(36.dp))
                    }
                }

                if (!largeText) {
                    PlayerAvatar(
                        name = playerName,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .size(68.dp)
                            .border(1.dp, colors.accentEmber.copy(alpha = 0.35f), CircleShape)
                            .padding(4.dp)
                            .border(2.dp, colors.accentEmber, CircleShape)
                            .clip(CircleShape),
                    )
                }

                Text(
                    text = title,
                    style = ParlorTheme.typography.displayMedium,
                    color = colors.coverScreenTextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(Res.string.local_handoff_body),
                    style = ParlorTheme.typography.bodyMedium,
                    color = colors.coverScreenTextSecondary,
                    textAlign = TextAlign.Center,
                )
                if (rejected) {
                    Text(
                        text = stringResource(Res.string.local_action_rejected),
                        style = ParlorTheme.typography.bodyMedium,
                        color = colors.semanticDanger,
                        textAlign = TextAlign.Center,
                    )
                }
                ParlorButton(
                    label = continueLabel,
                    onClick = onTakeDevice,
                    contentDescription = continueLabel,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    enabled = enabled,
                    illuminated = true,
                )
            }
        }
    }
}

private val SealedLanternCardSurface = Color(0xFF161210)

@Composable
internal fun LastLightRecoveryScreen(
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    onBack: () -> Unit,
    actionsEnabled: Boolean,
    discardFailed: Boolean,
    modifier: Modifier = Modifier,
) {
    LocalPage(modifier) {
        LocalHeading(stringResource(Res.string.local_recovery_title))
        Text(
            stringResource(Res.string.local_recovery_body),
            style = ParlorTheme.typography.bodyLarge,
            color = ParlorTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (discardFailed) {
            Text(
                stringResource(Res.string.local_recovery_discard_failed),
                color = ParlorTheme.colors.semanticDanger,
                textAlign = TextAlign.Center,
            )
        }
        LocalButton(Res.string.local_recovery_retry, onRetry, actionsEnabled)
        LocalButton(Res.string.local_recovery_discard, onDiscard, actionsEnabled, secondary = true)
        LocalButton(Res.string.local_back, onBack, actionsEnabled, secondary = true)
    }
}

@Composable
internal fun LastLightLoadingScreen(modifier: Modifier = Modifier) {
    LocalPage(modifier) { Text(stringResource(Res.string.local_loading), color = ParlorTheme.colors.textSecondary) }
}

@Composable
private fun LocalPage(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    HeroBackdrop(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .parlorImePadding()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
private fun LocalHeading(text: String) {
    Text(
        text,
        style = ParlorTheme.typography.displayMedium,
        color = ParlorTheme.colors.textPrimary,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun LocalButton(
    resource: org.jetbrains.compose.resources.StringResource,
    onClick: () -> Unit,
    enabled: Boolean,
    secondary: Boolean = false,
) {
    val label = stringResource(resource)
    ParlorButton(
        label = label,
        contentDescription = label,
        onClick = onClick,
        enabled = enabled,
        variant = if (secondary) ParlorButtonVariant.Ghost else ParlorButtonVariant.Primary,
        modifier = Modifier.fillMaxWidth(),
    )
}
