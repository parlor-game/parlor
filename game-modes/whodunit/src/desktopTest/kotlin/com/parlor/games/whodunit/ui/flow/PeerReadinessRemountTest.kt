package com.parlor.games.whodunit.ui.flow

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.time.FakeClock
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.projection.WhodunitProjectionPolicy
import com.parlor.games.whodunit.domain.reducer.WhodunitReducer
import com.parlor.games.whodunit.domain.reducer.WhodunitReducerContext
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.domain.state.WhodunitStateValidator
import com.parlor.games.whodunit.testing.whodunitPeerCaseForTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Real peer router with explicit host-only reductions and seated projections.
 * The cover deliberately removes the router for a frame before delivering an
 * authoritative snapshot. This tests Compose ownership, not transport.
 */
@OptIn(ExperimentalTestApi::class)
class PeerReadinessRemountTest {
    @Test
    fun introAcknowledgementDoesNotRepeatAfterCommandCoverRemount() =
        verifyCommandCoverRemount(WhodunitPhase.PublicIntro)

    @Test
    fun briefingAcknowledgementDoesNotRepeatAfterCommandCoverRemount() =
        verifyCommandCoverRemount(WhodunitPhase.RulesBriefing)

    @Test
    fun acknowledgedIntroSurvivesUiRecreationAndDisconnectPause() =
        verifyAcknowledgedPauseReturn(WhodunitPhase.PublicIntro)

    @Test
    fun acknowledgedBriefingSurvivesUiRecreationAndDisconnectPause() =
        verifyAcknowledgedPauseReturn(WhodunitPhase.RulesBriefing)

    @Test
    fun unlockedDossierSurvivesCommandCoverRemountWithoutReturningToHandoff() = runComposeUiTest {
        val fixture = Fixture(WhodunitPhase.RulesBriefing)
        fixture.advanceHostToCharacterReveal()
        fixture.publishSnapshot()
        setContent { PeerContent(fixture) }

        runOnIdle {
            fixture.routerVisible = false
            fixture.hostAction(
                WhodunitAction.StartCharacterReveal(
                    fixture.selfId,
                    fixture.hostState.public.roleAssignmentGeneration,
                ),
            )
            fixture.publishSnapshot()
        }
        onNodeWithTag(COVER_TAG).assertExists()
        runOnIdle { fixture.routerVisible = true }
        onNodeWithContentDescription("Hide the dossier and pass the phone.").assertExists()
    }

    @Test
    fun delayedUnlockedDossierAfterCommandCoverRemountAdvancesFromHandoff() = runComposeUiTest {
        val fixture = Fixture(WhodunitPhase.RulesBriefing)
        fixture.advanceHostToCharacterReveal()
        fixture.publishSnapshot()
        setContent { PeerContent(fixture) }

        runOnIdle { fixture.routerVisible = false }
        onNodeWithTag(COVER_TAG).assertExists()
        runOnIdle { fixture.routerVisible = true }
        runOnIdle {
            fixture.hostAction(
                WhodunitAction.StartCharacterReveal(
                    fixture.selfId,
                    fixture.hostState.public.roleAssignmentGeneration,
                ),
            )
            fixture.publishSnapshot()
        }
        onNodeWithContentDescription("Hide the dossier and pass the phone.").assertExists()
    }

    @Test
    fun replayInTheSameRenderedPhaseAcknowledgesTheNewGeneration() = runComposeUiTest {
        val fixture = Fixture(WhodunitPhase.PublicIntro)
        fixture.hostAction(fixture.ownAcknowledgement)
        fixture.publishSnapshot()
        setContent { PeerContent(fixture) }

        runOnIdle { assertTrue(fixture.outgoing.isEmpty()) }
        runOnIdle {
            fixture.hostAction(WhodunitAction.EndGameEarly(withReveal = false))
            fixture.hostAction(WhodunitAction.BeginReplay)
            fixture.publishSnapshot()
        }
        runOnIdle { assertEquals(listOf(fixture.ownAcknowledgement), fixture.outgoing) }
    }

    @Test
    fun unrelatedBriefingUpdatesDoNotResendWhileAuthorityHasNotResponded() = runComposeUiTest {
        val fixture = Fixture(WhodunitPhase.RulesBriefing)
        setContent { PeerContent(fixture) }

        runOnIdle { assertEquals(listOf(fixture.ownAcknowledgement), fixture.outgoing) }
        for (card in 1..3) {
            runOnIdle {
                fixture.hostAction(WhodunitAction.AdvanceBriefingCard(card))
                fixture.publishSnapshot()
            }
            runOnIdle { assertEquals(listOf(fixture.ownAcknowledgement), fixture.outgoing) }
        }
    }

    @Test
    fun rejectionWithoutHostAcknowledgementDoesNotCreateOptimisticReadiness() = runComposeUiTest {
        val fixture = Fixture(WhodunitPhase.PublicIntro)
        setContent { PeerContent(fixture) }

        runOnIdle { assertEquals(listOf(fixture.ownAcknowledgement), fixture.outgoing) }
        runOnIdle { fixture.routerVisible = false }
        onNodeWithTag(COVER_TAG).assertExists()
        runOnIdle {
            fixture.publishSnapshot()
            fixture.routerVisible = true
        }
        runOnIdle { assertEquals(List(2) { fixture.ownAcknowledgement }, fixture.outgoing) }

        runOnIdle { fixture.routerVisible = false }
        onNodeWithTag(COVER_TAG).assertExists()
        runOnIdle {
            fixture.hostAction(fixture.ownAcknowledgement)
            fixture.publishSnapshot()
            fixture.routerVisible = true
        }
        runOnIdle { assertEquals(List(2) { fixture.ownAcknowledgement }, fixture.outgoing) }
    }

    private fun verifyCommandCoverRemount(phase: WhodunitPhase) = runComposeUiTest {
        val fixture = Fixture(phase)
        fixture.hostAction(fixture.acknowledgementFor(fixture.otherId))
        fixture.publishSnapshot()
        setContent { PeerContent(fixture) }

        runOnIdle {
            assertEquals(listOf(fixture.ownAcknowledgement), fixture.outgoing)
            assertFalse(fixture.selfIsReady())
            val own = fixture.renderedState
            assertEquals(setOf(fixture.selfId), own.privatePerPlayer.keys)
            assertTrue(own.hostOnly.seatToCharacter.isEmpty())
            assertEquals(0L, own.hostOnly.randomSeed)
        }
        runOnIdle { fixture.routerVisible = false }
        onNodeWithTag(COVER_TAG).assertExists()
        mainClock.advanceTimeBy(160)
        runOnIdle {
            assertEquals(listOf(fixture.ownAcknowledgement), fixture.outgoing)
            fixture.hostAction(fixture.ownAcknowledgement)
            fixture.publishSnapshot()
            fixture.routerVisible = true
        }
        repeat(3) {
            runOnIdle { assertEquals(listOf(fixture.ownAcknowledgement), fixture.outgoing) }
            runOnIdle { fixture.routerVisible = false }
            onNodeWithTag(COVER_TAG).assertExists()
            runOnIdle { fixture.routerVisible = true }
        }
        runOnIdle {
            assertTrue(fixture.selfIsReady())
            assertEquals(listOf(fixture.ownAcknowledgement), fixture.outgoing)
        }
    }

    private fun verifyAcknowledgedPauseReturn(phase: WhodunitPhase) = runComposeUiTest {
        val fixture = Fixture(phase)
        fixture.hostAction(fixture.ownAcknowledgement)
        fixture.publishSnapshot()
        setContent { PeerContent(fixture) }

        runOnIdle { assertTrue(fixture.outgoing.isEmpty()) }
        runOnIdle {
            fixture.routerVisible = false
            fixture.hostAction(WhodunitAction.MarkPlayerDisconnected(fixture.otherId))
            fixture.publishSnapshot()
            assertTrue(fixture.hostState.public.paused)
        }
        onNodeWithTag(COVER_TAG).assertExists()
        runOnIdle {
            fixture.hostAction(WhodunitAction.MarkPlayerReconnected(fixture.otherId))
            fixture.hostAction(WhodunitAction.Resume)
            fixture.publishSnapshot()
            fixture.routerVisible = true
        }
        runOnIdle {
            assertFalse(fixture.hostState.public.paused)
            assertTrue(fixture.outgoing.isEmpty())
        }
    }

    @Composable
    private fun PeerContent(fixture: Fixture) {
        ProvideAppLanguage(AppLanguage.English) {
            ParlorTheme(reducedMotion = true) {
                if (fixture.routerVisible) {
                    PeerPhaseRouter(
                        viewer = fixture.viewer,
                        state = fixture.renderedState,
                        payload = fixture.case.payload,
                        onAction = { action -> fixture.outgoing += action },
                    )
                } else {
                    Text("Command or pause cover", Modifier.testTag(COVER_TAG))
                }
            }
        }
    }

    /** A validated synthetic four-seat Classic case, not bundled four-seat content. */
    private class Fixture(phase: WhodunitPhase) {
        val case = whodunitPeerCaseForTest("peer-readiness")
        val players = (1..4).map { Player(PlayerId("p$it"), "Player $it", it - 1) }
        val selfId = players[1].id
        val otherId = players[0].id
        val viewer = WhodunitViewer.MultiDevice(selfPlayerId = selfId, isHost = false)
        private val context = WhodunitReducerContext(
            FakeClock(Instant.fromEpochMilliseconds(0)),
            RandomSource.seeded(SEED),
            case,
        )
        var hostState = initialState(phase)
            private set
        val outgoing = mutableListOf<WhodunitAction>()
        var renderedState by mutableStateOf(WhodunitProjectionPolicy.toPlayer(hostState, selfId).state)
            private set
        var routerVisible by mutableStateOf(true)
        val ownAcknowledgement: WhodunitAction get() = acknowledgementFor(selfId)

        fun acknowledgementFor(playerId: PlayerId): WhodunitAction = when (hostState.phase) {
            WhodunitPhase.PublicIntro -> WhodunitAction.AcknowledgeIntro(playerId)
            WhodunitPhase.RulesBriefing -> WhodunitAction.AcknowledgeBriefing(playerId)
            else -> error("Fixture must be in a readiness phase")
        }

        fun selfIsReady(): Boolean = when (hostState.phase) {
            WhodunitPhase.PublicIntro -> selfId in hostState.public.introAcknowledged
            WhodunitPhase.RulesBriefing -> selfId in hostState.public.briefingReady
            else -> error("Fixture must be in a readiness phase")
        }

        fun hostAction(action: WhodunitAction) {
            hostState = reduce(hostState, action)
        }

        fun advanceHostToCharacterReveal() {
            players.forEach { hostAction(WhodunitAction.AcknowledgeBriefing(it.id)) }
            while (hostState.phase == WhodunitPhase.RulesBriefing) {
                hostAction(WhodunitAction.AdvanceBriefingCard(hostState.public.briefingCardIndex + 1))
            }
            assertTrue(hostState.phase is WhodunitPhase.CharacterReveal)
        }

        fun publishSnapshot() {
            val public = WhodunitProjectionPolicy.toPublic(hostState)
            val own = WhodunitProjectionPolicy.toPlayer(hostState, selfId)
            assertTrue(
                WhodunitStateValidator.isValidPeerProjectionForCase(
                    public.state,
                    own.state.privatePerPlayer[selfId],
                    selfId,
                    case,
                ),
            )
            renderedState = own.state
        }

        private fun initialState(phase: WhodunitPhase): WhodunitState {
            var state = WhodunitDefinition(Json { encodeDefaults = true }).createInitialState(
                SessionConfig(
                    SessionId("peer-readiness"),
                    CaseId(case.envelope.caseId),
                    WhodunitIds.ClassicVoteModeId,
                    players,
                    SEED,
                ),
            )
            state = reduce(state, WhodunitAction.AssignRoles(SEED))
            if (phase == WhodunitPhase.RulesBriefing) {
                players.forEach { state = reduce(state, WhodunitAction.AcknowledgeIntro(it.id)) }
                state = reduce(state, WhodunitAction.AdvanceFromIntro)
            }
            assertEquals(phase, state.phase)
            return state
        }

        private fun reduce(state: WhodunitState, action: WhodunitAction): WhodunitState =
            WhodunitReducer.reduce(state, action, context).newState.also {
                WhodunitStateValidator.requireValidForCase(it, case)
            }
    }

    private companion object {
        const val COVER_TAG = "peer-readiness-cover"
        const val SEED = 73L
    }
}
