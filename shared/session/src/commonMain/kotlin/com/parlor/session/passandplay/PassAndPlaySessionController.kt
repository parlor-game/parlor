package com.parlor.session.passandplay

import com.parlor.core.ids.PlayerId
import com.parlor.core.result.Result
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.event.GameEvent
import com.parlor.engine.projection.HostProjection
import com.parlor.engine.projection.PrivateProjection
import com.parlor.engine.projection.PublicProjection
import com.parlor.engine.projection.ProjectionPolicy
import com.parlor.engine.reducer.ReducerContext
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.session.SubmitError
import com.parlor.engine.state.GameState
import com.parlor.session.SessionController
import com.parlor.session.SubmissionReceipt
import com.parlor.session.ViewerContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pass-and-play implementation: full state lives on this device. The UI advances
 * the active viewer through the ceremony; the chosen projection is what gets
 * rendered. The reducer never sees the topology — it sees actions in and
 * state out.
 *
 * @param restoredState When non-null, the controller starts with this state
 * after validated snapshot recovery. When null, the controller calls
 * `definition.createInitialState(config)`.
 * When provided, [beforeCommit] accepts or rejects a changed state inside the canonical commit lock.
 * It must never submit another action to this controller.
 */
class PassAndPlaySessionController<S : GameState, A : GameAction, E : GameEvent>(
    private val definition: GameDefinition<S, A, E>,
    private val config: SessionConfig,
    private val reducerContext: ReducerContext,
    private val scope: CoroutineScope,
    restoredState: S? = null,
    private val publishCompletion: (suspend (S) -> Unit)? = null,
    private val beforeCommit: (suspend (previous: S, next: S) -> Boolean)? = null,
) : SessionController<S, A, E> {

    private val mutex = Mutex()
    private val state: MutableStateFlow<S> =
        MutableStateFlow(restoredState ?: definition.createInitialState(config))
    override val canonicalState: StateFlow<S> = state.asStateFlow()
    private val reducer = definition.reducer()
    private val policy: ProjectionPolicy<S> = definition.projectionPolicy()

    private val _activeViewer = MutableStateFlow<ViewerContext>(ViewerContext.Public)
    override val activeViewer: StateFlow<ViewerContext> = _activeViewer.asStateFlow()

    override val publicState: StateFlow<PublicProjection<S>> =
        state.map { policy.toPublic(it) }
            .stateIn(scope, SharingStarted.Eagerly, policy.toPublic(state.value))

    override val hostState: StateFlow<HostProjection<S>> =
        state.map { policy.toHost(it) }
            .stateIn(scope, SharingStarted.Eagerly, policy.toHost(state.value))

    private val _events = MutableSharedFlow<E>(extraBufferCapacity = 64)
    override val events: SharedFlow<E> = _events.asSharedFlow()
    private var eventTail = EventEmissionCompletion().also { it.complete() }

    private val privateFlows: MutableMap<PlayerId, StateFlow<PrivateProjection<S>>> = mutableMapOf()

    init {
        if (restoredState != null && publishCompletion != null) {
            scope.launch { publishCompletion.invoke(restoredState) }
        }
        // Pre-seed the private-flow cache for every known player so
        // privateStateFor is a read-only lookup on the hot path. The player set
        // is fixed for a session, so this removes the unsynchronized getOrPut
        // first-touch race (concurrent first calls on a multithreaded dispatcher
        // could install a duplicate eagerly-started flow or corrupt the map).
        // See PROBLEMS_PARLOR.md → session-02.
        config.players.forEach { player ->
            privateFlows[player.id] = state.map { policy.toPlayer(it, player.id) }
                .stateIn(scope, SharingStarted.Eagerly, policy.toPlayer(state.value, player.id))
        }
    }

    override fun privateStateFor(playerId: PlayerId): StateFlow<PrivateProjection<S>> =
        requireNotNull(privateFlows[playerId]) {
            "Private projection requested for a player outside this session"
        }

    /**
     * Returns the canonical reducer state synchronously.
     *
     * Projection flows are intentionally asynchronous and are suitable for
     * rendering, but protocol authorities must not read them immediately
     * after [submit] to decide whether a command changed state. The reducer
     * commits [state] before [submit] returns, so this read provides that
     * ordering guarantee to host-side game bridges.
     */
    fun currentState(): S = state.value

    private var closed: Boolean = false

    override suspend fun submit(action: A): Result<SubmissionReceipt, SubmitError> {
        // Serialize ONLY the state mutation under the lock. Emitting events
        // (a SUSPEND-overflow SharedFlow) while holding the mutex let a slow or
        // momentarily-absent collector back-pressure and stall every other
        // submit (UI, host bridge, PartyAwareSession ack bursts).
        // See PROBLEMS_PARLOR.md → session-01.
        val (stateChanged, eventTurn) = mutex.withLock {
            if (closed) return Result.Failure(SubmitError.SessionClosed)
            val current = state.value
            val reduction = reducer.reduce(current, action, reducerContext)
            val changed = reduction.newState != current
            if (changed) {
                if (beforeCommit?.invoke(current, reduction.newState) == false) {
                    return Result.Failure(SubmitError.RejectedByReducer("Local content history is unavailable"))
                }
                publishCompletion?.invoke(reduction.newState)
                state.value = reduction.newState
            }
            val turn = if (reduction.events.isEmpty()) {
                null
            } else {
                val completion = EventEmissionCompletion()
                OrderedEventEmissionTurn(
                    previous = eventTail,
                    completion = completion,
                    events = reduction.events,
                ).also { eventTail = completion }
            }
            changed to turn
        }
        eventTurn?.emitTo(_events::emit)
        return Result.Success(SubmissionReceipt(stateChanged))
    }

    override suspend fun setActiveViewer(viewer: ViewerContext) {
        _activeViewer.value = viewer
    }

    override suspend fun close() {
        // Linearize closure with canonical reducer commits. Once close returns,
        // no in-flight or later submit can commit another state transition.
        mutex.withLock { closed = true }
    }
}

/** A commit-ordered event batch reserved while the canonical-state mutex is held. */
internal class OrderedEventEmissionTurn<E>(
    private val previous: EventEmissionCompletion,
    private val completion: EventEmissionCompletion,
    private val events: List<E>,
) {
    suspend fun emitTo(emit: suspend (E) -> Unit) {
        var predecessorFinished = false
        try {
            previous.await()
            predecessorFinished = true
            events.forEach { event -> emit(event) }
        } finally {
            // Cancelling a waiting submit skips only its own events. Its
            // successor must still wait for the earlier active emitter.
            completion.complete(after = previous.takeUnless { predecessorFinished })
        }
    }
}

/**
 * A cancelled wait forwards its predecessor instead of prematurely releasing
 * the order barrier. Follow skipped gates iteratively: no blocking cancellation,
 * cleanup coroutine, recursive completion callbacks or new event queue.
 * A normally finished emitter stores null, releasing prior gate references.
 */
internal class EventEmissionCompletion {
    private val result = CompletableDeferred<EventEmissionCompletion?>()

    suspend fun await() {
        var gate: EventEmissionCompletion? = this
        while (gate != null) gate = gate.result.await()
    }

    fun complete(after: EventEmissionCompletion? = null) {
        result.complete(after)
    }
}
