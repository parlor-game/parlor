package com.parlor.app.shell.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.app.shell.captureShellAcceptance
import com.parlor.app.shell.multiplayer.NameInputScreen
import com.parlor.core.ids.GameId
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorToastState
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.storage.profile.InMemoryProfileStatsStore
import com.parlor.storage.profile.MatchHistoryRecord
import com.parlor.storage.profile.MatchParticipant
import com.parlor.storage.profile.MatchStanding
import com.parlor.storage.settings.InMemorySettingsStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class ProfileScreenTest {
    @Test
    fun english_dark_profile_shows_empty_and_populated_sections_at_two_hundred_percent() = runComposeUiTest {
        val settings = InMemorySettingsStore()
        val profile = InMemoryProfileStatsStore()
        val game = GameId("last-light")
        runBlocking { settings.setPreferredDisplayName("Nour") }
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, 2f),
                LocalParlorToastState provides ParlorToastState(),
            ) {
                ProvideAppLanguage(AppLanguage.English) {
                    ParlorTheme(themeMode = ThemeMode.Dark, reducedMotion = true) {
                        Box(Modifier.size(320.dp, 640.dp)) {
                            ProfileScreen(settings, rememberCoroutineScope(), profileStats = profile, gameTitles = mapOf(game to "Last Light"))
                        }
                    }
                }
            }
        }
        onNodeWithText("Nour").performScrollTo().assertIsDisplayed()
        onNodeWithText("Statistics").performScrollTo().assertIsDisplayed()
        onNodeWithText("Matches played: 0").performScrollTo().assertIsDisplayed()
        onNodeWithText("Achievements").performScrollTo().assertIsDisplayed()
        onNodeWithText("Recent matches").performScrollTo().performClick()
        onNodeWithText("Completed matches will appear here.").performScrollTo().assertIsDisplayed()
        onNodeWithText("Local friends leaderboard").performScrollTo().assertIsDisplayed().performClick()
        onNodeWithText("Players from completed matches will appear here.").performScrollTo().assertIsDisplayed()
        runBlocking {
            profile.recordMatch(MatchHistoryRecord(
                "match:english", game,
                listOf(MatchParticipant("Nour", MatchStanding.Loss), MatchParticipant("Friend", MatchStanding.Win)), 0,
            ))
        }
        onNodeWithText("Matches played: 1").performScrollTo().assertIsDisplayed()
        onNodeWithText("Recent matches").performScrollTo().performClick()
        onNodeWithText("Last Light").performScrollTo().assertIsDisplayed()
        onNodeWithText("Loss").performScrollTo().assertIsDisplayed()
        onNodeWithText("Local friends leaderboard").performScrollTo().performClick()
        onNodeWithText("Friend", substring = true).performScrollTo().assertIsDisplayed()

    }

    @Test
    fun arabic_light_profile_shows_results_and_clears_history_at_two_hundred_percent() = runComposeUiTest {
        val settings = InMemorySettingsStore()
        val profile = InMemoryProfileStatsStore()
        val game = GameId("last-light")
        runBlocking {
            settings.setPreferredDisplayName("نور")
            profile.recordMatch(MatchHistoryRecord(
                "match:arabic", game,
                listOf(MatchParticipant("اسم آخر", MatchStanding.Win), MatchParticipant("صديق", MatchStanding.Loss)), 0,
            ))
        }
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, 2f),
                LocalParlorToastState provides ParlorToastState(),
            ) {
                ProvideAppLanguage(AppLanguage.Arabic) {
                    ParlorTheme(themeMode = ThemeMode.Light, reducedMotion = true) {
                        Box(Modifier.size(320.dp, 640.dp)) {
                            ProfileScreen(settings, rememberCoroutineScope(), profileStats = profile, gameTitles = mapOf(game to "الضوء الأخير"))
                        }
                    }
                }
            }
        }
        onNodeWithText("نور").performScrollTo().assertIsDisplayed()
        onNodeWithText("الإحصاءات").performScrollTo().assertIsDisplayed()
        onNodeWithText("الانتصارات: 1").performScrollTo().assertIsDisplayed()
        onNodeWithText("الإنجازات").performScrollTo().assertIsDisplayed()
        onNodeWithText("المباريات الأخيرة").performScrollTo().assertIsDisplayed().performClick()
        onNodeWithText("الضوء الأخير").performScrollTo().assertIsDisplayed()
        onNodeWithText("فوز").performScrollTo().assertIsDisplayed()
        onNodeWithText("لوحة ترتيب الأصدقاء المحلية").performScrollTo().assertIsDisplayed().performClick()
        onNodeWithText("صديق", substring = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("امسح السجل المحلي").performScrollTo().performClick()
        onNodeWithText("هل تريد مسح سجلك المحلي؟").assertIsDisplayed()
        onNode(hasText("امسح السجل المحلي") and hasAnyAncestor(isDialog())).performClick()
        waitUntil { profile.ledger.value.statistics.matchesPlayed == 0 }
        onNodeWithText("المباريات الأخيرة").performScrollTo().performClick()
        onNodeWithText("ستظهر المباريات المكتملة هنا.").performScrollTo().assertIsDisplayed()
        onNodeWithText("لوحة ترتيب الأصدقاء المحلية").performScrollTo().performClick()
        onNodeWithText("سيظهر هنا لاعبو المباريات المكتملة.").performScrollTo().assertIsDisplayed()
        assertEquals("نور", settings.preferredDisplayName.value)
    }

    @Test
    fun saved_profile_prefills_host_and_join_without_replacing_an_existing_room_draft() = runComposeUiTest {
        val settings = InMemorySettingsStore()
        val screen = mutableStateOf(Screen.Profile)
        val decisions = mutableListOf<String>()
        setContent {
            val preferredName by settings.preferredDisplayName.collectAsState()
            CompositionLocalProvider(
                LocalPreferredDisplayName provides preferredName,
                LocalParlorToastState provides ParlorToastState(),
            ) {
                ProvideAppLanguage(AppLanguage.English) {
                    ParlorTheme(themeMode = ThemeMode.Dark, reducedMotion = true) {
                        Box(Modifier.size(390.dp, 760.dp).testTag("acceptance-viewport")) {
                            when (screen.value) {
                                Screen.Profile -> ProfileScreen(settings = settings, scope = rememberCoroutineScope())
                                Screen.Host -> NameInputScreen(true, "", decisions::add, {})
                                Screen.Join -> NameInputScreen(false, "", decisions::add, {})
                                Screen.RoomDraft -> NameInputScreen(false, "Room alias", decisions::add, {})
                            }
                        }
                    }
                }
            }
        }

        onNodeWithText("Display name").performTextInput("Nour")
        onNodeWithText("Save name").performClick()
        waitUntil { settings.preferredDisplayName.value == "Nour" }
        captureShellAcceptance("compose-profile-en-dark-390")

        onNodeWithText("Edit").performClick()
        onNodeWithText("Display name").assertIsDisplayed().performTextReplacement("Draft")
        onNodeWithText("Save name").assertIsDisplayed()
        onNodeWithText("Cancel").assertIsDisplayed().performClick()
        runOnIdle { assertEquals("Nour", settings.preferredDisplayName.value) }
        onNodeWithText("Edit").performClick()
        onNodeWithText("Save name").assertIsNotEnabled()
        onNodeWithText("Cancel").performClick()

        runOnIdle { screen.value = Screen.Host }
        onNodeWithText("Nour").assertIsDisplayed()
        onNodeWithContentDescription("Save your name and continue to set up your table.").performClick()

        runOnIdle { screen.value = Screen.Join }
        onNodeWithText("Nour").assertIsDisplayed()
        onNodeWithText("Your name").performTextReplacement("Join alias")
        onNodeWithContentDescription("Save your name and continue to enter a room code.").performClick()

        runOnIdle { screen.value = Screen.RoomDraft }
        onNodeWithText("Room alias").assertIsDisplayed()
        onNodeWithContentDescription("Save your name and continue to enter a room code.").performClick()
        runOnIdle {
            assertEquals(listOf("Nour", "Join alias", "Room alias"), decisions)
            assertEquals("Nour", settings.preferredDisplayName.value)
            screen.value = Screen.Profile
        }
        onNodeWithContentDescription("Clear saved name").performClick()
        waitUntil { settings.preferredDisplayName.value == null }
        runOnIdle { screen.value = Screen.Host }
        onNodeWithText("Nour").assertDoesNotExist()
        onNodeWithContentDescription("Save your name and continue to set up your table.").assertIsNotEnabled()
    }
}

private enum class Screen { Profile, Host, Join, RoomDraft }
