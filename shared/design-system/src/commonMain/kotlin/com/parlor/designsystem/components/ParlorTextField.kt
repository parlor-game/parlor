package com.parlor.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme

@Composable
fun ParlorTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    keyboardActions: KeyboardActions = defaultDoneKeyboardActions(),
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    textStyle: TextStyle = ParlorTheme.typography.bodyLarge,
    keyboardType: KeyboardType = KeyboardType.Text,
    autoCorrectEnabled: Boolean? = null,
    placeholder: String? = null,
    errorMessage: String? = null,
) {
    val colors = ParlorTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val target = when {
        errorMessage != null -> colors.semanticDanger
        focused -> colors.accentEmber
        else -> colors.borderSubtle
    }
    val duration = if (ParlorTheme.reducedMotion) 0 else 150
    val edgeState = animateColorAsState(target, tween(duration))
    val widthState = animateDpAsState(if (focused) 1.5.dp else 1.dp, tween(duration))
    val resolvedTextStyle = remember(textStyle, colors.textPrimary) {
        textStyle.copy(color = colors.textPrimary)
    }
    val cursorBrush = remember(colors.accentEmber) { SolidColor(colors.accentEmber) }
    val keyboardOptions = remember(capitalization, imeAction, keyboardType, autoCorrectEnabled) {
        KeyboardOptions(
            capitalization = capitalization,
            imeAction = imeAction,
            keyboardType = keyboardType,
            autoCorrectEnabled = autoCorrectEnabled,
        )
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            interactionSource = interaction,
            singleLine = singleLine,
            textStyle = resolvedTextStyle,
            cursorBrush = cursorBrush,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = modifier.fillMaxWidth().bringIntoViewOnFocus().semantics {
                if (errorMessage != null) error(errorMessage)
            },
            decorationBox = { input ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(label, style = ParlorTheme.typography.labelMedium, color = colors.textSecondary)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(colors.surfaceInset, TextFieldShape)
                            .drawBehind {
                                val strokePx = widthState.value.toPx()
                                val halfStroke = strokePx / 2f
                                val radiusPx = (TextFieldCornerRadius.toPx() - halfStroke).coerceAtLeast(0f)
                                drawRoundRect(
                                    color = edgeState.value,
                                    topLeft = Offset(halfStroke, halfStroke),
                                    size = Size(
                                        width = (size.width - strokePx).coerceAtLeast(0f),
                                        height = (size.height - strokePx).coerceAtLeast(0f),
                                    ),
                                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                                    style = Stroke(width = strokePx),
                                )
                            }
                            .padding(16.dp),
                    ) {
                        if (placeholder != null && value.isEmpty()) {
                            Text(placeholder, style = textStyle, color = colors.textTertiary)
                        }
                        input()
                    }
                }
            },
        )
        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = ParlorTheme.typography.bodySmall,
                color = colors.semanticDanger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private val TextFieldCornerRadius = 14.dp
private val TextFieldShape = RoundedCornerShape(TextFieldCornerRadius)

@Composable
private fun defaultDoneKeyboardActions(): KeyboardActions {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    return remember(focusManager, keyboardController) {
        KeyboardActions(
            onDone = {
                focusManager.clearFocus()
                keyboardController?.hide()
            },
        )
    }
}
