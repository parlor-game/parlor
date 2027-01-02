package com.parlor.app.shell.game.multiplayer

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
import com.parlor.session.SessionController
import com.parlor.session.SubmissionReceipt
import com.parlor.session.multidevice.HostStartGateState
import com.parlor.session.multidevice.RetainedMultiplayerRuntime
import com.parlor.session.multidevice.toHostStartGateState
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
    val bridge = HostedGameBridge(
        spec = spec,
        controller = raw,
        room = room,
        players = config.players,
        scope = scope,
        reconcileRoomTopology = true,
        sessionIdGenerator = { config.sessionId.raw },
    )
    val session: SessionController<S, A, E> = PublishingGameController(raw, bridge)
    val actions = GameActionSubmission(scope, session::submit)
    private val _startGate = MutableStateFlow<HostStartGateState>(HostStartGateState.Starting)
    val startGate = _startGate.asStateFlow()

    init {
        scope.launch {
            combine(
                startGate,
                room.lifecycle,
                room.foregroundReady,
                bridge.readyForAutomaticHostActions,
            ) { gate, lifecycleState, ready, bridgeReady ->
                gate == HostStartGateState.Started &&
                    lifecycleState == RoomLifecycleState.Active &&
                    ready &&
                    bridgeReady
            }.distinctUntilChanged().collectLatest { ready ->
                if (ready) {
                    raw.canonicalState.collect { state ->
                        val nextAction = try {
                            spec.nextAutomaticHostAction(state)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                            null
                        }
                        nextAction?.let { action ->
                            bridge.submitAutomaticHostAction(action)
                        }
                    }
                }
            }
        }
        scope.launch {
            _startGate.value = runHostStart(config)
        }
    }

    private suspend fun runHostStart(config: SessionConfig): HostStartGateState = try {
        if (!spec.recordHostDeal(null, raw.currentState())) {
            HostStartGateState.Failed(NetError.TransportFailure("content history unavailable"))
        } else {
            val contentIdentity = spec.resolveContentIdentity(config.caseId)
            when (val announced = bridge.announceStart(config.caseId.raw, config.modeId.raw, contentIdentity)) {
                is Result.Failure -> announced.toHostStartGateState()
                is Result.Success -> applyStartAction(config.randomSeed)
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
        // I/O/start boundary: never expose codec or private state in an error.
        HostStartGateState.Failed(NetError.TransportFailure("session start failed"))
    }

    private suspend fun applyStartAction(seed: Long): HostStartGateState {
        val startAction = spec.startAction(seed, raw.currentState()) ?: return HostStartGateState.Started
        val result = bridge.submitAutomaticHostAction(startAction)
        if (result is Result.Success && result.data.stateChanged) {
            return HostStartGateState.Started
        }
        bridge.terminate(SessionEndReason.Cancelled)
        return HostStartGateState.Failed(NetError.TransportFailure("game initialization failed"))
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
    val session: SessionController<S, A, E> = bridge.controller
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
