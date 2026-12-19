package com.parlor.games.whodunit.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.CharacterId
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.content.Character
import com.parlor.games.whodunit.content.GuiltyBrief
import com.parlor.games.whodunit.content.InnocentBrief
import com.parlor.games.whodunit.content.OptionalDetails
import com.parlor.games.whodunit.content.TimelineEntry
import com.parlor.games.whodunit.domain.state.PlayerRole
import com.parlor.games.whodunit.ui.screens.reveal.DossierRevealScreen
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DossierCardTest {
    @Test
    fun compact_viewport_at_enlarged_font_keeps_done_button_visible_for_long_killer_dossier() =
        runComposeUiTest {
            var doneClicked = false
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                    ProvideAppLanguage(AppLanguage.English) {
                        ParlorTheme(reducedMotion = true) {
                            Box(Modifier.size(320.dp, 568.dp)) {
                                DossierRevealScreen(
                                    character = LONG_KILLER,
                                    role = PlayerRole.Killer,
                                    onDone = { doneClicked = true },
                                    allCharacters = listOf(LONG_KILLER),
                                    deflectionTargets = listOf(CharacterId("suspect_2")),
                                )
                            }
                        }
                    }
                }
            }

            onNodeWithText("I'm Done").assertIsDisplayed().performClick()
            assertTrue(doneClicked)
        }

    private companion object {
        val LONG_KILLER = Character(
            id = "dr_vance",
            displayName = "Dr. Henry Vance",
            relationshipToVictim = "Longtime physician and reluctant confidant to the host.",
            publicIdentity = "Retired family doctor with decades of spotless standing.",
            publicMotive = "Maxwell threatened to expose an old prescription irregularity after dinner.",
            privateSecret = "Kept a spare vial in the study coat pocket before arriving.",
            innocentBrief = InnocentBrief(
                verdictLine = "You are innocent.",
                alibi = "You stayed by the fireplace with two other guests.",
                goal = "Find the true culprit before the final accusation.",
                canSayFreely = "You arrived early and checked on Maxwell before dinner.",
                mustHide = "You argued with Maxwell about his medical charts last month.",
            ),
            guiltyBrief = GuiltyBrief(
                verdictLine = "You are the killer.",
                method = "Measured a fatal extra dose from Maxwell's bottle in the pantry and stirred it into the decanter.",
                timeline = listOf(
                    TimelineEntry("8:50 p.m.", "Excused yourself from the table for a glass of water."),
                    TimelineEntry("8:55 p.m.", "Measured the dose in the pantry and wiped the glass clean."),
                    TimelineEntry("9:05 p.m.", "Returned through the smoking room and conservatory."),
                    TimelineEntry("10:45 p.m.", "Called to confirm what you had already done."),
                ),
                fakeAlibi = "Claim you stepped into the conservatory for fresh air.",
                deflectionTargets = listOf("suspect_2"),
                panicMove = "Emphasize your twenty-five years of careful medical service.",
                actingTips = "Stay cold, businesslike, and reluctant to speculate without evidence.",
            ),
            optionalDetails = OptionalDetails(
                backstory = "Twenty-five years of loyal service ended with one quiet threat at dinner.",
            ),
        )
    }
}
