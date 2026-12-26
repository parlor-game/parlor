package com.parlor.games.mafia.ui.flow.passandplay

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.time.FakeClock
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.reducer.DefaultReducerContext
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.mafia.MafiaDefinition
import com.parlor.games.mafia.MafiaIds
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.reducer.MafiaReducer
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.mafia.domain.state.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.serialization.json.Json

@OptIn(ExperimentalTestApi::class)
class MafiaPassAndPlayPrivacyTest {
    private val context = DefaultReducerContext(
        clock = FakeClock(Instant.fromEpochSeconds(1_700_000_000)),
        random = RandomSource.seeded(91L),
    )

    @Test
    fun night_cover_gate_uses_neutral_eyebrow_without_exposing_role() = runComposeUiTest {
        val state = nightState()
        val firstPlayer = pendingNightPlayers(state, state.phase as MafiaPhase.Night).first()

        setContent {
            ProvideAppLanguage(AppLanguage.English) {
                ParlorTheme(reducedMotion = true) {
                    MafiaPassAndPlayPhaseRouter(
                        state = state,
                        onAction = {},
                        onLeave = {},
                        modifier = Modifier.size(400.dp, 820.dp),
                    )
                }
            }
        }

        onNodeWithContentDescription(
            "Confirm that you are ${firstPlayer.displayName} and continue to the private reveal.",
        ).performScrollTo().performClick()

        onAllNodesWithText("NIGHT", ignoreCase = true, useUnmergedTree = true).assertCountEquals(1)
        for (leakyRoleLabel in listOf("Mafia", "Mafia · revote", "Detective", "Doctor", "Civilian")) {
            onAllNodesWithText(leakyRoleLabel, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)
        }
    }

    @Test
    fun detective_result_stays_inline_and_recovers_with_neutral_eyebrow_after_privacy_bump() = runComposeUiTest {
        var state by mutableStateOf(nightStateWithDetectiveFirst())
        var privacyEpoch by mutableLongStateOf(0L)
        val detective = pendingNightPlayers(state, state.phase as MafiaPhase.Night).first()
        val target = state.players.first { it.id != detective.id }
        val submitted = mutableListOf<MafiaAction>()

        setContent {
            ProvideAppLanguage(AppLanguage.English) {
                ParlorTheme(reducedMotion = true) {
                    MafiaPassAndPlayPhaseRouter(
                        state = state,
                        onAction = { action ->
                            submitted += action
                            state = MafiaReducer.reduce(state, action, context).newState
                        },
                        onLeave = {},
                        privacyEpoch = privacyEpoch,
                        modifier = Modifier.size(400.dp, 820.dp),
                    )
                }
            }
        }

        onNodeWithContentDescription(
            "Confirm that you are ${detective.displayName} and continue to the private reveal.",
        ).performScrollTo().performClick()
        onNodeWithText("Reveal").performScrollTo().performClick()
        onNodeWithText(target.displayName).performScrollTo().performClick()
        onNodeWithText("Submit inspection").performScrollTo().performClick()

        // Detective sees result immediately while screen is still unlocked (no second handoff).
        onAllNodesWithText("Keep this to yourself. Use it during the next discussion.", useUnmergedTree = true)
            .assertCountEquals(1)
        assertTrue(submitted.single() is MafiaAction.SubmitDetectiveInspect)

        // Bumping privacyEpoch re-covers with neutral Night eyebrow (never "Detective · inspection").
        runOnIdle { privacyEpoch += 1L }
        onNodeWithContentDescription(
            "Confirm that you are ${detective.displayName} and continue to the private reveal.",
        ).performScrollTo().performClick()
        onAllNodesWithText("NIGHT", ignoreCase = true, useUnmergedTree = true).assertCountEquals(1)
        onAllNodesWithText("Detective · inspection", ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)

        onNodeWithText("Reveal").performScrollTo().performClick()
        onNodeWithText("Got it — hide screen").performScrollTo().performClick()
        val hideLine = pendingNightPlayers(state, state.phase as MafiaPhase.Night)
            .firstOrNull()
            ?.let { "Pass the device to ${it.displayName.asBidiArgument()}" }
            ?: "Hide the screen"
        onNodeWithText(hideLine).performScrollTo().performClick()

        assertEquals(MafiaAction.AcknowledgeDetectiveResult(detective.id), submitted.last())
    }

    private fun nightState(): MafiaState {
        val players = (0 until 7).map { index ->
            Player(PlayerId("p$index"), "Player $index", seat = index)
        }
        var state = MafiaDefinition(Json).createInitialState(
            SessionConfig(
                sessionId = SessionId("pass-privacy"),
                caseId = CaseId("default"),
                modeId = MafiaIds.ClassicModeId,
                players = players,
                randomSeed = 91L,
            ),
        )
        state = MafiaReducer.reduce(state, MafiaAction.StartGame, context).newState
        players.forEach { player ->
            state = MafiaReducer.reduce(state, MafiaAction.AcknowledgeRoleViewed(player.id), context).newState
        }
        return MafiaReducer.reduce(state, MafiaAction.AdvanceFromRoleAssignment, context).newState
    }

    private fun nightStateWithDetectiveFirst(): MafiaState {
        var state = nightState()
        val phase = state.phase as MafiaPhase.Night
        val pending = pendingNightPlayers(state, phase)
        for (player in pending) {
            val role = state.privatePerPlayer.getValue(player.id).role
            if (role == Role.Detective) break
            val action = when (role) {
                Role.Mafia -> MafiaAction.SubmitMafiaKillVote(player.id, null)
                Role.Doctor -> MafiaAction.SubmitDoctorProtect(player.id, null)
                Role.Civilian -> MafiaAction.SubmitCivilianSuspicion(player.id, null)
                Role.Detective -> error("Unreachable")
            }
            state = MafiaReducer.reduce(state, action, context).newState
        }
        return state
    }
}
