package com.parlor.app.shell.game.sdk

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.shell.game.GameEntryMode
import com.parlor.app.shell.game.multiplayer.HostedGameBridge
import com.parlor.app.shell.game.multiplayer.HostedGameRuntime
import com.parlor.app.shell.game.multiplayer.MultiplayerGameSpec
import com.parlor.app.shell.game.multiplayer.RecordingGameHostRoom
import com.parlor.app.shell.game.multiplayer.RecordingGamePeerRoom
import com.parlor.app.shell.game.multiplayer.acceptsStart
import com.parlor.app.shell.game.multiplayer.gameHostId
import com.parlor.app.shell.game.multiplayer.gamePlayers
import com.parlor.content.pack.ContentPack
import com.parlor.content.pack.ContentPackMetadata
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.localization.UiText
import com.parlor.core.random.RandomSource
import com.parlor.core.result.Result
import com.parlor.core.time.DurationRange
import com.parlor.core.time.FakeClock
import com.parlor.core.versioning.SemVer
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.definition.GameMetadata
import com.parlor.engine.definition.GameMode
import com.parlor.engine.event.GameEvent
import com.parlor.engine.phase.GamePhase
import com.parlor.engine.projection.HostProjection
import com.parlor.engine.projection.PrivateProjection
import com.parlor.engine.projection.ProjectionPolicy
import com.parlor.engine.projection.PublicProjection
import com.parlor.engine.reducer.DefaultReducerContext
import com.parlor.engine.reducer.GameReducer
import com.parlor.engine.reducer.ReducerContext
import com.parlor.engine.reducer.Reduction
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.room.SendTarget
import com.parlor.networking.testing.InMemoryPeerRoom
import com.parlor.networking.testing.InMemoryRoomBus
import com.parlor.sdk.host.GameVisibilityState
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameContentIdentity
import com.parlor.sdk.multiplayer.GamePendingAck
import com.parlor.sdk.multiplayer.GameReadinessPolicy
import com.parlor.session.multidevice.HostStartGateState
import com.parlor.session.multidevice.PlayerSnapshotPayload
import com.parlor.session.multidevice.ValidatedSessionStart
import com.parlor.session.multidevice.awaitAuthoritativeSessionStart
import com.parlor.session.passandplay.PassAndPlaySessionController
import com.parlor.storage.content.InMemoryContentHistoryStore
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SdkHostRuntimeTest {
    @Test
    fun sdk_host_services_keeps_case_catalog_lazy_and_maps_visibility_and_pack_history() = runTest {
        var caseCatalogConstructed = false
        val coordinator = AppLifecycleCoordinator(onTransportForegrounded = {}, onTransportBackgrounded = {})
        val history = InMemoryContentHistoryStore()
        val host = SdkHostServicesImpl(
            clock = FakeClock(Instant.fromEpochSeconds(10)),
            lifecycleProvider = { coordinator },
            history = history,
            caseRepositoryProvider = {
                caseCatalogConstructed = true
                error("must not be invoked eagerly")
            },
        )
        assertFalse(caseCatalogConstructed)

        coordinator.notifyActive()
        assertEquals(
            GameVisibilityState(isForeground = true, privateContentCovered = false, privacyEpoch = 0L),
            host.visibility.value,
        )
        coordinator.notifyInactive()
        assertEquals(
            GameVisibilityState(isForeground = true, privateContentCovered = true, privacyEpoch = 1L),
            host.visibility.value,
        )
        coordinator.notifyBackgrounded()
        assertEquals(
            GameVisibilityState(isForeground = false, privateContentCovered = true, privacyEpoch = 2L),
            host.visibility.value,
        )

        val pack = ContentPack(
            metadata = ContentPackMetadata(
                id = "starter",
                version = 1,
                gameId = GameId("synthetic-sdk-game"),
                gameVersions = 1..1,
                locales = setOf("en"),
                itemCount = 2,
            ),
            itemIds = listOf("item-one", "item-two"),
        )
        assertTrue(host.contentPacks.record(pack, "item-one"))
        assertEquals(setOf("item-one"), host.contentPacks.used(pack))
        assertEquals(setOf(0), host.contentPacks.usedOrdinals(pack))
        assertTrue(host.contentPacks.reset(pack))
        assertEquals(emptySet(), host.contentPacks.used(pack))
        assertFalse(caseCatalogConstructed)
    }

    @Test
    fun readiness_policy_adapter_respects_is_gated_action_and_skips_individual_acks() {
        val p1 = PlayerId("p1")
        val p2 = PlayerId("p2")
        val policy = object : GameReadinessPolicy<SdkTestState, SdkTestAction> {
            override fun pendingAck(state: SdkTestState): GamePendingAck? =
                if (!state.started) GamePendingAck("intro", setOf(p1, p2), autoInLocalMode = true) else null

            override fun ackAction(playerId: PlayerId, ack: GamePendingAck): SdkTestAction =
                SdkTestAction.Ack(playerId)

            override fun isGatedAction(state: SdkTestState, action: SdkTestAction): Boolean =
                action is SdkTestAction.Advance
        }
        val gate = policy.asPartyReadinessGate()
        val state = SdkTestState(players = gamePlayers(2))

        val pendingForAdvance = gate.pendingAcks(state, SdkTestAction.Advance)
        assertEquals(listOf(SdkTestAction.Ack(p1), SdkTestAction.Ack(p2)), pendingForAdvance.map { it.ackAction })
        assertEquals(emptyList(), gate.pendingAcks(state, SdkTestAction.Pause))
        assertEquals(emptyList(), gate.pendingAcks(state, SdkTestAction.Ack(p1)))
        assertEquals(emptyList(), gate.pendingAcks(state.copy(started = true), SdkTestAction.Advance))
    }

    @Test
    fun abort_on_grace_expiry_infers_without_specifying_state_type() {
        val policy: DisconnectedSeatPolicy<SdkTestState, SdkTestAction> =
            DisconnectedSeatPolicy.AbortOnGraceExpiry(SdkTestAction.Advance)
        val abortPolicy = assertIs<DisconnectedSeatPolicy.AbortOnGraceExpiry<SdkTestAction>>(policy)
        assertEquals(SdkTestAction.Advance, abortPolicy.abortAction)
        assertFalse(policy.canContinue(SdkTestState(players = gamePlayers(2)), PlayerId("p1")))
    }

    @Test
    fun request_continue_without_runs_on_bridge_scope_and_deduplicates_in_flight_requests() = runTest {
        val players = gamePlayers(3)
        val spec = SyntheticSdkSpec()
        val bus = InMemoryRoomBus()
        val room = RecordingGameHostRoom(bus, players) { _, _ -> }
        val config = SessionConfig(SessionId("sdk-continue-test"), spec.defaultCaseId, spec.modeId, players, 11L)
        val controller = PassAndPlaySessionController(
            definition = spec.definition,
            config = config,
            reducerContext = DefaultReducerContext(FakeClock(Instant.fromEpochSeconds(0)), RandomSource.seeded(11L)),
            scope = backgroundScope,
        )
        val bridge = HostedGameBridge(
            spec = spec,
            controller = controller,
            room = room,
            players = players,
            scope = backgroundScope,
            rejoinGraceMs = 5_000L,
            heartbeatIntervalMs = 0L,
            requireStartHandshake = false,
            sessionIdGenerator = { config.sessionId.raw },
        )
        try {
            runCurrent()
            val bob = players[1].id
            bus.emitPeerLeft(bob, "Player 1")
            runCurrent()
            assertFalse(bridge.readyForAutomaticHostActions.value)
            assertEquals(setOf(bob), controller.currentState().disconnected)

            bridge.requestContinueWithout(bob)
            bridge.requestContinueWithout(bob)
            assertEquals(setOf(bob), bridge.continueWithoutInFlight.value)
            runCurrent()

            assertEquals(emptySet(), bridge.continueWithoutInFlight.value)
            assertEquals(listOf(bob), room.retired)
            assertEquals(setOf(bob), controller.currentState().dropped)
            assertTrue(controller.currentState().disconnected.isEmpty())
            assertTrue(bridge.readyForAutomaticHostActions.value)
        } finally {
            bridge.close()
            controller.close()
        }
    }

    @Test
    fun hosted_runtime_terminates_bridge_when_start_action_is_noop() = runTest {
        val players = gamePlayers(2)
        val peer = players[1]
        val spec = SyntheticSdkSpec(noopStartAction = true)
        val bus = InMemoryRoomBus()
        val peerInbox = Channel<HostMessage>(64)
        bus.registerPeer(peer.id)
        val room = RecordingGameHostRoom(bus, players) { target, message ->
            if (target == SendTarget.Broadcast || target == SendTarget.Direct(peer.id)) {
                peerInbox.trySend(message)
            }
        }
        val peerRoom = RecordingGamePeerRoom(
            InMemoryPeerRoom(bus, peer.id, peer.displayName, gameHostId),
            peerInbox.receiveAsFlow(),
        )
        val peerStart = backgroundScope.async {
            awaitAuthoritativeSessionStart(peerRoom, spec.definition.id, spec.version, deadlineMs = 500L) { offer, _ ->
                spec.acceptsStart(offer, peerRoom)
            }
        }
        val runtime = HostedGameRuntime.create(
            spec = spec,
            clock = FakeClock(Instant.fromEpochSeconds(0)),
            players = players,
            seed = 19L,
            caseId = spec.defaultCaseId,
            room = room,
            scope = backgroundScope,
        )
        try {
            runCurrent()
            assertIs<Result.Success<ValidatedSessionStart>>(peerStart.await())
            assertIs<HostStartGateState.Failed>(runtime.startGate.value)
            assertEquals(SessionEndReason.Cancelled, runtime.bridge.terminalReason.value)
        } finally {
            runtime.close()
            peerInbox.close()
        }
    }

    @Test
    fun continue_without_and_room_lifecycle_actions_work_in_hosted_bridge() = runTest {
        val players = gamePlayers(3)
        val spec = SyntheticSdkSpec()
        val bus = InMemoryRoomBus()
        val room = RecordingGameHostRoom(bus, players) { _, _ -> }
        val config = SessionConfig(SessionId("sdk-bridge-test"), spec.defaultCaseId, spec.modeId, players, 7L)
        val controller = PassAndPlaySessionController(
            definition = spec.definition,
            config = config,
            reducerContext = DefaultReducerContext(FakeClock(Instant.fromEpochSeconds(0)), RandomSource.seeded(7L)),
            scope = backgroundScope,
        )
        val bridge = HostedGameBridge(
            spec = spec,
            controller = controller,
            room = room,
            players = players,
            scope = backgroundScope,
            rejoinGraceMs = 100L,
            heartbeatIntervalMs = 0L,
            requireStartHandshake = false,
            sessionIdGenerator = { config.sessionId.raw },
        )
        try {
            runCurrent()
            room.lifecycleState.value = RoomLifecycleState.Suspended(60_000L)
            runCurrent()
            assertTrue(controller.currentState().paused)

            room.lifecycleState.value = RoomLifecycleState.Active
            runCurrent()
            assertFalse(controller.currentState().paused)

            val bob = players[1].id
            bus.emitPeerLeft(bob, "Player 1")
            runCurrent()
            assertEquals(setOf(bob), controller.currentState().disconnected)

            advanceTimeBy(101L)
            runCurrent()
            assertEquals(listOf(bob), room.retired)
            assertEquals(setOf(bob), controller.currentState().dropped)
            assertTrue(controller.currentState().disconnected.isEmpty())
            assertEquals(null, bridge.terminalReason.value)
        } finally {
            bridge.close()
            controller.close()
        }
    }

    @Test
    fun hosted_runtime_runs_content_identity_start_action_and_automatic_progression() = runTest {
        val players = gamePlayers(2)
        val peer = players[1]
        val expectedDigest = "a".repeat(64)
        val spec = SyntheticSdkSpec(
            contentIdentity = GameContentIdentity(caseVersion = SemVer(1, 0, 2), caseDigest = expectedDigest),
            enableAutoProgression = true,
        )
        val bus = InMemoryRoomBus()
        val peerInbox = Channel<HostMessage>(64)
        bus.registerPeer(peer.id)
        val room = RecordingGameHostRoom(bus, players) { target, message ->
            if (target == SendTarget.Broadcast || target == SendTarget.Direct(peer.id)) {
                peerInbox.trySend(message)
            }
        }
        val peerRoom = RecordingGamePeerRoom(
            InMemoryPeerRoom(bus, peer.id, peer.displayName, gameHostId),
            peerInbox.receiveAsFlow(),
        )
        val peerStart = backgroundScope.async {
            awaitAuthoritativeSessionStart(peerRoom, spec.definition.id, spec.version, deadlineMs = 500L) { offer, _ ->
                spec.acceptsStart(offer, peerRoom)
            }
        }
        val runtime = HostedGameRuntime.create(
            spec = spec,
            clock = FakeClock(Instant.fromEpochSeconds(0)),
            players = players,
            seed = 99L,
            caseId = spec.defaultCaseId,
            room = room,
            scope = backgroundScope,
        )
        try {
            runCurrent()
            val started = assertIs<Result.Success<ValidatedSessionStart>>(peerStart.await()).data
            assertEquals("1.0.2", started.offer.caseVersion)
            assertEquals(expectedDigest, started.offer.caseDigest)
            assertEquals(HostStartGateState.Started, runtime.startGate.value)
            val canonical = checkNotNull(runtime.session.canonicalState).value
            assertTrue(canonical.started)
            assertTrue(canonical.autoAdvanced)
            assertEquals(99L, canonical.startSeed)
        } finally {
            runtime.close()
            peerInbox.close()
        }
    }

    @Test
    fun rejoin_retries_after_incomplete_rejoin_completion() = runTest {
        val players = gamePlayers(3)
        val spec = SyntheticSdkSpec(failReconnectAttempts = 1)
        val bus = InMemoryRoomBus()
        val room = RecordingGameHostRoom(bus, players) { _, _ -> }
        val config = SessionConfig(SessionId("sdk-rejoin-retry-test"), spec.defaultCaseId, spec.modeId, players, 23L)
        val controller = PassAndPlaySessionController(
            definition = spec.definition,
            config = config,
            reducerContext = DefaultReducerContext(FakeClock(Instant.fromEpochSeconds(0)), RandomSource.seeded(23L)),
            scope = backgroundScope,
        )
        val bridge = HostedGameBridge(
            spec = spec,
            controller = controller,
            room = room,
            players = players,
            scope = backgroundScope,
            rejoinGraceMs = 5_000L,
            heartbeatIntervalMs = 0L,
            startRetryMs = 10L,
            startMaxRetryMs = 50L,
            startDeadlineMs = 500L,
            requireStartHandshake = false,
            sessionIdGenerator = { config.sessionId.raw },
        )
        try {
            runCurrent()
            val bob = players[1].id
            bus.emitPeerLeft(bob, "Player 1")
            runCurrent()
            assertFalse(bridge.readyForAutomaticHostActions.value)
            assertEquals(setOf(bob), controller.currentState().disconnected)

            bus.emitPeerReconnected(bob, "Player 1")
            runCurrent()
            assertFalse(bridge.readyForAutomaticHostActions.value)
            assertEquals(setOf(bob), controller.currentState().disconnected)

            advanceTimeBy(51L)
            runCurrent()
            assertTrue(bridge.readyForAutomaticHostActions.value)
            assertTrue(controller.currentState().disconnected.isEmpty())
        } finally {
            bridge.close()
            controller.close()
        }
    }

    @Test
    fun sdk_binding_exposes_expected_capabilities_and_multiplayer_contract() {
        val domino = dominoTestBinding()
        assertEquals(setOf(GameEntryMode.Host, GameEntryMode.Join), domino.capabilities.entryModes)
        assertEquals(domino.definition.id, domino.multiplayerContract?.gameId)
        assertEquals(domino.plugin.protocolVersion, domino.multiplayerContract?.gameVersion)
        assertEquals(domino.definition.supportedPlayerCounts, domino.multiplayerContract?.supportedPlayerCounts)
    }
}

private enum class SdkTestPhase(override val id: String) : GamePhase {
    Active("active"),
    Done("done"),
}

private data class SdkTestState(
    override val players: List<Player>,
    override val phase: GamePhase = SdkTestPhase.Active,
    val started: Boolean = false,
    val startSeed: Long? = null,
    val autoAdvanced: Boolean = false,
    val paused: Boolean = false,
    val disconnected: Set<PlayerId> = emptySet(),
    val dropped: Set<PlayerId> = emptySet(),
) : GameState

private sealed interface SdkTestAction : GameAction {
    data class Start(val seed: Long) : SdkTestAction
    data object Advance : SdkTestAction
    data class Ack(val playerId: PlayerId) : SdkTestAction
    data object Pause : SdkTestAction
    data object Resume : SdkTestAction
    data class Disconnected(val playerId: PlayerId) : SdkTestAction
    data class Reconnected(val playerId: PlayerId) : SdkTestAction
    data class Drop(val playerId: PlayerId) : SdkTestAction
}

private data object SdkTestEvent : GameEvent

private object SyntheticSdkMode : GameMode {
    override val id = ModeId("standard")
    override val displayName = UiText.Literal("Standard")
    override val description = UiText.Literal("Default")
    override val supportedPlayerCounts = 1..4
    override val estimatedDuration = DurationRange(5.minutes, 10.minutes)
}

private object SyntheticSdkDefinition : GameDefinition<SdkTestState, SdkTestAction, SdkTestEvent> {
    override val id = GameId("synthetic-sdk-game")
    override val metadata = GameMetadata(
        displayName = UiText.Literal("Synthetic"),
        tagline = UiText.Literal("Test fixture"),
        estimatedDuration = DurationRange(5.minutes, 10.minutes),
        themeOverlayId = "synthetic",
    )
    override val supportedModes = listOf(SyntheticSdkMode)
    override val supportedPlayerCounts = 1..4

    override fun createInitialState(config: SessionConfig) = SdkTestState(players = config.players)

    override fun reducer(): GameReducer<SdkTestState, SdkTestAction, SdkTestEvent> =
        object : GameReducer<SdkTestState, SdkTestAction, SdkTestEvent> {
            override fun reduce(
                state: SdkTestState,
                action: SdkTestAction,
                ctx: ReducerContext,
            ): Reduction<SdkTestState, SdkTestEvent> = when (action) {
                is SdkTestAction.Start -> if (state.started) {
                    Reduction(state)
                } else {
                    Reduction(state.copy(started = true, startSeed = action.seed))
                }
                SdkTestAction.Advance -> if (state.autoAdvanced) {
                    Reduction(state)
                } else {
                    Reduction(state.copy(autoAdvanced = true, phase = SdkTestPhase.Done))
                }
                is SdkTestAction.Ack -> Reduction(state)
                SdkTestAction.Pause -> if (state.paused) Reduction(state) else Reduction(state.copy(paused = true))
                SdkTestAction.Resume -> if (!state.paused) Reduction(state) else Reduction(state.copy(paused = false))
                is SdkTestAction.Disconnected -> Reduction(
                    state.copy(disconnected = state.disconnected + action.playerId),
                )
                is SdkTestAction.Reconnected -> Reduction(
                    state.copy(disconnected = state.disconnected - action.playerId),
                )
                is SdkTestAction.Drop -> Reduction(
                    state.copy(
                        disconnected = state.disconnected - action.playerId,
                        dropped = state.dropped + action.playerId,
                    ),
                )
            }
        }

    override fun projectionPolicy(): ProjectionPolicy<SdkTestState> = object : ProjectionPolicy<SdkTestState> {
        override fun toPublic(state: SdkTestState) = PublicProjection(state)
        override fun toPlayer(state: SdkTestState, playerId: PlayerId) = PrivateProjection(state, playerId)
        override fun toHost(state: SdkTestState) = HostProjection(state)
    }

    override fun snapshotCodec(): SnapshotCodec<SdkTestState> = object : SnapshotCodec<SdkTestState> {
        override fun encode(state: SdkTestState): ByteArray = ByteArray(0)
        override fun decode(bytes: ByteArray): SdkTestState = error("unused")
    }
}

private class SyntheticSdkSpec(
    private val contentIdentity: GameContentIdentity? = null,
    private val enableAutoProgression: Boolean = false,
    private val noopStartAction: Boolean = false,
    private var failReconnectAttempts: Int = 0,
) : MultiplayerGameSpec<SdkTestState, SdkTestAction, SdkTestEvent> {
    override val definition = SyntheticSdkDefinition
    override val version = 1
    override val modeId = ModeId("standard")
    override val defaultCaseId = CaseId("default")
    override val disconnectedSeatPolicy = DisconnectedSeatPolicy.ContinueWithout<SdkTestState, SdkTestAction>(
        continueWithoutAction = SdkTestAction::Drop,
    )

    override suspend fun resolveContentIdentity(settingsToken: CaseId): GameContentIdentity? = contentIdentity

    override fun acceptsSettings(caseId: String, players: Int) = players in definition.supportedPlayerCounts
    override fun validRoster(players: List<Player>) = players.size in definition.supportedPlayerCounts
    override fun isPlayerAction(action: SdkTestAction) = action is SdkTestAction.Advance
    override fun isAllowed(action: SdkTestAction, actor: PlayerId, host: PlayerId, state: SdkTestState) = actor == host
    override fun disconnected(state: SdkTestState) = state.disconnected
    override fun isAborted(state: SdkTestState) = false
    override fun isCompleted(state: SdkTestState) = state.phase == SdkTestPhase.Done
    override fun disconnectedAction(id: PlayerId) = SdkTestAction.Disconnected(id)
    override fun reconnectedAction(id: PlayerId): SdkTestAction {
        if (failReconnectAttempts > 0) {
            failReconnectAttempts--
            return SdkTestAction.Ack(id)
        }
        return SdkTestAction.Reconnected(id)
    }
    override fun startAction(seed: Long, state: SdkTestState) =
        if (noopStartAction) SdkTestAction.Ack(gameHostId) else SdkTestAction.Start(seed)
    override fun nextAutomaticHostAction(state: SdkTestState): SdkTestAction? =
        if (enableAutoProgression && state.started && !state.autoAdvanced) SdkTestAction.Advance else null

    override fun roomLifecycleAction(suspended: Boolean, state: SdkTestState): SdkTestAction? = when {
        suspended && !state.paused -> SdkTestAction.Pause
        !suspended && state.paused -> SdkTestAction.Resume
        else -> null
    }

    override fun encodeAction(action: SdkTestAction): ByteArray = ByteArray(0)
    override fun decodeAction(bytes: ByteArray): SdkTestAction = SdkTestAction.Advance
    override fun snapshotFor(state: SdkTestState, id: PlayerId) = PlayerSnapshotPayload(ByteArray(0), ByteArray(0))
    override fun decodePublic(bytes: ByteArray): SdkTestState = error("unused")
    override fun decodePlayer(public: SdkTestState, bytes: ByteArray, id: PlayerId): SdkTestState = error("unused")

    @Composable
    override fun Settings(caseId: CaseId, playerCount: Int, enabled: Boolean, onChange: (CaseId) -> Unit) = Unit

    @Composable
    override fun Table(
        state: SdkTestState,
        self: PlayerId,
        isHost: Boolean,
        enabled: Boolean,
        privacyEpoch: Long,
        onAction: (SdkTestAction) -> Unit,
        onLeave: () -> Unit,
        modifier: Modifier,
        isForeground: Boolean,
        isConnected: Boolean,
        sessionId: String,
        isPartyMatch: Boolean,
    ) = Unit
}
