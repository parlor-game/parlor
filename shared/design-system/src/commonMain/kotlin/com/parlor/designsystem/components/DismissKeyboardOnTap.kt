package com.parlor.designsystem.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration

/**
 * Clears active text-field focus and hides the soft keyboard when the user taps
 * non-interactive background space. Observes [PointerEventPass.Final] without
 * consuming events so child controls, text fields, and scrolling remain intact.
 */
@Composable
fun Modifier.dismissKeyboardOnTap(): Modifier {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    return pointerInput(focusManager, keyboardController, touchSlop) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            val downPosition = down.position
            var cancelled = false
            var tracking = true
            while (tracking) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    tracking = false
                } else if (change.changedToUpIgnoreConsumed()) {
                    if (!cancelled && !change.isConsumed &&
                        (change.position - downPosition).getDistance() <= touchSlop
                    ) {
                        focusManager.clearFocus(force = false)
                        keyboardController?.hide()
                    }
                    tracking = false
                } else if (change.isConsumed || (change.position - downPosition).getDistance() > touchSlop) {
                    cancelled = true
                }
            }
        }
    }
}
