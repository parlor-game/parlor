package com.parlor.games.lastlight.ui.flow.passandplay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.AdaptiveCardGrid
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorNumberSegments
import com.parlor.designsystem.components.ParlorPrivacyCover
import com.parlor.designsystem.components.ParlorSettingSection
import com.parlor.designsystem.components.StickyActionLayout
import com.parlor.designsystem.components.bringIntoViewOnFocus
import com.parlor.designsystem.components.parlorImePadding
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.lastlight.domain.rules.LastLightRules
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.game_hand_hidden
import com.parlor.games.lastlight.resources.local_action_rejected
import com.parlor.games.lastlight.resources.local_back
import com.parlor.games.lastlight.resources.local_handoff_body
import com.parlor.games.lastlight.resources.local_handoff_continue
import com.parlor.games.lastlight.resources.local_handoff_title
import com.parlor.games.lastlight.resources.local_player_label
import com.parlor.games.lastlight.resources.local_seats
import com.parlor.games.lastlight.resources.local_setup_body
import com.parlor.games.lastlight.resources.local_setup_duplicate
import com.parlor.games.lastlight.resources.local_setup_eyebrow
import com.parlor.games.lastlight.resources.local_setup_start
import com.parlor.games.lastlight.resources.local_setup_title
import org.jetbrains.compose.resources.StringResource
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
    val normalized = names.map(DisplayNamePolicy::normalizeDisplayName)
    val duplicate = normalized.filter(String::isNotBlank).let { it.size != it.toSet().size }
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val minPlayers = LastLightRules.MIN_PLAYERS
    val maxPlayers = LastLightRules.MAX_PLAYERS
    LocalPage(modifier, actions = {
        val ready = actionsEnabled && names.size in minPlayers..maxPlayers &&
            DisplayNamePolicy.areValidDistinctDisplayNames(normalized)
        AdaptiveCardGrid(listOf(Res.string.local_back, Res.string.local_setup_start)) { action ->
            if (action == Res.string.local_back) LocalButton(action, onBack, actionsEnabled, secondary = true)
            else LocalButton(action, onStart, ready)
        }
    }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!largeText) CatalogArtworkBadge(artwork = ParlorArtwork.Cards, modifier = Modifier.size(64.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EyebrowLabel(stringResource(Res.string.local_setup_eyebrow))
                LocalHeading(stringResource(Res.string.local_setup_title))
            }
        }
        ParlorSettingSection(stringResource(Res.string.local_seats)) {
            ParlorNumberSegments(
                options = (minPlayers..maxPlayers).map { it.toString() },
                selectedIndex = names.size - minPlayers,
                enabled = actionsEnabled,
                onSelect = { index ->
                    onNamesChanged(List(index + minPlayers) { names.getOrNull(it).orEmpty() })
                },
            )
        }
        Text(
            text = stringResource(Res.string.local_setup_body),
            style = ParlorTheme.typography.bodyMedium,
            color = ParlorTheme.colors.textSecondary,
            modifier = Modifier.fillMaxWidth(),
        )
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (largeText || maxWidth < 276.dp) 1 else 2
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.indices.chunked(columns).forEach { seats ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            seats.forEach { index ->
                                Box(Modifier.weight(1f)) {
                                    PlayerNameField(
                                        index = index,
                                        value = names[index],
                                        isLast = index == names.lastIndex,
                                        enabled = actionsEnabled,
                                        onValueChange = { next ->
                                            onNamesChanged(names.toMutableList().also { it[index] = next })
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (duplicate) {
                Text(
                    stringResource(Res.string.local_setup_duplicate),
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.semanticDanger,
                )
            }
        }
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
    val colors = ParlorTheme.colors
    OutlinedTextField(
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceInset,
            unfocusedContainerColor = colors.surfaceInset,
            unfocusedBorderColor = colors.borderSubtle,
            focusedBorderColor = colors.accentEmber,
        ),
        leadingIcon = {
            Box(
                Modifier.size(28.dp).background(colors.surfaceHigher, CircleShape).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Text((index + 1).toString(), style = ParlorTheme.typography.labelMedium, color = colors.accentEmber)
            }
        },
        value = value,
        onValueChange = { onValueChange(DisplayNamePolicy.sanitizeDisplayNameInput(it)) },
        label = { Text(stringResource(Res.string.local_player_label, index + 1)) },
        enabled = enabled,
        singleLine = true,
        textStyle = ParlorTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = if (isLast) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Next) },
            onDone = {
                focusManager.clearFocus()
                keyboardController?.hide()
            },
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
    val isolatedName = playerName.asBidiArgument()
    val title = stringResource(Res.string.local_handoff_title, isolatedName)
    ParlorPrivacyCover(
        label = stringResource(Res.string.game_hand_hidden),
        artwork = ParlorArtwork.Cards,
        scrollModifier = Modifier.verticalScroll(rememberScrollState()),
        title = title,
        subtitle = stringResource(Res.string.local_handoff_body),
        revealLabel = stringResource(Res.string.local_handoff_continue, isolatedName),
        onReveal = onTakeDevice,
        enabled = enabled,
        error = if (rejected) stringResource(Res.string.local_action_rejected) else null,
        modifier = Modifier.semantics { paneTitle = title },
    )
}

@Composable
private fun LocalPage(modifier: Modifier, actions: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    HeroBackdrop(modifier.fillMaxSize().parlorImePadding()) {
        StickyActionLayout(
            actions = actions,
            content = {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .parlorSafeContentPadding(horizontal = 20.dp, top = 20.dp, bottom = ParlorTheme.spacing.m),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
            },
        )
    }
}

@Composable
private fun LocalHeading(text: String) {
    Text(
        text,
        style = ParlorTheme.typography.headingLarge,
        color = ParlorTheme.colors.textPrimary,
        textAlign = TextAlign.Start,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun LocalButton(
    resource: StringResource,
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
