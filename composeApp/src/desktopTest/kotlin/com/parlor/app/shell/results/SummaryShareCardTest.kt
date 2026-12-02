package com.parlor.app.shell.results

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import com.parlor.app.shell.ShellAcceptanceFrame
import com.parlor.app.shell.assertPhoneTouchTarget
import com.parlor.app.shell.fullTextLayout
import com.parlor.designsystem.components.ParlorToastState
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.results.LocalPublicMatchSummary
import com.parlor.designsystem.results.PublicMatchSummary
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.games.dominoes.ui.completedMatchOutcome
import com.parlor.games.ghamza.ui.completedMatchOutcome
import com.parlor.games.lastlight.ui.game.completedMatchOutcome
import com.parlor.games.mafia.ui.completedMatchOutcome
import com.parlor.games.whodunit.ui.completedMatchOutcome
import com.parlor.games.wordimpostor.ui.completedMatchOutcome
import com.parlor.app.share.copyPublicSummary
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class SummaryShareCardTest {
    @Test
    fun english_payloads_contain_only_public_outcomes_for_every_game() = runComposeUiTest {
        val fixtures = MatchResultFixtures
        val examples = listOf(
            fixtures.whodunit().completedMatchOutcome() to "Whodunit match highlights\nThe investigators win",
            fixtures.mafia().completedMatchOutcome() to "Mafia match highlights\nTown wins",
            fixtures.lastLight().completedMatchOutcome() to "Last Light match highlights\nWinner, seat 3\nRounds completed 4",
            fixtures.wordImpostor().completedMatchOutcome() to
                "Word Impostor match highlights\nWinning seats 1, 3\nWinning score 7\nRounds completed 3",
            fixtures.ghamza().completedMatchOutcome() to
                "Ghamza match highlights\nFinal round winner, seat 1\nNo overall match winner\nRounds completed 3",
            fixtures.dominoes().completedMatchOutcome() to
                "Egyptian Dominoes match highlights\nWinning seats 1, 3\nWinning score 101\nRounds completed 4",
        )
        val payloads = mutableListOf<String>()
        setContent {
            ShellAcceptanceFrame(AppLanguage.English, ThemeMode.Dark) {
                examples.forEach { (outcome, _) ->
                    val text = formatMatchShareCard(assertNotNull(outcome))?.payload?.text
                    SideEffect { text?.let(payloads::add) }
                }
            }
        }
        runOnIdle {
            assertEquals(examples.map { it.second }, payloads.takeLast(examples.size))
            val joined = payloads.joinToString("\n")
            val excluded = listOf(
                fixtures.ROOM_CODE, fixtures.JOIN_URI, fixtures.IPV4, fixtures.IPV6, fixtures.CREDENTIAL,
                fixtures.SECRET_WORD, fixtures.CARD_ID, fixtures.CLUE, fixtures.SOLUTION, "Detective", "Winker", "private-peer",
            )
            excluded.forEach { assertFalse(it in joined, it) }
        }
    }

    @Test
    fun guard_rejects_unexpected_syntax_codes_and_overlong_tokens() {
        for (input in listOf(
            "ABCDEF", "Winner ABCDEF", "parlor://join/ABCDEF", "https://example.test/ABCDEF",
            "192.0.2.37", "2001:db8::37", "host.local", "token=unsafe", "Credential\u0000value",
            "rejoin\nkey", "لعبة\u202E", "privateToken".repeat(6),
        )) {
            assertNull(ShareCardContent.fromLocalizedLines("Party Night", listOf(input)), input)
        }
    }

    @Test
    fun match_card_uses_arabic_and_keeps_the_share_lock_while_the_card_is_hidden() = runComposeUiTest {
        val showCard = mutableStateOf(true)
        val completion = CompletableDeferred<ShareResult>()
        val requests = mutableListOf<String>()
        val toast = ParlorToastState()
        val bridge = PlatformShareBridge { payload, _ ->
            requests += payload.text
            completion.await()
        }
        val outcome = MatchResultFixtures.ghamza().completedMatchOutcome()
        setContent {
            ShellAcceptanceFrame(AppLanguage.Arabic, ThemeMode.Dark) {
                check(LocalLayoutDirection.current == LayoutDirection.Rtl)
                val action = rememberResultShareAction(bridge, toast)
                CompositionLocalProvider(
                    LocalResultShareAction provides action,
                    LocalPublicMatchSummary provides { MatchSummaryShareCard(it) },
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (showCard.value) PublicMatchSummary(outcome)
                    }
                }
            }
        }
        onNodeWithText("ملخص مباراة غمزة").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fullTextLayout()
        val share = onNodeWithContentDescription("مشاركة ملخص النتائج العامة")
        share.performScrollTo().assertPhoneTouchTarget()
        val click = share.fetchSemanticsNode().config[SemanticsActions.OnClick].action
        runOnIdle {
            click?.invoke()
            click?.invoke()
        }
        share.assertIsNotEnabled()
        runOnIdle { showCard.value = false }
        share.assertDoesNotExist()
        runOnIdle { showCard.value = true }
        share.performScrollTo().assertIsNotEnabled()
        runOnIdle {
            assertEquals(1, requests.size)
            assertEquals(
                "ملخص مباراة غمزة\nالفائز بالجولة الأخيرة، المقعد 1\nلا يوجد فائز إجمالي في المباراة\nعدد الجولات المكتملة 3",
                requests.single(),
            )
            completion.complete(ShareResult.Finished)
        }
        waitUntil { !share.fetchSemanticsNode().config.contains(SemanticsProperties.Disabled) }
        share.performClick()
        runOnIdle { assertEquals(2, requests.size) }
    }

    @Test
    fun arabic_party_card_copies_the_public_summary_to_the_desktop_clipboard() = runComposeUiTest {
        val clipboard = Clipboard("parlor-share-test")
        val toast = ParlorToastState()
        val expected = "ملخص الليلة الجماعية\nعدد المباريات المكتملة 3\nعدد المباريات المحتسبة في الترتيب 2\n" +
            "اللاعب 1، مرات الفوز 1، المشاركات المحتسبة 1\nاللاعب 2، مرات الفوز 1، المشاركات المحتسبة 2\n" +
            "اللاعب 3، مرات الفوز 1، المشاركات المحتسبة 1"
        setContent {
            ShellAcceptanceFrame(AppLanguage.Arabic, ThemeMode.Dark) {
                val bridge = PlatformShareBridge { payload, _ ->
                    copyPublicSummary(
                        payload = payload,
                        clipboardProvider = { clipboard },
                        isHeadless = { false },
                    )
                }
                val action = rememberResultShareAction(bridge = bridge, toast = toast)
                CompositionLocalProvider(LocalResultShareAction provides action) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        PartySummaryShareCard(MatchResultFixtures.party())
                    }
                }
            }
        }
        onNodeWithContentDescription("مشاركة ملخص النتائج العامة").performScrollTo().performClick()
        waitUntil { toast.toasts.value.any { it.text == "تم نسخ الملخص إلى الحافظة" } }
        assertEquals(expected, clipboard.getData(DataFlavor.stringFlavor))
        val headlessPayload = requireNotNull(PublicSharePayload.fromLocalizedLines(expected.lines()))
        assertEquals(
            ShareResult.Unavailable,
            copyPublicSummary(
                payload = headlessPayload,
                clipboardProvider = { clipboard },
                isHeadless = { true },
            ),
        )
    }

    @Test
    fun party_card_shares_anonymous_standings_and_releases_after_sheet_dismissal() = runComposeUiTest {
        val completion = CompletableDeferred<ShareResult>()
        val requests = mutableListOf<String>()
        val toast = ParlorToastState()
        val bridge = PlatformShareBridge { payload, _ ->
            requests += payload.text
            completion.await()
        }
        setContent {
            ShellAcceptanceFrame(AppLanguage.English, ThemeMode.Dark) {
                val action = rememberResultShareAction(bridge, toast)
                CompositionLocalProvider(LocalResultShareAction provides action) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        PartySummaryShareCard(MatchResultFixtures.party())
                    }
                }
            }
        }
        onNodeWithText("Party Night summary").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fullTextLayout()
        val share = onNodeWithContentDescription("Share the public results summary")
        share.performScrollTo().assertPhoneTouchTarget()
        val click = share.fetchSemanticsNode().config[SemanticsActions.OnClick].action
        runOnIdle {
            click?.invoke()
            click?.invoke()
        }
        share.assertIsNotEnabled()
        runOnIdle {
            assertEquals(1, requests.size)
            assertEquals(
                "Party Night summary\nMatches completed 3\nMatches with standings points 2\n" +
                    "Player 1, wins 1, scored appearances 1\nPlayer 2, wins 1, scored appearances 2\n" +
                    "Player 3, wins 1, scored appearances 1",
                requests.single(),
            )
            completion.complete(ShareResult.Finished)
        }
        waitUntil { !share.fetchSemanticsNode().config.contains(SemanticsProperties.Disabled) }
        share.performClick()
        runOnIdle { assertEquals(2, requests.size) }
    }
}
