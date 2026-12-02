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
<<<<<<< HEAD
import kotlinx.coroutines.launch
=======
import kotlinx.coroutines.NonCancellable
>>>>>>> 1f1e6213a (fix(session): harden production privacy and session ordering)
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
import kotlinx.coroutines.withContext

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
    private val eventQueue = OrderedEventEmissionQueue<E>(mutex)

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
            if (eventQueue.isFull) return Result.Failure(SubmitError.CommandPending)
            val current = state.value
            val reduction = reducer.reduce(current, action, reducerContext)
            val changed = reduction.newState != current
            if (changed) {
                if (beforeCommit?.invoke(current, reduction.newState) == false) {
                    return Result.Failure(SubmitError.RejectedByReducer("Local content history is unavailable"))
                }
                publishCompletion?.invoke(reduction.newState)
            }
            val turn = reduction.events.takeIf { it.isNotEmpty() }?.let(eventQueue::reserve)
            if (changed) state.value = reduction.newState
            changed to turn
        }
        if (eventTurn != null) eventQueue.emit(eventTurn, _events::emit)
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

/** Orders a bounded number of committed batches using the canonical-state mutex. */
internal class OrderedEventEmissionQueue<E>(
    private val mutex: Mutex,
) {
    class Turn<E>(val events: List<E>) {
        val ready = CompletableDeferred<Unit>()
    }

    private val pending = ArrayDeque<Turn<E>>()

    /** Read capacity and reserve a batch under [mutex], before committing the action. */
    val isFull: Boolean get() = pending.size == MAX_PENDING_BATCHES

    fun reserve(events: List<E>): Turn<E> {
        check(!isFull)
        return Turn(events).also { turn ->
            pending.addLast(turn)
            if (pending.size == 1) turn.ready.complete(Unit)
        }
    }

    suspend fun emit(turn: Turn<E>, emit: suspend (E) -> Unit) {
        try {
            turn.ready.await()
            turn.events.forEach { event -> emit(event) }
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    val wasFirst = pending.firstOrNull() === turn
                    pending.remove(turn)
                    if (wasFirst) pending.firstOrNull()?.ready?.complete(Unit)
                }
            }
        }
    }

    private companion object {
        const val MAX_PENDING_BATCHES = 64
    }
}
