package com.parlor.games.whodunit.ui.screens.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.designsystem.backdrop.HeroBackdrop
import com.parlor.designsystem.components.EyebrowLabel
import com.parlor.designsystem.components.ParlorButton
import com.parlor.designsystem.components.ParlorButtonVariant
import com.parlor.designsystem.components.bringIntoViewOnFocus
import com.parlor.designsystem.components.parlorImePadding
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.setup_back
import com.parlor.games.whodunit.resources.setup_back_description
import com.parlor.games.whodunit.resources.setup_player_entry_confirm
import com.parlor.games.whodunit.resources.setup_player_entry_confirm_description
import com.parlor.games.whodunit.resources.setup_player_entry_duplicate_error
import com.parlor.games.whodunit.resources.setup_player_entry_eyebrow
import com.parlor.games.whodunit.resources.setup_player_entry_field_format
import com.parlor.games.whodunit.resources.setup_player_entry_headline
import org.jetbrains.compose.resources.stringResource

@Composable
fun PlayerEntryScreen(
    playerCount: Int,
    onConfirm: (List<String>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val names = rememberSaveable(
        playerCount,
        saver = listSaver(
            save = { it.toList() },
            restore = { restored ->
                mutableStateListOf<String>().apply {
                    addAll(restored.take(playerCount))
                    while (size < playerCount) add("")
                }
            },
        ),
    ) {
        mutableStateListOf<String>().apply { repeat(playerCount) { add("") } }
    }
    val validation by remember(names) {
        derivedStateOf {
            val normalized = names.map(DisplayNamePolicy::normalizeDisplayName)
            when {
                normalized.any { !DisplayNamePolicy.isValidDisplayName(it) } -> PlayerEntryValidation.Incomplete
                !DisplayNamePolicy.areValidDistinctDisplayNames(normalized) -> PlayerEntryValidation.Duplicate
                else -> PlayerEntryValidation.Valid
            }
        }
    }
    val colors = ParlorTheme.colors
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = colors.surfaceElevated,
        unfocusedContainerColor = colors.surfaceElevated,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        cursorColor = colors.accentEmber,
        focusedIndicatorColor = colors.accentEmber,
        unfocusedIndicatorColor = colors.borderElevated,
        focusedLabelColor = colors.accentEmber,
        unfocusedLabelColor = colors.textSecondary,
    )
    val onNameChanged = remember(names) {
        { index: Int, input: String ->
            names[index] = DisplayNamePolicy.sanitizeDisplayNameInput(input)
        }
    }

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
            EyebrowLabel(
                text = stringResource(Res.string.setup_player_entry_eyebrow),
                accent = false,
            )
            Text(
                text = stringResource(Res.string.setup_player_entry_headline),
                style = ParlorTheme.typography.displayMedium,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )

            for (index in 0 until playerCount) {
                NameField(
                    index = index,
                    valueProvider = { names[index] },
                    onNameChanged = onNameChanged,
                    isLast = index == playerCount - 1,
                    fieldColors = fieldColors,
                )
            }

            if (validation == PlayerEntryValidation.Duplicate) {
                Text(
                    text = stringResource(Res.string.setup_player_entry_duplicate_error),
                    style = ParlorTheme.typography.bodyMedium,
                    color = colors.semanticDanger,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            ParlorButton(
                label = stringResource(Res.string.setup_player_entry_confirm),
                contentDescription = stringResource(Res.string.setup_player_entry_confirm_description),
                onClick = {
                    val normalized = names.map(DisplayNamePolicy::normalizeDisplayName)
                    if (DisplayNamePolicy.areValidDistinctDisplayNames(normalized)) {
                        onConfirm(normalized)
                    }
                },
                enabled = validation == PlayerEntryValidation.Valid,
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
    valueProvider: () -> String,
    onNameChanged: (Int, String) -> Unit,
    isLast: Boolean,
    fieldColors: TextFieldColors,
) {
    val label = stringResource(Res.string.setup_player_entry_field_format, index + 1)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val onValueChange = remember(index, onNameChanged) {
        { input: String -> onNameChanged(index, input) }
    }
    val keyboardActions = remember(focusManager, keyboardController) {
        KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Next) },
            onDone = {
                focusManager.clearFocus()
                keyboardController?.hide()
            },
        )
    }
    OutlinedTextField(
        value = valueProvider(),
        onValueChange = onValueChange,
        shape = NAME_FIELD_SHAPE,
        label = { Text(label, style = ParlorTheme.typography.labelMedium) },
        singleLine = true,
        textStyle = ParlorTheme.typography.bodyLarge,
        keyboardOptions = if (isLast) DONE_KEYBOARD_OPTIONS else NEXT_KEYBOARD_OPTIONS,
        keyboardActions = keyboardActions,
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
    )
}

private enum class PlayerEntryValidation { Valid, Incomplete, Duplicate }

private val NAME_FIELD_SHAPE = RoundedCornerShape(16.dp)
private val NEXT_KEYBOARD_OPTIONS = KeyboardOptions(imeAction = ImeAction.Next)
private val DONE_KEYBOARD_OPTIONS = KeyboardOptions(imeAction = ImeAction.Done)
