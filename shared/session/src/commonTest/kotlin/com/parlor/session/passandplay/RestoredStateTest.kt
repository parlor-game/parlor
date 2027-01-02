package com.parlor.session.passandplay

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.time.FakeClock
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.projection.HostProjection
import com.parlor.engine.projection.PrivateProjection
import com.parlor.engine.projection.ProjectionPolicy
import com.parlor.engine.projection.PublicProjection
import com.parlor.engine.reducer.DefaultReducerContext
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.engine.testing.fakes.RoundRobinAnnounceGame
import com.parlor.engine.testing.fakes.RrAction
import com.parlor.engine.testing.fakes.RrEvent
import com.parlor.engine.testing.fakes.RrPhase
import com.parlor.engine.testing.fakes.RrState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Phase 6.2 contract: `PassAndPlaySessionController` accepts an optional
 * `restoredState`. When provided, the controller starts at that state instead
 * of `definition.createInitialState(config)` — the foundation of resume.
 */
class RestoredStateTest {

    private fun fakeConfig() = SessionConfig(
        sessionId = SessionId("resumed"),
        caseId = CaseId("none"),
        modeId = ModeId("round-robin"),
        players = listOf(
            Player(PlayerId("p1"), "Alice", seat = 0),
            Player(PlayerId("p2"), "Bob", seat = 1),
            Player(PlayerId("p3"), "Cara", seat = 2),
        ),
        randomSeed = 42L,
    )

    private fun reducerCtx() = DefaultReducerContext(
        clock = FakeClock(Instant.fromEpochSeconds(1_700_000_000)),
        random = RandomSource.seeded(42),
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun null_restoredState_starts_at_initial_state() = runTest {
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val game = RoundRobinAnnounceGame()
        val config = fakeConfig()
        val controller = PassAndPlaySessionController(game, config, reducerCtx(), controllerScope)

        // Default state: Announcing(seat = 0), nobody has announced.
        val state = controller.publicState.value.state
        assertThat(state.phase).isInstanceOf(RrPhase.Announcing::class)
        assertThat((state.phase as RrPhase.Announcing).currentSeat).isEqualTo(0)
        assertThat(state.announcedBy).isEqualTo(emptyList())
        controller.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun restoredState_boots_controller_at_provided_state() = runTest {
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val game = RoundRobinAnnounceGame()
        val config = fakeConfig()

        // A mid-game state: two players have already announced; expected next
        // seat is 2 (Cara).
        val midState = RrState(
            phase = RrPhase.Announcing(currentSeat = 2),
            players = config.players,
            announcedBy = listOf(PlayerId("p1"), PlayerId("p2")),
        )

        val controller = PassAndPlaySessionController(
            definition = game,
            config = config,
            reducerContext = reducerCtx(),
            scope = controllerScope,
            restoredState = midState,
        )

        // Boot state is exactly the restored state (not the default).
        assertThat(controller.publicState.value.state).isEqualTo(midState)

        // Submitting the *current* expected action advances correctly, proving
        // the reducer sees the restored state — not a fresh one.
        controller.submit(RrAction.Announce(PlayerId("p3")))
        val finalState = controller.publicState.value.state
        assertThat(finalState.phase).isInstanceOf(RrPhase.Finished::class)
        assertThat(finalState.announcedBy).isEqualTo(
            listOf(PlayerId("p1"), PlayerId("p2"), PlayerId("p3")),
        )
        controller.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun current_state_and_derived_projection_flows_observe_the_committed_reduction_synchronously() = runTest {
        val controllerJob = SupervisorJob()
        val controllerScope = CoroutineScope(StandardTestDispatcher(testScheduler) + controllerJob)
        val controller = PassAndPlaySessionController(
            RoundRobinAnnounceGame(),
            fakeConfig(),
            reducerCtx(),
            controllerScope,
        )

        // Derived projection StateFlows launch zero background coroutines.
        assertFalse(controllerJob.children.any())

        val applied = controller.submit(RrAction.Announce(PlayerId("p1")))

        assertThat((applied as com.parlor.core.result.Result.Success).data.stateChanged).isEqualTo(true)
        assertThat(controller.currentState().announcedBy).isEqualTo(listOf(PlayerId("p1")))
        assertThat(controller.hostState.value.state.announcedBy).isEqualTo(listOf(PlayerId("p1")))
        assertThat(controller.publicState.value.state.announcedBy).isEqualTo(listOf(PlayerId("p1")))
        assertThat(controller.privateStateFor(PlayerId("p1")).value.state.announcedBy)
            .isEqualTo(listOf(PlayerId("p1")))

        runCurrent()
        assertThat(controller.hostState.value.state.announcedBy).isEqualTo(listOf(PlayerId("p1")))
        controller.close()
        controllerJob.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun derived_projection_flows_compute_lazily_and_memoize_per_canonical_state() = runTest {
        val publicCalls = mutableListOf<RrState>()
        val privateCalls = mutableMapOf<PlayerId, Int>()
        val delegate = RoundRobinAnnounceGame()
        val countingGame = object : GameDefinition<RrState, RrAction, RrEvent> by delegate {
            override fun projectionPolicy(): ProjectionPolicy<RrState> {
                val base = delegate.projectionPolicy()
                return object : ProjectionPolicy<RrState> {
                    override fun toPublic(state: RrState): PublicProjection<RrState> {
                        publicCalls += state
                        return base.toPublic(state)
                    }

                    override fun toPlayer(state: RrState, playerId: PlayerId): PrivateProjection<RrState> {
                        privateCalls[playerId] = (privateCalls[playerId] ?: 0) + 1
                        return base.toPlayer(state, playerId)
                    }

                    override fun toHost(state: RrState): HostProjection<RrState> = base.toHost(state)
                }
            }
        }
        val controller = PassAndPlaySessionController(
            countingGame,
            fakeConfig(),
            reducerCtx(),
            CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        // Constructing the controller performs zero eager projections.
        assertEquals(0, publicCalls.size)
        assertTrue(privateCalls.isEmpty())

        // Repeated reads on the same canonical state compute once (memoized by reference).
        val firstPublic = controller.publicState.value
        val secondPublic = controller.publicState.value
        assertEquals(firstPublic, secondPublic)
        assertEquals(1, publicCalls.size)

        // Unread players never run toPlayer even after actions mutate state.
        controller.submit(RrAction.Announce(PlayerId("p1")))
        assertEquals(1, publicCalls.size)
        assertTrue(privateCalls.isEmpty())

        val p1Flow = controller.privateStateFor(PlayerId("p1"))
        p1Flow.value
        p1Flow.value
        assertEquals(1, privateCalls[PlayerId("p1")])
        assertEquals(null, privateCalls[PlayerId("p2")])
        assertEquals(null, privateCalls[PlayerId("p3")])
        controller.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun cancellation_during_non_cancellable_publish_completion_still_commits_terminal_state() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var recordedState: RrState? = null
        val config = fakeConfig()
        val almostDone = RrState(
            phase = RrPhase.Announcing(currentSeat = 2),
            players = config.players,
            announcedBy = listOf(PlayerId("p1"), PlayerId("p2")),
        )
        val controller = PassAndPlaySessionController(
            definition = RoundRobinAnnounceGame(),
            config = config,
            reducerContext = reducerCtx(),
            scope = backgroundScope,
            restoredState = almostDone,
            publishCompletion = { next ->
                if (next.phase is RrPhase.Finished) {
                    withContext(NonCancellable) {
                        entered.complete(Unit)
                        release.await()
                        recordedState = next
                    }
                }
            },
        )

        val submitting = launch { controller.submit(RrAction.Announce(PlayerId("p3"))) }
        entered.await()
        submitting.cancel()
        release.complete(Unit)
        submitting.join()

        assertTrue(submitting.isCancelled)
        assertThat(requireNotNull(recordedState).phase).isInstanceOf(RrPhase.Finished::class)
        assertThat(controller.currentState().phase).isInstanceOf(RrPhase.Finished::class)
        assertThat(controller.publicState.value.state.phase).isInstanceOf(RrPhase.Finished::class)
        controller.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun submit_receipt_distinguishes_committed_mutation_from_reducer_no_op() = runTest {
        val controllerScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val controller = PassAndPlaySessionController(
            RoundRobinAnnounceGame(),
            fakeConfig(),
            reducerCtx(),
            controllerScope,
        )

        val first = controller.submit(RrAction.Announce(PlayerId("p1")))
        val duplicate = controller.submit(RrAction.Announce(PlayerId("p1")))

        assertThat((first as com.parlor.core.result.Result.Success).data.stateChanged).isEqualTo(true)
        assertThat((duplicate as com.parlor.core.result.Result.Success).data.stateChanged).isEqualTo(false)
        controller.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun unknown_player_cannot_create_an_unbounded_private_projection() = runTest {
        val controller = PassAndPlaySessionController(
            RoundRobinAnnounceGame(),
            fakeConfig(),
            reducerCtx(),
            CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        assertFailsWith<IllegalArgumentException> {
            controller.privateStateFor(PlayerId("not-in-session"))
        }
        controller.close()
    }
}
