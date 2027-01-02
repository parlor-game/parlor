package com.parlor.games.mafia.ui.screens.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.core.text.DisplayNamePolicy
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
import com.parlor.games.mafia.resources.player_entry_error_duplicate
import com.parlor.games.mafia.resources.player_entry_error_required
import com.parlor.games.mafia.resources.player_entry_field_format
import com.parlor.games.mafia.resources.player_entry_headline
import com.parlor.games.mafia.resources.setup_back
import com.parlor.games.mafia.resources.setup_back_description
import com.parlor.games.mafia.resources.setup_eyebrow
import org.jetbrains.compose.resources.stringResource

@Composable
fun MafiaPlayerEntryScreen(
    playerCount: Int,
    onConfirm: (List<String>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nameStates = rememberSaveable(playerCount, saver = NameStatesSaver) {
        List(playerCount) { mutableStateOf("") }
    }
    val duplicateNamesState = remember(nameStates) {
        derivedStateOf { computeDuplicateNames(nameStates) }
    }
    val canContinueState = remember(nameStates) {
        derivedStateOf {
            DisplayNamePolicy.areValidDistinctDisplayNames(
                nameStates.map { DisplayNamePolicy.normalizeDisplayName(it.value) },
            )
        }
    }
    val largeText = LocalDensity.current.fontScale >= COMPACT_FONT_SCALE_LIMIT
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val keyboardActions = remember(focusManager, keyboardController) {
        KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Next) },
            onDone = {
                focusManager.clearFocus()
                keyboardController?.hide()
            },
        )
    }
    val colors = ParlorTheme.colors
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = colors.surfaceElevated,
        unfocusedContainerColor = colors.surfaceElevated,
        errorContainerColor = colors.surfaceElevated,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        errorTextColor = colors.textPrimary,
        cursorColor = colors.accentEmber,
        errorCursorColor = colors.semanticDanger,
        focusedIndicatorColor = colors.accentEmber,
        unfocusedIndicatorColor = colors.borderElevated,
        errorIndicatorColor = colors.semanticDanger,
        focusedLabelColor = colors.accentEmber,
        unfocusedLabelColor = colors.textSecondary,
        errorLabelColor = colors.semanticDanger,
        errorSupportingTextColor = colors.semanticDanger,
    )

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
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )

            ParlorCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
                ) {
                    nameStates.forEachIndexed { index, state ->
                        NameField(
                            playerCount = playerCount,
                            index = index,
                            nameState = state,
                            duplicateNamesState = duplicateNamesState,
                            isLast = index == nameStates.lastIndex,
                            fieldColors = fieldColors,
                            keyboardActions = keyboardActions,
                        )
                    }
                }
            }

            ContinueEntryButton(
                canContinueState = canContinueState,
                onClick = {
                    onConfirm(nameStates.map { DisplayNamePolicy.normalizeDisplayName(it.value) })
                },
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
private fun ContinueEntryButton(
    canContinueState: State<Boolean>,
    onClick: () -> Unit,
) {
    ParlorButton(
        label = stringResource(Res.string.player_entry_continue),
        contentDescription = stringResource(Res.string.player_entry_continue_description),
        onClick = onClick,
        enabled = canContinueState.value,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun NameField(
    playerCount: Int,
    index: Int,
    nameState: MutableState<String>,
    duplicateNamesState: State<Set<String>>,
    isLast: Boolean,
    fieldColors: TextFieldColors,
    keyboardActions: KeyboardActions,
) {
    val label = stringResource(Res.string.player_entry_field_format, index + 1)
    var touched by rememberSaveable(playerCount, index) { mutableStateOf(false) }
    val value = nameState.value
    val normalized = DisplayNamePolicy.normalizeDisplayName(value)
    val isDuplicate = normalized.isNotEmpty() && normalized in duplicateNamesState.value
    val isMissing = touched && !DisplayNamePolicy.isValidDisplayName(normalized)
    val errorMessage = when {
        isDuplicate -> stringResource(Res.string.player_entry_error_duplicate)
        isMissing -> stringResource(Res.string.player_entry_error_required)
        else -> null
    }
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            touched = true
            nameState.value = DisplayNamePolicy.sanitizeDisplayNameInput(input)
        },
        shape = PlayerFieldShape,
        label = { Text(label, style = ParlorTheme.typography.labelMedium) },
        isError = errorMessage != null,
        supportingText = errorMessage?.let { message ->
            {
                Text(
                    text = message,
                    style = ParlorTheme.typography.bodySmall,
                    color = ParlorTheme.colors.semanticDanger,
                )
            }
        },
        singleLine = true,
        textStyle = ParlorTheme.typography.bodyLarge,
        keyboardOptions = if (isLast) DoneKeyboardOptions else NextKeyboardOptions,
        keyboardActions = keyboardActions,
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
    )
}

private fun computeDuplicateNames(nameStates: List<MutableState<String>>): Set<String> {
    val seen = HashSet<String>(nameStates.size)
    return buildSet {
        for (state in nameStates) {
            val normalized = DisplayNamePolicy.normalizeDisplayName(state.value)
            if (normalized.isNotEmpty() && !seen.add(normalized)) {
                add(normalized)
            }
        }
    }
}

private val NameStatesSaver: Saver<List<MutableState<String>>, Any> = listSaver<List<MutableState<String>>, String>(
    save = { states -> states.map { it.value } },
    restore = { saved -> saved.map { mutableStateOf(it) } },
)
private val PlayerFieldShape = RoundedCornerShape(16.dp)
private val NextKeyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
private val DoneKeyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
private const val COMPACT_FONT_SCALE_LIMIT = 1.3f
