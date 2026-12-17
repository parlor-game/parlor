package com.parlor.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.theme.ParlorTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DismissKeyboardOnTapTest {
    @Test
    fun tapping_background_clears_focus_and_hides_keyboard_without_swallowing_buttons() = runComposeUiTest {
        var focused by mutableStateOf(false)
        var hideCount = 0
        var buttonClicks = 0
        val controller = object : SoftwareKeyboardController {
            override fun show() = Unit
            override fun hide() {
                hideCount++
            }
        }

        setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides controller) {
                ParlorTheme(reducedMotion = true) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .dismissKeyboardOnTap(),
                    ) {
                        ParlorTextField(
                            value = "Layla",
                            onValueChange = {},
                            label = "Name",
                            modifier = Modifier
                                .testTag("input")
                                .onFocusChanged { focused = it.isFocused },
                        )
                        Spacer(Modifier.height(16.dp))
                        ParlorButton(
                            label = "Save",
                            contentDescription = "Save",
                            onClick = { buttonClicks++ },
                            modifier = Modifier.testTag("action"),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("background"),
                        )
                    }
                }
            }
        }

        onNodeWithTag("input").performClick()
        waitForIdle()
        assertTrue(focused, "Clicking the text field should grant focus")

        onNodeWithTag("action").performClick()
        waitForIdle()
        assertEquals(1, buttonClicks, "Dismiss modifier must never swallow button clicks")

        onNodeWithTag("background").performClick()
        waitForIdle()
        assertFalse(focused, "Tapping empty background must clear text-field focus")
        assertTrue(hideCount > 0, "Tapping empty background must hide the soft keyboard")
    }
}
