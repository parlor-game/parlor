package com.parlor.games.wordimpostor.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.components.InPlaceBackOwner
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorPhase
import com.parlor.games.wordimpostor.domain.WordImpostorProjection
import com.parlor.games.wordimpostor.domain.WordImpostorReducer
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.domain.WordRole
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_phase_progress
import com.parlor.games.wordimpostor.resources.wi_voting
import com.parlor.sdk.testing.GameUiFrame
import com.parlor.sdk.testing.assertFullText
import com.parlor.sdk.testing.capturePublicGameFrame
import com.parlor.sdk.testing.reachable
import com.parlor.sdk.testing.uiPlayers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalTestApi::class)
class WordImpostorTableTest {
    @Test
    fun english_light_compact_large_text_journey() =
        verifyThemedJourney(AppLanguage.English, ThemeMode.Light)

    @Test
    fun english_dark_compact_large_text_journey() =
        verifyThemedJourney(AppLanguage.English, ThemeMode.Dark)

    @Test
    fun arabic_light_compact_large_text_journey() =
        verifyThemedJourney(AppLanguage.Arabic, ThemeMode.Light)

    @Test
    fun arabic_dark_compact_large_text_journey() =
        verifyThemedJourney(AppLanguage.Arabic, ThemeMode.Dark)

    private fun verifyThemedJourney(language: AppLanguage, themeMode: ThemeMode) {
        WordRole.entries.forEach { verifyReveal(language, it, themeMode) }
        verifyQuestionJourney(language, themeMode)
        verifyVotingJourney(language, themeMode)
    }

    @Test
    fun light_theme_rules_start_with_a_compact_guide_and_expand_details_on_request() = runComposeUiTest {
        val state = WordImpostorReducer().initial(uiPlayers(3), WordImpostorSettings(), 42)
        val self = state.players.first().id
        setContent {
            GameUiFrame(width = 320, fontScale = 2f, themeMode = ThemeMode.Light) {
                WordImpostorTable(WordImpostorProjection.toPlayer(state, self).state, self, false, true, 0, {}, {})
            }
        }
        onNodeWithContentDescription("How to play").reachable().performClick()
        onNodeWithText("Start in three steps").assertExists()
        onNodeWithText("Start in three steps", useUnmergedTree = true).assertFullText()
        onNodeWithText("Ordinary players share a secret word.", substring = true).assertDoesNotExist()
        onNodeWithText("Full rules").reachable().performClick()
        onNodeWithText("Ordinary players share a secret word.", substring = true).assertExists()
        onNodeWithText("Hide details").reachable().performClick()
        onNodeWithText("Ordinary players share a secret word.", substring = true).assertDoesNotExist()
    }

    @Test
    fun hiding_a_revealed_secret_does_not_submit_readiness_or_wait_for_network() = runComposeUiTest {
        val state = WordImpostorReducer().initial(uiPlayers(3), WordImpostorSettings(), 42)
        val self = state.hostOnly.impostors.first()
        var enabled by mutableStateOf(true)
        var sent: WordImpostorAction? = null
        setContent {
            GameUiFrame {
                WordImpostorTable(WordImpostorProjection.toPlayer(state, self).state, self, false, enabled, 0, { sent = it }, {})
            }
        }
        onNodeWithText("Reveal my secret").reachable().performClick()
        runOnIdle { enabled = false }
        onNodeWithText("Hide my secret").reachable().assertIsEnabled().performClick()
        onNodeWithText("Hide my secret").assertDoesNotExist()
        assertNull(sent)
    }

    @Test
    fun ordinary_and_impostor_secrets_are_covered_on_entry_and_interruption_in_both_languages() {
        for (language in listOf(AppLanguage.English, AppLanguage.Arabic)) for (role in WordRole.entries) {
            verifyReveal(language, role)
        }
    }

    private fun verifyReveal(
        language: AppLanguage, role: WordRole, themeMode: ThemeMode = ThemeMode.Default,
    ) = runComposeUiTest {
        val canonical = WordImpostorReducer().initial(uiPlayers(7), WordImpostorSettings(impostors = 2), 42)
        val self = canonical.privatePerPlayer.entries.first { it.value.role == role }.key
        var epoch by mutableStateOf(0L)
        val back = InPlaceBackOwner()
        var word = ""
        var sent: WordImpostorAction? = null
        setContent {
            GameUiFrame(language, 320, 740, 2f, themeMode = themeMode, backOwner = back) {
                word = stringResource(WordContentResources.word(checkNotNull(canonical.hostOnly.wordId)))
                WordImpostorTable(WordImpostorProjection.toPlayer(canonical, self).state, self, false, true, epoch, { sent = it }, {})
            }
        }
        waitForIdle()
        val arabic = language == AppLanguage.Arabic
        val reveal = if (arabic) "اكشف سري" else "Reveal my secret"
        val ready = if (arabic) "افتكرت · اخفيها" else "I remember · hide it"
        val roleText = if (arabic) "إنت الإمبوستر" else "You are the Impostor"
        onNodeWithText(word).assertDoesNotExist()
        onNodeWithText(roleText).assertDoesNotExist()
        onNodeWithText(reveal).reachable().performClick()
        if (role == WordRole.Ordinary) onNodeWithText(word).assertExists() else {
            onNodeWithText(word).assertDoesNotExist()
            onNodeWithText(roleText).assertExists()
        }
        onNodeWithText(ready).reachable().assertIsEnabled()
        onNodeWithText(ready, useUnmergedTree = true).assertFullText()
        runOnIdle { assertTrue(back.handleBack()) }
        onNodeWithText(word).assertDoesNotExist()
        onNodeWithText(roleText).assertDoesNotExist()
        onNodeWithText(reveal).reachable().performClick()
        runOnIdle { epoch++ }
        onNodeWithText(word).assertDoesNotExist()
        onNodeWithText(roleText).assertDoesNotExist()
        onNodeWithText(reveal).reachable().performClick()
        onNodeWithText(ready).reachable().performClick()
        assertEquals(WordImpostorAction.Ready(self, canonical.public.token), sent)
        onNodeWithText(word).assertDoesNotExist()
    }

    @Test
    fun guided_question_is_private_to_asker_and_advances_with_its_exact_index() {
        for (language in listOf(AppLanguage.English, AppLanguage.Arabic)) verifyQuestionJourney(language)
    }

    private fun verifyQuestionJourney(language: AppLanguage, themeMode: ThemeMode = ThemeMode.Default) = runComposeUiTest {
        val reducer = WordImpostorReducer()
        val initial = reducer.initial(uiPlayers(5), WordImpostorSettings(), 8)
        var state by mutableStateOf(initial.players.fold(initial) { current, player ->
            reducer.apply(current, WordImpostorAction.Ready(player.id, current.public.token))
        })
        val self = state.public.interactions.first().asker
        var prompt = ""
        setContent {
            GameUiFrame(language, 320, 740, 2f, themeMode = themeMode) {
                prompt = stringResource(WordContentResources.question(state.hostOnly.questions.first()))
                WordImpostorTable(WordImpostorProjection.toPlayer(state, self).state, self, false, true, 0,
                    { state = reducer.apply(state, it) }, {})
            }
        }
        waitForIdle()
        onNodeWithText(prompt).assertExists()
        val answered = if (language == AppLanguage.Arabic) "السؤال اتجاوب · التالي" else "Question answered · next"
        onNodeWithText(answered).reachable().assertIsEnabled()
        onNodeWithText(answered, useUnmergedTree = true).assertFullText()
        onNodeWithText(answered).performClick()
        assertEquals(1, state.public.questionIndex)
        onNodeWithText(prompt).assertDoesNotExist()
        onNodeWithText(answered).assertDoesNotExist()
        val pair = state.public.interactions[1]
        val pairing = if (language == AppLanguage.Arabic) "${state.name(pair.asker)} بيسأل ${state.name(pair.answerer)}"
            else "${state.name(pair.asker)} asks ${state.name(pair.answerer)}"
        onNodeWithText(pairing).assertIsDisplayed()
        capturePublicGameFrame("word-impostor", "next-question-public-${language.tag}-${themeMode.name.lowercase()}-2.0")
    }

    @Test
    fun private_vote_confirmation_then_five_choice_guess_and_public_result_work_end_to_end() {
        for (language in listOf(AppLanguage.English, AppLanguage.Arabic)) verifyVotingJourney(language)
    }

    private fun verifyVotingJourney(language: AppLanguage, themeMode: ThemeMode = ThemeMode.Default) = runComposeUiTest {
        fun localized(en: String, ar: String) = if (language == AppLanguage.Arabic) ar else en
        val reducer = WordImpostorReducer()
        val initial = reducer.initial(uiPlayers(7), WordImpostorSettings(impostors = 2, rounds = 1), 12)
        val voting = toVoting(reducer, initial)
        var state by mutableStateOf(voting)
        val self = state.hostOnly.impostors.first()
        var host by mutableStateOf(false)
        val target = state.players.first { it.id != self }
        val wordId = checkNotNull(state.hostOnly.wordId)
        val choiceIds = state.hostOnly.choices.getValue(self)
        var choices = emptyList<String>()
        var word = ""
        var phaseDescription = ""
        var epoch by mutableStateOf(0L)
        val back = InPlaceBackOwner()
        setContent {
            GameUiFrame(language, 320, 740, 2f, themeMode = themeMode, backOwner = back) {
                choices = choiceIds.map { stringResource(WordContentResources.word(it)) }
                word = stringResource(WordContentResources.word(wordId))
                phaseDescription = stringResource(Res.string.wi_phase_progress, 4, stringResource(Res.string.wi_voting))
                WordImpostorTable(WordImpostorProjection.toPlayer(state, self).state, self, host, true, epoch,
                    { state = reducer.apply(state, it) }, {})
            }
        }
        capturePublicGameFrame("word-impostor", "voting-${language.tag}-${themeMode.name.lowercase()}-2.0")
        // A usable choice, not only a heading or hint, must fit at 320dp/200%.
        // No scroll, font cap or clipped text can satisfy this first-frame gate.
        val firstCandidate = onNodeWithText(target.displayName)
        firstCandidate.assertIsDisplayed().assertFullText()
        val choice = firstCandidate.getUnclippedBoundsInRoot()
        val viewport = onNodeWithTag("game-viewport").getUnclippedBoundsInRoot()
        assertTrue(choice.top >= viewport.top && choice.bottom <= viewport.bottom &&
            choice.left >= viewport.left && choice.right <= viewport.right && choice.bottom - choice.top >= 48.dp)
        onNodeWithContentDescription(phaseDescription).assertExists()
        onNodeWithText(target.displayName).reachable().performClick()
        assertTrue(state.public.voted.isEmpty())
        runOnIdle { assertTrue(back.handleBack()) }
        onNodeWithText(localized("Lock my vote", "ثبّت صوتي")).assertDoesNotExist()
        onNodeWithText(target.displayName).reachable().performClick()
        runOnIdle { epoch++ }
        onNodeWithText(localized("Lock my vote", "ثبّت صوتي")).assertDoesNotExist()
        onNodeWithText(target.displayName).reachable().performClick()
        onNodeWithText(localized("Lock my vote", "ثبّت صوتي")).assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(setOf(self), state.public.voted)
        assertNull(state.public.voteCounts)
        onNodeWithText(localized("Vote locked. Waiting for the circle.", "صوتك اتثبت. مستنيين الباقيين.")).assertExists()
        runOnIdle {
            state.players.filter { it.id != self }.forEach { player ->
                val vote = state.players.first { it.id != player.id }.id
                state = reducer.apply(state, WordImpostorAction.Vote(player.id, state.public.token, vote))
            }
        }
        assertEquals(WordImpostorPhase.Guessing, state.phase)
        onNodeWithText(localized("The final bluff", "آخر تخمين")).assertIsDisplayed()
        capturePublicGameFrame("word-impostor", "guessing-covered-${language.tag}-${themeMode.name.lowercase()}-2.0")
        choices.forEach { onNodeWithText(it).assertDoesNotExist() }
        onNodeWithText(localized("Reveal my secret", "اكشف سري")).reachable().performClick()
        choices.forEach { onNodeWithText(it).reachable().assertIsEnabled() }
        onNodeWithText(word).reachable().performClick()
        assertNull(state.privatePerPlayer.getValue(self).guess)
        onNodeWithText(localized("Lock my guess", "ثبّت تخميني")).reachable().performClick()
        assertEquals(wordId, state.privatePerPlayer.getValue(self).guess)
        assertNull(state.public.result)
        choices.forEach { onNodeWithText(it).assertDoesNotExist() }
        runOnIdle {
            state.hostOnly.impostors.filter { it != self }.forEach {
                state = reducer.apply(state, WordImpostorAction.Guess(it, state.public.token, wordId))
            }
        }
        assertEquals(WordImpostorPhase.MatchResult, state.phase)
        onNodeWithText(localized("Party champions:", "أبطال الحفلة:"), substring = true).assertIsDisplayed()
        capturePublicGameFrame("word-impostor", "results-${language.tag}-${themeMode.name.lowercase()}-2.0")
        onNodeWithText(word).assertExists()
        val rematch = localized("Play again · reset scores", "العبوا تاني · صفّر النقط")
        onNodeWithText(rematch).assertDoesNotExist() // Only the real host owns rematches.
        runOnIdle { host = true }
        val scoreboard = onNodeWithText(localized("Scoreboard", "لوحة النقاط"), useUnmergedTree = true)
        assertTrue(onNodeWithText(rematch).fetchSemanticsNode().positionInRoot.y < scoreboard.fetchSemanticsNode().positionInRoot.y)
        onNodeWithText(rematch).reachable().assertIsEnabled()
        onNodeWithText(rematch, useUnmergedTree = true).assertFullText()
        onNodeWithText(rematch).performClick()
        assertEquals(WordImpostorPhase.Reveal, state.phase)
        assertTrue(state.public.scores.values.all { it == 0 })
        onNodeWithText(word).assertDoesNotExist()
        capturePublicGameFrame("word-impostor", "rematch-covered-${language.tag}-${themeMode.name.lowercase()}-2.0")
    }

    @Test
    fun public_only_placeholder_states_render_safely_without_crashing() = runComposeUiTest {
        val reducer = WordImpostorReducer()
        val initial = reducer.initial(uiPlayers(5), WordImpostorSettings(impostors = 1, rounds = 1), 15)
        val self = initial.players.first().id
        val questions = initial.players.fold(initial) { current, player ->
            reducer.apply(current, WordImpostorAction.Ready(player.id, current.public.token))
        }
        val voting = toVoting(reducer, initial)
        val guessing = voting.players.fold(voting) { current, player ->
            val target = current.players.first { it.id != player.id }.id
            reducer.apply(current, WordImpostorAction.Vote(player.id, current.public.token, target))
        }
        var currentState by mutableStateOf(WordImpostorProjection.toPublic(initial).state)
        var currentSelf by mutableStateOf(self)
        setContent {
            GameUiFrame {
                WordImpostorTable(currentState, currentSelf, false, true, 0, {}, {})
            }
        }
        onNodeWithText("Reveal my secret").reachable().assertIsNotEnabled()
        runOnIdle {
            currentSelf = questions.public.interactions.first().asker
            currentState = WordImpostorProjection.toPublic(questions).state
        }
        onNodeWithText("Listen to the question and answer.").assertExists()
        onNodeWithText("Reveal my secret").reachable().assertIsNotEnabled()
        runOnIdle {
            currentSelf = guessing.hostOnly.impostors.first()
            currentState = WordImpostorProjection.toPublic(guessing).state
        }
        onNodeWithText("The final bluff").assertIsDisplayed()
        onNodeWithText("Reveal my secret").reachable().assertIsNotEnabled()
    }

    @Test
    fun selecting_a_vote_candidate_keeps_voting_secret_card_state_intact() = runComposeUiTest {
        val reducer = WordImpostorReducer()
        val initial = reducer.initial(uiPlayers(5), WordImpostorSettings(impostors = 1, rounds = 1), 18)
        val voting = toVoting(reducer, initial)
        val self = voting.players.first { it.id !in voting.hostOnly.impostors }.id
        val target = voting.players.first { it.id != self }
        var word = ""
        setContent {
            GameUiFrame {
                word = stringResource(WordContentResources.word(checkNotNull(voting.hostOnly.wordId)))
                WordImpostorTable(WordImpostorProjection.toPlayer(voting, self).state, self, false, true, 0, {}, {})
            }
        }
        onNodeWithText("Reveal my secret").reachable().performClick()
        onNodeWithText(word).assertExists()
        onNodeWithText(target.displayName).reachable().performClick()
        onNodeWithText("Lock my vote").assertIsDisplayed()
        onNodeWithText(word).assertExists()
    }

    private fun toVoting(reducer: WordImpostorReducer, initial: WordImpostorState): WordImpostorState {
        var state = initial
        state.players.forEach { state = reducer.apply(state, WordImpostorAction.Ready(it.id, state.public.token)) }
        state.public.interactions.forEachIndexed { index, pair ->
            state = reducer.apply(state, WordImpostorAction.Answered(pair.asker, state.public.token, index))
        }
        return reducer.apply(state, WordImpostorAction.OpenVoting(state.public.token))
    }
}
