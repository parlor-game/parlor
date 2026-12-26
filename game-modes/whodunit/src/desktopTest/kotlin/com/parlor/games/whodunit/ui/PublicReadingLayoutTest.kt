package com.parlor.games.whodunit.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.ui.screens.setup.PublicIntroScreen
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PublicReadingLayoutTest {
    @Test
    fun long_reading_keeps_the_action_visible_before_and_after_scrolling() {
        verifyReading(AppLanguage.English, "The letter", "The door was open.", "Continue")
        verifyReading(AppLanguage.Arabic, "الرسالة", "كان الباب مفتوحًا.", "متابعة")
    }

    private fun verifyReading(language: AppLanguage, title: String, clue: String, action: String) = runComposeUiTest {
        var advances = 0
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                ProvideAppLanguage(language) {
                    ParlorTheme(reducedMotion = true) {
                        PublicIntroScreen(
                            title = title,
                            intro = "$title ".repeat(80),
                            bedrockClues = listOf(clue),
                            onContinue = { advances++ },
                            modifier = Modifier.size(320.dp, 568.dp),
                        )
                    }
                }
            }
        }
        onNodeWithText(action).assertIsDisplayed()
        onNodeWithText(clue, substring = true).performScrollTo().assertIsDisplayed()
        onNodeWithText(action).assertIsDisplayed().performClick()
        runOnIdle { assertEquals(1, advances) }
    }
}
