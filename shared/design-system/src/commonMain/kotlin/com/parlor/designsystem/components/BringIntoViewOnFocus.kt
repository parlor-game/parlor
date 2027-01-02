package com.parlor.designsystem.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch

/**
 * Scrolls the host composable into the viewport whenever it gains focus or the
 * soft keyboard rises while focused — the missing iOS-native behavior where
 * tapping a text field below the keyboard auto-scrolls it into view. Without
 * this, a text field at the bottom of a scrollable column stays hidden behind
 * the keyboard after the user taps it.
 *
 * Apply on any text field that may live below the fold:
 * ```
 * OutlinedTextField(modifier = Modifier.bringIntoViewOnFocus(), ...)
 * ```
 */
@Composable
fun Modifier.bringIntoViewOnFocus(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, imeBottom) {
        if (focused && imeBottom > 0) {
            requester.bringIntoView()
        }
    }
    this
        .bringIntoViewRequester(requester)
        .onFocusEvent { state ->
            focused = state.isFocused
            if (state.isFocused) {
                scope.launch { requester.bringIntoView() }
            }
        }
}
