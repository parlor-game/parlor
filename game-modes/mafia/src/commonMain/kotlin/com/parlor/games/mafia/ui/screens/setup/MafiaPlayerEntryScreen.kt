package com.parlor.games.mafia.ui.screens.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.CatalogArtworkBadge
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.ParlorCard
import com.parlor.designsystem.components.bringIntoViewOnFocus
import com.parlor.designsystem.components.parlorImePadding
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.player_entry_continue
import com.parlor.games.mafia.resources.player_entry_continue_description
import com.parlor.games.mafia.resources.player_entry_field_format
import com.parlor.games.mafia.resources.player_entry_headline
import com.parlor.games.mafia.resources.setup_eyebrow
import com.parlor.games.mafia.resources.setup_back
import com.parlor.games.mafia.resources.setup_back_description
import com.parlor.core.text.DisplayNamePolicy
import org.jetbrains.compose.resources.stringResource

@Composable
fun MafiaPlayerEntryScreen(
    playerCount: Int,
    onConfirm: (List<String>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val names = remember(playerCount) {
        mutableStateListOf<String>().apply { repeat(playerCount) { add("") } }
    }
    val normalizedNames = names.map(DisplayNamePolicy::normalizeDisplayName)
    val largeText = LocalDensity.current.fontScale >= 1.3f

    HeroBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .parlorImePadding()
                .verticalScroll(rememberScrollState())
                .parlorSafeContentPadding(ParlorTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!largeText) {
                CatalogArtworkBadge(artwork = ParlorArtwork.Moon, modifier = Modifier.size(56.dp))
            }
            EyebrowLabel(text = stringResource(Res.string.setup_eyebrow), accent = false)
            Text(
                text = stringResource(Res.string.player_entry_headline),
                style = ParlorTheme.typography.displayMedium,
                color = ParlorTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )

            ParlorCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
                ) {
                    names.forEachIndexed { index, current ->
                        NameField(
                            index = index,
                            value = current,
                            onValueChange = { names[index] = it },
                            isLast = index == names.lastIndex,
                        )
                    }
                }
            }

            ParlorButton(
                label = stringResource(Res.string.player_entry_continue),
                contentDescription = stringResource(Res.string.player_entry_continue_description),
                onClick = { onConfirm(normalizedNames) },
                enabled = DisplayNamePolicy.areValidDistinctDisplayNames(normalizedNames),
                modifier = Modifier.fillMaxWidth(),
            )
            ParlorButton(
                label = stringResource(Res.string.setup_back),
                contentDescription = stringResource(Res.string.setup_back_description),
                onClick = onBack,
                variant = ParlorButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NameField(
    index: Int,
    value: String,
    onValueChange: (String) -> Unit,
    isLast: Boolean,
) {
    val label = stringResource(Res.string.player_entry_field_format, index + 1)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            onValueChange(DisplayNamePolicy.sanitizeDisplayNameInput(input))
        },
        shape = RoundedCornerShape(16.dp),
        label = { Text(label, style = ParlorTheme.typography.labelMedium) },
        singleLine = true,
        textStyle = ParlorTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(
            imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Next) },
            onDone = {
                focusManager.clearFocus()
                keyboardController?.hide()
            },
        ),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = ParlorTheme.colors.surfaceElevated,
            unfocusedContainerColor = ParlorTheme.colors.surfaceElevated,
            focusedTextColor = ParlorTheme.colors.textPrimary,
            unfocusedTextColor = ParlorTheme.colors.textPrimary,
            cursorColor = ParlorTheme.colors.accentEmber,
            focusedIndicatorColor = ParlorTheme.colors.accentEmber,
            unfocusedIndicatorColor = ParlorTheme.colors.borderElevated,
            focusedLabelColor = ParlorTheme.colors.accentEmber,
            unfocusedLabelColor = ParlorTheme.colors.textSecondary,
        ),
        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
    )
}
