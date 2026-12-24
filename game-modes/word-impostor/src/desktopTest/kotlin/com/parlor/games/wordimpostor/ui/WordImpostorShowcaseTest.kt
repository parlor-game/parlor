package com.parlor.games.wordimpostor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorProjection
import com.parlor.games.wordimpostor.domain.WordImpostorReducer
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_need_players
import com.parlor.games.wordimpostor.resources.wi_round
import com.parlor.games.wordimpostor.resources.wi_topic_food
import com.parlor.games.wordimpostor.resources.wi_word_food_mango
import com.parlor.sdk.testing.GameUiFrame
import com.parlor.sdk.testing.capturePublicGameFrame
import com.parlor.sdk.testing.uiPlayers
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalTestApi::class)
class WordImpostorShowcaseTest {
    @Test
    fun settings_content_updates_topic_and_flags_insufficient_players_in_en_and_ar() {
        for (language in listOf(AppLanguage.English, AppLanguage.Arabic)) {
            for (themeMode in listOf(ThemeMode.Dark, ThemeMode.Light)) {
                verifySettings(language, themeMode)
            }
        }
    }

    private fun verifySettings(language: AppLanguage, themeMode: ThemeMode) = runComposeUiTest {
        var caseId by mutableStateOf(WordImpostorSettings(topic = WordTopic.Food, impostors = 2, rounds = 3).caseId)
        var expectedWarning = ""
        var targetTopic = ""
        setContent {
            GameUiFrame(language = language, width = 390, height = 844, fontScale = 1f, themeMode = themeMode) {
                expectedWarning = stringResource(Res.string.wi_need_players, 5)
                targetTopic = stringResource(WordContentResources.title(WordTopic.Movies))
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(ParlorTheme.colors.surfaceCanvas)
                        .verticalScroll(rememberScrollState())
                        .padding(ParlorTheme.spacing.l),
                ) {
                    WordImpostorSettingsContent(
                        caseId = caseId,
                        playerCount = 4,
                        enabled = true,
                        onChange = { caseId = it },
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithText(expectedWarning).assertIsDisplayed()
        capturePublicGameFrame("word-impostor", "setup-${language.tag}-${themeMode.name.lowercase()}-1.0")
        onNodeWithText(targetTopic).performClick()
        assertEquals(WordTopic.Movies, WordImpostorSettings.fromCaseId(caseId.raw)?.topic)
    }

    @Test
    fun captures_public_standard_phone_screens_in_light_and_dark() {
        for (language in listOf(AppLanguage.English, AppLanguage.Arabic)) {
            for (themeMode in listOf(ThemeMode.Dark, ThemeMode.Light)) {
                captureStandardJourney(language, themeMode)
                captureCollectorSpecimen(language, themeMode)
            }
        }
    }

    // No session, assignment or random word is present in this specimen of the printed component.
    private fun captureCollectorSpecimen(language: AppLanguage, themeMode: ThemeMode) = runComposeUiTest {
        setContent {
            GameUiFrame(language = language, width = 390, height = 844, fontScale = 1f, themeMode = themeMode) {
                Column(Modifier.fillMaxSize().background(ParlorTheme.colors.surfaceCanvas).padding(20.dp)) {
                    WordCollectorFace(
                        stringResource(Res.string.wi_topic_food), stringResource(Res.string.wi_word_food_mango),
                        if (language == AppLanguage.Arabic) "سلمى" else "Salma", stringResource(Res.string.wi_round, 1, 3),
                    )
                }
            }
        }
        capturePublicGameFrame("word-impostor", "collector-specimen-${language.tag}-${themeMode.name.lowercase()}-1.0")
    }

    private fun captureStandardJourney(language: AppLanguage, themeMode: ThemeMode) = runComposeUiTest {
        val reducer = WordImpostorReducer()
        val names = if (language == AppLanguage.Arabic) listOf("سلمى", "نور", "عمر", "ليلى", "كريم")
            else listOf("Salma", "Nour", "Omar", "Layla", "Karim")
        val seats = uiPlayers(5).mapIndexed { index, player -> player.copy(displayName = names[index]) }
        val initial = reducer.initial(seats, WordImpostorSettings(impostors = 1, rounds = 1), 19)
        val self = initial.players.first().id
        var state by mutableStateOf(initial)
        setContent {
            GameUiFrame(language = language, width = 390, height = 844, fontScale = 1f, themeMode = themeMode) {
                WordImpostorTable(
                    state = WordImpostorProjection.toPlayer(state, self).state,
                    self = self,
                    isHost = true,
                    enabled = true,
                    privacyEpoch = 0,
                    onAction = { state = reducer.apply(state, it) },
                    onLeave = {},
                )
            }
        }
        waitForIdle()
        capturePublicGameFrame("word-impostor", "reveal-covered-${language.tag}-${themeMode.name.lowercase()}-1.0")

        runOnIdle {
            state = state.players.fold(state) { acc, p ->
                reducer.apply(acc, WordImpostorAction.Ready(p.id, acc.public.token))
            }
        }
        waitForIdle()
        capturePublicGameFrame("word-impostor", "questions-${language.tag}-${themeMode.name.lowercase()}-1.0")

        runOnIdle {
            state.public.interactions.forEachIndexed { index, pair ->
                state = reducer.apply(state, WordImpostorAction.Answered(pair.asker, state.public.token, index))
            }
        }
        waitForIdle()
        capturePublicGameFrame("word-impostor", "discussion-${language.tag}-${themeMode.name.lowercase()}-1.0")

        runOnIdle {
            state = reducer.apply(state, WordImpostorAction.OpenVoting(state.public.token))
        }
        waitForIdle()
        capturePublicGameFrame("word-impostor", "voting-${language.tag}-${themeMode.name.lowercase()}-1.0")

        runOnIdle {
            state.players.forEach { p ->
                val target = state.players.first { it.id != p.id }.id
                state = reducer.apply(state, WordImpostorAction.Vote(p.id, state.public.token, target))
            }
        }
        waitForIdle()
        capturePublicGameFrame("word-impostor", "guessing-covered-${language.tag}-${themeMode.name.lowercase()}-1.0")

        runOnIdle {
            val wordId = checkNotNull(state.hostOnly.wordId)
            state.hostOnly.impostors.forEach { imp ->
                state = reducer.apply(state, WordImpostorAction.Guess(imp, state.public.token, wordId))
            }
        }
        waitForIdle()
        capturePublicGameFrame("word-impostor", "results-${language.tag}-${themeMode.name.lowercase()}-1.0")
    }
}
