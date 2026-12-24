package com.parlor.app.shell.game.multiplayer

import com.parlor.app.shell.game.sdk.asPartyReadinessGate
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.result.Result
import com.parlor.core.time.Clock
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.reducer.DefaultReducerContext
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.session.SubmitError
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.protocol.SessionProtocol
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.security.SecureIds
import com.parlor.session.PlayMode
import com.parlor.session.SessionController
import com.parlor.session.SubmissionReceipt
import com.parlor.session.multidevice.HostStartGateState
import com.parlor.session.multidevice.RetainedMultiplayerRuntime
import com.parlor.session.multidevice.toHostStartGateState
import com.parlor.session.party.PartyAwareSession
import com.parlor.session.passandplay.PassAndPlaySessionController
import com.parlor.session.profile.matchCompletionPublisher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

internal class HostedGameRuntime<S : GameState, A : GameAction, E : GameEvent>(
    val spec: MultiplayerGameSpec<S, A, E>,
    clock: Clock,
    config: SessionConfig,
    initialState: S,
    val room: LocalRoom,
    scope: CoroutineScope,
) : RetainedMultiplayerRuntime {
    override val runtimeKind = spec.kind("host")
    private val raw = PassAndPlaySessionController(
        definition = spec.definition,
        config = config,
        restoredState = initialState,
        beforeCommit = spec::recordHostDeal,
        reducerContext = DefaultReducerContext(clock, RandomSource.seeded(config.randomSeed)),
        scope = scope,
        publishCompletion = scope.matchCompletionPublisher(
            spec.definition,
            config.sessionId,
            room.selfPlayerId,
            room.matchProtocol != null,
        ),
    )
    private val delegateSession: SessionController<S, A, E> = spec.readinessPolicy?.let { policy ->
        PartyAwareSession(
            delegate = raw,
            playMode = PlayMode.MultiDevice(selfPlayerId = room.selfPlayerId, isHost = true),
            gate = policy.asPartyReadinessGate(),
        )
    } ?: raw
    val bridge = HostedGameBridge(
        spec = spec,
        controller = raw,
        room = room,
        players = config.players,
        scope = scope,
        reconcileRoomTopology = true,
        sessionIdGenerator = { config.sessionId.raw },
    )
    val session: SessionController<S, A, E> = PublishingGameController(delegateSession, bridge)
    val actions = GameActionSubmission(scope, session::submit)
    private val _startGate = MutableStateFlow<HostStartGateState>(HostStartGateState.Starting)
    val startGate = _startGate.asStateFlow()

    init {
        scope.launch {
            combine(
                startGate,
                room.lifecycle,
                room.foregroundReady,
            ) { gate, lifecycleState, ready ->
                gate == HostStartGateState.Started &&
                    lifecycleState == RoomLifecycleState.Active &&
                    ready
            }.distinctUntilChanged().collectLatest { ready ->
                if (ready) {
                    raw.canonicalState.collect { state ->
                        spec.nextAutomaticHostAction(state)?.let { action ->
                            bridge.submitAutomaticHostAction(action)
                        }
                    }
                }
            }
        }
        scope.launch {
            _startGate.value = try {
                if (!spec.recordHostDeal(null, raw.currentState())) {
                    HostStartGateState.Failed(NetError.TransportFailure("content history unavailable"))
                } else {
                    val contentIdentity = spec.resolveContentIdentity(config.caseId)
                    when (val announced = bridge.announceStart(config.caseId.raw, config.modeId.raw, contentIdentity)) {
                        is Result.Failure -> announced.toHostStartGateState()
                        is Result.Success -> {
                            val startAction = spec.startAction(config.randomSeed, raw.currentState())
                            if (startAction == null) {
                                HostStartGateState.Started
                            } else {
                                when (bridge.submitAutomaticHostAction(startAction)) {
                                    is Result.Success -> HostStartGateState.Started
                                    is Result.Failure -> HostStartGateState.Failed(
                                        NetError.TransportFailure("game initialization failed"),
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                // I/O/start boundary: never expose codec or private state in an error.
                HostStartGateState.Failed(NetError.TransportFailure("session start failed"))
            }
        }
    }

    override val isMatchCompleted: Boolean
        get() = spec.isCompleted(raw.canonicalState.value)

    override val partyMatchWinners: Set<PlayerId>?
        get() = spec.partyMatchWinners(raw.canonicalState.value)

    override suspend fun terminate(reason: SessionEndReason) = bridge.terminate(reason)
    override suspend fun close() {
        bridge.close()
        raw.close()
    }

    companion object {
        suspend fun <S : GameState, A : GameAction, E : GameEvent> create(
            spec: MultiplayerGameSpec<S, A, E>,
            clock: Clock,
            players: List<Player>,
            seed: Long,
            caseId: CaseId,
            room: LocalRoom,
            scope: CoroutineScope,
            modeId: ModeId = spec.modeId,
        ): HostedGameRuntime<S, A, E> {
            val matchId = room.matchProtocol?.sessionId ?: SessionId(SecureIds.id128())
            val config = SessionConfig(matchId, caseId, modeId, players, seed)
            val initialState = spec.initialHostState(config)
            return HostedGameRuntime(spec, clock, config, initialState, room, scope)
        }
    }
}

internal class PeerGameRuntime<S : GameState, A : GameAction, E : GameEvent>(
    val spec: MultiplayerGameSpec<S, A, E>,
    offer: HostMessage.SessionStarting,
    protocol: SessionProtocol,
    placeholder: S,
    room: LocalRoom,
    scope: CoroutineScope,
) : RetainedMultiplayerRuntime {
    override val runtimeKind = spec.kind("peer")
    val bridge = PeerGameBridge(
        spec = spec,
        room = room,
        selfPlayerId = room.selfPlayerId,
        initialPublic = placeholder,
        scope = scope,
        protocol = protocol,
        acceptedStartOffer = offer,
    )
    val session: SessionController<S, A, E> = spec.readinessPolicy?.let { policy ->
        PartyAwareSession(
            delegate = bridge.controller,
            playMode = PlayMode.MultiDevice(selfPlayerId = room.selfPlayerId, isHost = false),
            gate = policy.asPartyReadinessGate(),
        )
    } ?: bridge.controller
    val actions = GameActionSubmission(scope, session::submit, bridge.commandProgress)
    override suspend fun terminate(reason: SessionEndReason) = Unit
    override suspend fun close() {
        bridge.close()
        session.close()
    }

    companion object {
        suspend fun <S : GameState, A : GameAction, E : GameEvent> create(
            spec: MultiplayerGameSpec<S, A, E>,
            offer: HostMessage.SessionStarting,
            protocol: SessionProtocol,
            room: LocalRoom,
            scope: CoroutineScope,
        ): PeerGameRuntime<S, A, E> {
            val gameOffer = checkNotNull(offer.toGameStartOffer(room)) {
                "Peer start offer failed structural conversion"
            }
            val placeholder = spec.peerPlaceholderState(gameOffer)
            return PeerGameRuntime(spec, offer, protocol, placeholder, room, scope)
        }
    }
}

private class PublishingGameController<S : GameState, A : GameAction, E : GameEvent>(
    private val delegate: SessionController<S, A, E>,
    private val bridge: HostedGameBridge<S, A, E>,
) : SessionController<S, A, E> by delegate {
    override suspend fun submit(action: A): Result<SubmissionReceipt, SubmitError> = bridge.submitHostAction(action)
}
