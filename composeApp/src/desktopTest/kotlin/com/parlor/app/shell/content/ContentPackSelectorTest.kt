package com.parlor.app.shell.content

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import com.parlor.app.shell.game.WordImpostorGameShellBinding
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.wordimpostor.WordImpostorDefinition
import com.parlor.games.wordimpostor.content.WordImpostorPacks
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.storage.content.InMemoryContentHistoryStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ContentPackSelectorTest {
    @Test
    fun offlineWordSettingsSelectPacksAndResetExhaustionInEnglishAndArabic() {
        for (language in listOf(AppLanguage.English, AppLanguage.Arabic)) {
            val history = InMemoryContentHistoryStore()
            val pack = checkNotNull(WordImpostorPacks.resolve(WordTopic.Food))
            runTest { pack.available(emptySet()).forEach { history.record(pack, it) } }
            val binding = WordImpostorGameShellBinding(WordImpostorDefinition(), history)
            var caseId by mutableStateOf(binding.defaultCaseId)
            val arabic = language == AppLanguage.Arabic
            val title = if (arabic) "حزم محتوى بلا إنترنت" else "Offline content packs"
            val animals = if (arabic) "حيوانات" else "Animals"
            val food = if (arabic) "أكل" else "Food"
            val reset = if (arabic) "إعادة ضبط سجل التكرار" else "Reset repeat history"
            val exhausted = if (arabic) {
                "استُخدمت جميع العناصر. يبدأ الاختيار التالي دورة جديدة."
            } else {
                "All items used. The next selection starts a new cycle."
            }

            runComposeUiTest {
                setContent {
                    ProvideAppLanguage(language) {
                        ParlorTheme(reducedMotion = true) {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                binding.Settings(caseId, 6, true) { caseId = it }
                            }
                        }
                    }
                }
                onNodeWithText(title).assertIsDisplayed()
                onNodeWithText(exhausted).performScrollTo().assertIsDisplayed()
                onNodeWithContentDescription(reset).performScrollTo().performClick()
                onNodeWithText(exhausted).assertDoesNotExist()
                onNodeWithContentDescription(reset).assertIsNotEnabled()
                onNodeWithText(animals).performScrollTo().performClick()
                runOnIdle { assertEquals(WordImpostorSettings(topic = WordTopic.Animals).caseId, caseId) }
                onNodeWithText(food).performScrollTo().performClick()
                runOnIdle { assertEquals(0, history.used(pack).size) }
                onNodeWithText("food_pizza").assertDoesNotExist()
            }
        }
    }
}
