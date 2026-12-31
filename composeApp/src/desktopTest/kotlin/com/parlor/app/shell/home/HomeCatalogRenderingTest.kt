package com.parlor.app.shell.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.app.shell.game.sdk.dominoTestBinding
import com.parlor.app.shell.game.sdk.mafiaTestBinding
import com.parlor.core.ids.GameId
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class HomeCatalogRenderingTest {
    @Test
    fun join_party_opens_directly_without_selecting_a_game() = runComposeUiTest {
        var joins = 0
        val opened = mutableListOf<GameId>()
        setContent {
            ProvideAppLanguage(AppLanguage.English) {
                ParlorTheme(reducedMotion = true) {
                    HomeScreen(listOf(dominoTestBinding(), mafiaTestBinding()), opened::add, onJoinParty = { joins++ })
                }
            }
        }
        onNodeWithContentDescription("Join party").assertIsDisplayed().performClick()
        runOnIdle {
            assertEquals(1, joins)
            assertEquals(emptyList(), opened)
        }
    }

    @Test
    fun player_count_filters_both_the_launcher_and_catalog_without_starting_a_game() = runComposeUiTest {
        val opened = mutableListOf<GameId>()
        setContent {
            ProvideAppLanguage(AppLanguage.English) {
                ParlorTheme(reducedMotion = true) {
                    HomeScreen(listOf(dominoTestBinding(), mafiaTestBinding()), opened::add)
                }
            }
        }
        onNodeWithContentDescription("Players").performScrollTo().performClick()
        onNodeWithContentDescription("5 players").performClick()
        waitUntil { onAllNodesWithText("1 game").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithContentDescription("Next featured game").assertDoesNotExist()
        onNodeWithContentDescription("Open the Mafia game.").performScrollTo().assertIsDisplayed()
        onNodeWithText("All").performScrollTo().performClick()
        onNodeWithText("2 games").assertExists()
        assertEquals(emptyList(), opened)
    }

    @Test
    fun one_device_filter_excludes_multiplayer_only_games_and_routes_registered_selection() {
        verifyCatalog(AppLanguage.English, 1f)
        verifyCatalog(AppLanguage.Arabic, 2f)
    }

    @Test
    fun empty_local_filter_offers_a_route_back_to_the_catalog_without_starting_a_game() = runComposeUiTest {
        var starts = 0
        setContent {
            ProvideAppLanguage(AppLanguage.English) {
                ParlorTheme(reducedMotion = true) {
                    HomeScreen(
                        games = listOf(dominoTestBinding()),
                        onGameSelected = { starts++ },
                    )
                }
            }
        }
        onNodeWithText("One phone").performScrollTo().performClick().assertIsSelected()
        onNodeWithText("No games for this setup").performScrollTo().assertExists()
        onNodeWithText("All").performScrollTo().performClick().assertIsSelected()
        onNodeWithText("No games for this setup").assertDoesNotExist()
        onNodeWithText("1 game").assertExists()
        runOnIdle { assertEquals(0, starts) }
    }

    private fun verifyCatalog(language: AppLanguage, fontScale: Float) = runComposeUiTest {
        val local = mafiaTestBinding()
        val nearby = dominoTestBinding()
        val selections = mutableListOf<GameId>()
        val arabic = language == AppLanguage.Arabic
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                ProvideAppLanguage(language) {
                    ParlorTheme(reducedMotion = true) {
                        Box(Modifier.size(390.dp, 740.dp)) {
                            HomeScreen(games = listOf(local, nearby), onGameSelected = selections::add)
                        }
                    }
                }
            }
        }
        onNodeWithText(if (arabic) "هاتف واحد" else "One phone")
            .performScrollTo().performClick().assertIsSelected()
        runOnIdle { assertEquals(emptyList(), selections) }
        onNodeWithText(if (arabic) "لعبة واحدة (1)" else "1 game").assertExists()
        val nearbyDescription = if (arabic) "افتح الدومنة المصرية" else "Open Egyptian Dominoes"
        onNodeWithContentDescription(nearbyDescription).assertDoesNotExist()
        onNodeWithContentDescription(if (arabic) "افتح لعبة حرامية وظباط." else "Open the Mafia game.")
            .performScrollTo().assertIsDisplayed().performClick()
        runOnIdle { assertEquals(listOf(local.definition.id), selections) }
        onNodeWithText(if (arabic) "بالقرب منك" else "Nearby")
            .performScrollTo().performClick().assertIsSelected()
        onNodeWithText(if (arabic) "لعبتان (2)" else "2 games").assertExists()
        runOnIdle { assertEquals(listOf(local.definition.id), selections) }
        onNodeWithText(if (arabic) "الكل" else "All")
            .performScrollTo().performClick().assertIsSelected()
        onNodeWithText(if (arabic) "لعبتان (2)" else "2 games").assertExists()
        onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(nearbyDescription))
        onNodeWithContentDescription(nearbyDescription).assertIsDisplayed()
    }
}
