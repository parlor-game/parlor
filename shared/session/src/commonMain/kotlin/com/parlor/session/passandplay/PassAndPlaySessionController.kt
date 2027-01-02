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
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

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
        DerivedStateFlow(canonicalState, policy::toPublic)

    override val hostState: StateFlow<HostProjection<S>> =
        DerivedStateFlow(canonicalState, policy::toHost)

    private val _events = MutableSharedFlow<E>(extraBufferCapacity = 64)
    override val events: SharedFlow<E> = _events.asSharedFlow()
    private val eventQueue = OrderedEventEmissionQueue<E>(mutex)

    private val privateFlows: MutableMap<PlayerId, StateFlow<PrivateProjection<S>>> = mutableMapOf()

    init {
        if (restoredState != null && publishCompletion != null) {
            scope.launch { publishCompletion.invoke(restoredState) }
        }
        // Pre-seed the private-flow map for every known player so
        // privateStateFor is a read-only lookup on the hot path. Each flow
        // computes its projection lazily on read/collection and memoizes by
        // canonical state reference, avoiding background coroutines per player.
        config.players.forEach { player ->
            val playerId = player.id
            privateFlows[playerId] = DerivedStateFlow(canonicalState) { current ->
                policy.toPlayer(current, playerId)
            }
        }
    }

    override fun privateStateFor(playerId: PlayerId): StateFlow<PrivateProjection<S>> =
        requireNotNull(privateFlows[playerId]) {
            "Private projection requested for a player outside this session"
        }

    /**
     * Returns the canonical reducer state synchronously.
     *
     * The reducer commits [state] before [submit] returns, so this read
     * provides direct canonical state access to host-side game bridges.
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
                // Commit canonical state before durable completion recording so
                // cancellation unwinding out of NonCancellable persistence can
                // never leave state.value stuck in a pre-terminal state.
                state.value = reduction.newState
                publishCompletion?.invoke(reduction.newState)
            }
            val turn = reduction.events.takeIf { it.isNotEmpty() }?.let(eventQueue::reserve)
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

/**
 * Lightweight, synchronous, memoized [StateFlow] derived from [source].
 *
 * Launches zero background coroutines: projections are computed lazily on
 * [value] reads or collector emissions and memoized by [source] reference
 * identity so repeated reads of the same canonical state incur O(1) cost.
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class, ExperimentalAtomicApi::class)
private class DerivedStateFlow<S, T>(
    private val source: StateFlow<S>,
    private val transform: (S) -> T,
) : StateFlow<T> {
    private class Cached<S, T>(val source: S, val projected: T)

    private val cache = AtomicReference<Cached<S, T>?>(null)

    override val value: T
        get() = project(source.value)

    override val replayCache: List<T>
        get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<T>): Nothing {
        var lastEmitted: Any? = UNSET
        source.collect { current ->
            val projected = project(current)
            if (lastEmitted === UNSET || lastEmitted != projected) {
                lastEmitted = projected
                collector.emit(projected)
            }
        }
    }

    private fun project(current: S): T {
        val existing = cache.load()
        if (existing != null && existing.source === current) return existing.projected
        val computed = transform(current)
        cache.store(Cached(current, computed))
        return computed
    }

    private companion object {
        val UNSET = Any()
    }
}
