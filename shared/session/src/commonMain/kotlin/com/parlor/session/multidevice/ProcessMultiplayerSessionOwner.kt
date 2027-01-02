package com.parlor.session.multidevice

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PlayerId
import com.parlor.core.result.Result
import com.parlor.engine.state.Player
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.invitation.JoinInvitation
import com.parlor.networking.room.DiscoveredRoomSelection
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import com.parlor.networking.room.RoomInputPolicy
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.room.RoomMember
import com.parlor.networking.transport.ApprovalWait
import com.parlor.networking.transport.ResumableSessionSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The device's authority role in one process-owned multiplayer session. */
enum class MultiplayerSessionRole {
    Host,
    Peer,
}

/**
 * Non-persistent information needed to reconstruct the shell route after a root
 * Compose/controller recreation. Room codes and player names are intentionally
 * omitted from [toString] so diagnostics cannot leak them accidentally.
 */
class MultiplayerSessionRoute private constructor(
    val gameId: GameId,
    val role: MultiplayerSessionRole,
    val displayName: String,
    val roomCode: String?,
    val resumeExistingSession: Boolean,
    val contentId: String?,
    val modeId: String?,
    val resumeSelection: ResumableSessionSelection?,
    private val joinTarget: JoinTarget?,
) {
    private sealed interface JoinTarget {
        data class Nearby(val selection: DiscoveredRoomSelection) : JoinTarget
        data class Pinned(val link: JoinInvitation) : JoinTarget
    }

    val discoveredRoom: DiscoveredRoomSelection? get() = (joinTarget as? JoinTarget.Nearby)?.selection
    val invitation: JoinInvitation? get() = (joinTarget as? JoinTarget.Pinned)?.link

    init {
        require(gameId.raw.isNotBlank()) { "gameId must not be blank" }
        if (discoveredRoom != null) {
            require(role == MultiplayerSessionRole.Peer && !resumeExistingSession) {
                "Only a new peer join may carry a discovered room"
            }
        }
        val invite = invitation
        if (invite != null) {
            require(role == MultiplayerSessionRole.Peer && !resumeExistingSession) {
                "Only a new invite join can carry a pinned invitation"
            }
            require(invite.game.gameId == gameId && invite.code == roomCode) {
                "Invite route must preserve the exact game and code"
            }
        }
        when (role) {
            MultiplayerSessionRole.Host -> {
                requireCanonicalDisplayName(displayName)
                require(roomCode == null) { "A host route cannot contain a room code" }
            }

            MultiplayerSessionRole.Peer -> if (!resumeExistingSession) {
                requireCanonicalDisplayName(displayName)
                require(roomCode != null && RoomInputPolicy.isValidRoomCode(roomCode)) {
                    "A join route requires a canonical room code"
                }
            } else {
                require(
                    displayName.isBlank() ||
                        displayName == RoomInputPolicy.normalizeDisplayName(displayName) &&
                        RoomInputPolicy.isValidDisplayName(displayName),
                ) { "A resume route contains an invalid display name" }
                require(roomCode == null || RoomInputPolicy.isValidRoomCode(roomCode)) {
                    "A resume route contains an invalid room code"
                }
            }
        }
    }

    override fun equals(other: Any?): Boolean =
        other is MultiplayerSessionRoute &&
            gameId == other.gameId &&
            role == other.role &&
            displayName == other.displayName &&
            roomCode == other.roomCode &&
            resumeExistingSession == other.resumeExistingSession &&
            contentId == other.contentId &&
            modeId == other.modeId &&
            resumeSelection == other.resumeSelection &&
            joinTarget == other.joinTarget

    override fun hashCode(): Int {
        var result = gameId.hashCode()
        result = 31 * result + role.hashCode()
        result = 31 * result + displayName.hashCode()
        result = 31 * result + (roomCode?.hashCode() ?: 0)
        result = 31 * result + resumeExistingSession.hashCode()
        result = 31 * result + (contentId?.hashCode() ?: 0)
        result = 31 * result + (modeId?.hashCode() ?: 0)
        result = 31 * result + (resumeSelection?.hashCode() ?: 0)
        result = 31 * result + (joinTarget?.hashCode() ?: 0)
        return result
    }

    override fun toString(): String =
        "MultiplayerSessionRoute(" +
            "gameId=${gameId.raw}, " +
            "role=$role, " +
            "resumeExistingSession=$resumeExistingSession, " +
            "hasContentId=${contentId != null}, " +
            "hasModeId=${modeId != null}" +
            ")"

    companion object {
        private fun requireCanonicalDisplayName(displayName: String) {
            require(
                displayName == RoomInputPolicy.normalizeDisplayName(displayName) &&
                    RoomInputPolicy.isValidDisplayName(displayName),
            ) { "A multiplayer route requires a canonical display name" }
        }

        fun host(
            gameId: GameId,
            displayName: String,
            contentId: String? = null,
            modeId: String? = null,
        ): MultiplayerSessionRoute = MultiplayerSessionRoute(
            gameId = gameId,
            role = MultiplayerSessionRole.Host,
            displayName = displayName,
            roomCode = null,
            resumeExistingSession = false,
            contentId = contentId,
            modeId = modeId,
            resumeSelection = null,
            joinTarget = null,
        )

        fun peer(
            gameId: GameId,
            displayName: String,
            roomCode: String,
            resumeExistingSession: Boolean = false,
            resumeSelection: ResumableSessionSelection? = null,
            discoveredRoom: DiscoveredRoomSelection? = null,
            invitation: JoinInvitation? = null,
        ): MultiplayerSessionRoute {
            require(discoveredRoom == null || invitation == null) { "A join can have only one target" }
            val target = when {
                invitation != null -> JoinTarget.Pinned(invitation)
                discoveredRoom != null -> JoinTarget.Nearby(discoveredRoom)
                else -> null
            }
            return MultiplayerSessionRoute(
                gameId = gameId,
                role = MultiplayerSessionRole.Peer,
                displayName = displayName,
                roomCode = roomCode.takeUnless(String::isBlank),
                resumeExistingSession = resumeExistingSession,
                contentId = null,
                modeId = null,
                resumeSelection = resumeSelection,
                joinTarget = target,
            )
        }
    }
}

/** How the owner must obtain the next physical room for a route. */
enum class MultiplayerOpenMode {
    Host,
    Join,
    Resume,
}

/** Immutable, game-owned start data retained after the start frame is consumed. */
interface RetainedMultiplayerCheckpoint {
    val checkpointKind: String
}

/**
 * A game runtime whose jobs and transport bridge outlive transient UI roots.
 * Implementations must make both methods idempotent.
 */
interface RetainedMultiplayerRuntime {
    val runtimeKind: String

    /** Read only the authoritative reducer. Peer runtimes never prove completion. */
    val isMatchCompleted: Boolean get() = false

    /**
     * Public winners of a completed result. An empty set confirms participation
     * without a winner, while null means the runtime has no standings receipt.
     */
    val partyMatchWinners: Set<PlayerId>? get() = null

    suspend fun terminate(reason: SessionEndReason)

    suspend fun close()
}

sealed interface RetainedValueResult<out T> {
    data class Ready<T>(val value: T) : RetainedValueResult<T>
    data class KindConflict(
        val expectedKind: String,
        val installedKind: String,
    ) : RetainedValueResult<Nothing>
    data class CreationFailed(val error: NetError) : RetainedValueResult<Nothing>
}

/** Public lifecycle of the one multiplayer route owned by this process. */
sealed interface ProcessMultiplayerState {
    data object Idle : ProcessMultiplayerState

    data class Opening(
        val route: MultiplayerSessionRoute,
        val mode: MultiplayerOpenMode,
    ) : ProcessMultiplayerState {
        internal val currentApproval = MutableStateFlow<ApprovalWait?>(null)
        val approval: StateFlow<ApprovalWait?> = currentApproval.asStateFlow()
    }

    data class Active(val session: ProcessMultiplayerSession) : ProcessMultiplayerState

    data class Retryable(
        val route: MultiplayerSessionRoute,
        val lastError: NetError?,
    ) : ProcessMultiplayerState

    data class Failed(
        val route: MultiplayerSessionRoute,
        val error: NetError,
        val retryMode: MultiplayerOpenMode,
    ) : ProcessMultiplayerState

    data class Closing(val route: MultiplayerSessionRoute) : ProcessMultiplayerState
}

val ProcessMultiplayerState.routeOrNull: MultiplayerSessionRoute?
    get() = when (this) {
        ProcessMultiplayerState.Idle -> null
        is ProcessMultiplayerState.Opening -> route
        is ProcessMultiplayerState.Active -> session.route
        is ProcessMultiplayerState.Retryable -> route
        is ProcessMultiplayerState.Failed -> route
        is ProcessMultiplayerState.Closing -> route
    }

private val noApproval = MutableStateFlow<ApprovalWait?>(null).asStateFlow()

/** Only the opening attempt belonging to this exact route can expose host approval details. */
fun ProcessMultiplayerState.approvalFor(route: MultiplayerSessionRoute): StateFlow<ApprovalWait?> =
    (this as? ProcessMultiplayerState.Opening)?.takeIf { it.route == route }?.approval ?: noApproval

/**
 * One physical room plus every runtime object that must survive UI recreation.
 * Instances are created only by [ProcessMultiplayerSessionOwner].
 */
class ProcessMultiplayerSession internal constructor(
    val route: MultiplayerSessionRoute,
    val room: LocalRoom,
    val hostSeed: Long?,
    private val parentScope: CoroutineScope,
    initialRoster: List<RoomMember>? = null,
) {
    private val sessionJob = SupervisorJob(parentScope.coroutineContext[Job])
    val scope: CoroutineScope = CoroutineScope(parentScope.coroutineContext + sessionJob)

    private val startMutex = Mutex()
    private var freezeAttempt: Deferred<Result<List<RoomMember>, NetError>>? = null
    private val _frozenRoster = MutableStateFlow(initialRoster?.toList())
    val frozenRoster: StateFlow<List<RoomMember>?> = _frozenRoster.asStateFlow()

    private val retainedMutex = Mutex()
    private val _checkpoint = MutableStateFlow<RetainedMultiplayerCheckpoint?>(null)
    val checkpoint: StateFlow<RetainedMultiplayerCheckpoint?> = _checkpoint.asStateFlow()
    private val _runtime = MutableStateFlow<RetainedMultiplayerRuntime?>(null)
    val runtime: StateFlow<RetainedMultiplayerRuntime?> = _runtime.asStateFlow()
    private var released = false
    private var lifecycleWatcher: Job? = null

    /**
     * Watches this exact physical room generation. The watcher is a sibling of
     * [sessionJob], so expiry can cancel and join all game children without a
     * child waiting on its own parent. The owner still checks session identity
     * before changing process state, making a delayed callback harmless after
     * a replacement session has been installed.
     */
    internal suspend fun watchForLifecycleExpiry(onExpired: suspend () -> Unit) {
        val watcher = retainedMutex.withLock {
            if (released || lifecycleWatcher != null) return
            parentScope.launch(start = CoroutineStart.LAZY) {
                room.lifecycle.first { it == RoomLifecycleState.Expired }
                onExpired()
            }.also { lifecycleWatcher = it }
        }
        watcher.start()
    }

    /** Returns the already-frozen party start roster with the authoritative host first. */
    fun partyHostPlayers(): List<Player> {
        require(room.isHost && room.matchProtocol != null)
        val host = room.info.value
        val peers = checkNotNull(frozenRoster.value)
        return listOf(Player(host.hostPlayerId, host.hostDisplayName, 0)) +
            peers.mapIndexed { index, member -> Player(member.playerId, member.displayName, index + 1) }
    }

    /** Admission closure is process-owned and exactly-once, even across UI cancellation. */
    suspend fun freezeAdmissions(): Result<List<RoomMember>, NetError> {
        val attempt = startMutex.withLock {
            _frozenRoster.value?.let { return Result.Success(it) }
            freezeAttempt ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    val result = try {
                        room.closeAdmissions()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                        Result.Failure(NetError.TransportFailure("admission close failed"))
                    }
                    startMutex.withLock {
                        if (result is Result.Success) _frozenRoster.value = result.data
                        freezeAttempt = null
                    }
                    result
                } catch (cancelled: CancellationException) {
                    withContext(NonCancellable) {
                        startMutex.withLock { freezeAttempt = null }
                    }
                    throw cancelled
                }
            }.also {
                freezeAttempt = it
                it.start()
            }
        }
        return attempt.await()
    }

    suspend fun getOrCreateCheckpoint(
        kind: String,
        create: () -> RetainedMultiplayerCheckpoint,
    ): RetainedValueResult<RetainedMultiplayerCheckpoint> = retainedMutex.withLock {
        if (released) {
            return@withLock RetainedValueResult.CreationFailed(NetError.NotConnected)
        }
        val installed = _checkpoint.value
        if (installed == null) {
            val candidate = try {
                create()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                return@withLock RetainedValueResult.CreationFailed(
                    NetError.TransportFailure("checkpoint creation failed"),
                )
            }
            if (candidate.checkpointKind != kind) {
                return@withLock RetainedValueResult.KindConflict(kind, candidate.checkpointKind)
            }
            _checkpoint.value = candidate
            RetainedValueResult.Ready(candidate)
        } else if (installed.checkpointKind == kind) {
            RetainedValueResult.Ready(installed)
        } else {
            RetainedValueResult.KindConflict(kind, installed.checkpointKind)
        }
    }

    suspend fun getOrCreateRuntime(
        kind: String,
        create: (CoroutineScope) -> RetainedMultiplayerRuntime,
    ): RetainedValueResult<RetainedMultiplayerRuntime> = retainedMutex.withLock {
        if (released) {
            return@withLock RetainedValueResult.CreationFailed(NetError.NotConnected)
        }
        val installed = _runtime.value
        if (installed == null) {
            val candidate = try {
                create(scope)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                return@withLock RetainedValueResult.CreationFailed(
                    NetError.TransportFailure("runtime creation failed"),
                )
            }
            if (candidate.runtimeKind != kind) {
                val cleanup = try {
                    candidate.close()
                    null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    NetError.TransportFailure("runtime close failed")
                }
                return@withLock cleanup?.let { RetainedValueResult.CreationFailed(it) }
                    ?: RetainedValueResult.KindConflict(kind, candidate.runtimeKind)
            }
            _runtime.value = candidate
            RetainedValueResult.Ready(candidate)
        } else if (installed.runtimeKind == kind) {
            RetainedValueResult.Ready(installed)
        } else {
            RetainedValueResult.KindConflict(kind, installed.runtimeKind)
        }
    }

    internal suspend fun closeRuntimeAndScope(): Result<Unit, NetError> {
        val resources = retainedMutex.withLock {
            if (released) return Result.Success(Unit)
            released = true
            val captured = Pair(_runtime.value, lifecycleWatcher)
            _runtime.value = null
            _checkpoint.value = null
            lifecycleWatcher = null
            captured
        }
        var failure: NetError? = null
        var cancellation: CancellationException? = null
        try {
            resources.first?.close()
        } catch (cancelled: CancellationException) {
            cancellation = cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            failure = NetError.TransportFailure("runtime close failed")
        }
        val callerJob = currentCoroutineContext()[Job]
        val joined = withContext(NonCancellable) {
            if (resources.second !== callerJob) resources.second?.cancel()
            sessionJob.cancel()
            withTimeoutOrNull(SESSION_CHILD_JOIN_TIMEOUT_MS) {
                if (resources.second !== callerJob) resources.second?.join()
                sessionJob.join()
                true
            } ?: false
        }
        if (!joined && failure == null) {
            failure = NetError.TransportFailure("session cleanup timed out")
        }
        cancellation?.let { throw it }
        return failure?.let { Result.Failure(it) } ?: Result.Success(Unit)
    }

    private companion object {
        const val SESSION_CHILD_JOIN_TIMEOUT_MS: Long = 5_000L
    }
}

/**
 * Process-scoped owner for exactly one multiplayer room.
 *
 * UI code may await operations, but all room creation/cleanup is launched in
 * [processScope]. Cancelling a composition therefore cancels only its waiter,
 * never the room transaction that another root must reattach to.
 */
class ProcessMultiplayerSessionOwner(
    private val processScope: CoroutineScope,
    private val discardSelectedMembership: suspend (ResumableSessionSelection) -> Result<Unit, NetError> = {
        Result.Failure(NetError.SecureStorageUnavailable)
    },
    private val discardResumableSession: suspend () -> Result<Unit, NetError> = {
        Result.Success(Unit)
    },
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<ProcessMultiplayerState>(ProcessMultiplayerState.Idle)
    val state: StateFlow<ProcessMultiplayerState> = _state.asStateFlow()

    private var opening: OpeningAttempt? = null
    private var retainedRetryRoom: RetainedRetryRoom? = null
    private var closing: ClosingAttempt? = null

    /** Captures just this opening attempt, so its last frame can never update a later retry. */
    fun approvalReporter(route: MultiplayerSessionRoute): ((ApprovalWait) -> Unit)? {
        val opening = (_state.value as? ProcessMultiplayerState.Opening)?.takeIf {
            it.route == route && it.mode == MultiplayerOpenMode.Join
        } ?: return null
        return { opening.currentApproval.value = it }
    }

    /**
     * Reattaches a matching live/in-flight room. UI entry uses [retryFailedOpen] = false;
     * only its explicit Retry sets true. Direct intentional callers retain the existing default.
     */
    suspend fun acquire(
        route: MultiplayerSessionRoute,
        hostSeed: Long? = null,
        retryFailedOpen: Boolean = true,
        openRoom: suspend (MultiplayerOpenMode) -> Result<LocalRoom, NetError>,
    ): Result<ProcessMultiplayerSession, NetError> {
        require((route.role == MultiplayerSessionRole.Host) == (hostSeed != null)) {
            "A host route requires one private seed and a peer route must not receive it"
        }
        val completion = mutex.withLock {
            val active = (_state.value as? ProcessMultiplayerState.Active)?.session
            if (active != null) {
                return if (active.route == route) {
                    Result.Success(active)
                } else {
                    Result.Failure(NetError.AlreadyConnected)
                }
            }
            opening?.let { attempt ->
                return@withLock if (attempt.route == route) {
                    attempt.completion
                } else {
                    completed(Result.Failure(NetError.CommandInFlight))
                }
            }
            closing?.let {
                return@withLock completed(Result.Failure(NetError.CommandInFlight))
            }

            val currentRoute = _state.value.routeOrNull
            if (currentRoute != null && currentRoute != route) {
                return@withLock completed(Result.Failure(NetError.AlreadyConnected))
            }

            // Recreated UI restores a failed opening; only an explicit Retry may reopen it.
            val failed = _state.value as? ProcessMultiplayerState.Failed
            if (failed != null && !retryFailedOpen) {
                return@withLock completed(Result.Failure(failed.error))
            }

            val mode = nextOpenMode(route)
            startOpeningLocked(route, hostSeed, mode, openRoom)
        }
        return completion.await()
    }

    /**
     * Closes a post-admission physical room while preserving its protected
     * logical membership for a resume attempt.
     */
    suspend fun preparePeerRetry(
        session: ProcessMultiplayerSession,
        error: NetError,
    ): Result<Unit, NetError> {
        require(session.route.role == MultiplayerSessionRole.Peer)
        val completion = mutex.withLock {
            closing?.let { attempt ->
                return@withLock if (attempt.session === session) {
                    attempt.completion
                } else {
                    completed(Result.Failure(NetError.CommandInFlight))
                }
            }
            val active = (_state.value as? ProcessMultiplayerState.Active)?.session
            if (active !== session) return Result.Failure(NetError.NotConnected)

            val result = CompletableDeferred<Result<Unit, NetError>>()
            val attempt = ClosingAttempt(
                route = session.route,
                session = session,
                finalExit = false,
                completion = result,
            )
            closing = attempt
            _state.value = ProcessMultiplayerState.Closing(session.route)
            processScope.launch {
                var cancellation: CancellationException? = null
                val closed = try {
                    session.room.closeForRetry()
                } catch (cancelled: CancellationException) {
                    cancellation = cancelled
                    Result.Failure(NetError.SessionSuspended)
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    Result.Failure(NetError.TransportFailure("room close failed"))
                }
                val released = if (closed is Result.Success) {
                    try {
                        session.closeRuntimeAndScope()
                    } catch (cancelled: CancellationException) {
                        cancellation = cancellation ?: cancelled
                        Result.Failure(NetError.SessionSuspended)
                    }
                } else {
                    Result.Success(Unit)
                }
                val outcome = if (closed is Result.Failure) closed else released
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (closing === attempt) {
                            closing = null
                            if (closed is Result.Success) {
                                retainedRetryRoom = RetainedRetryRoom(session.route, session.room)
                                _state.value = ProcessMultiplayerState.Retryable(session.route, error)
                            } else {
                                _state.value = ProcessMultiplayerState.Active(session)
                            }
                        }
                    }
                    if (cancellation == null) {
                        result.complete(outcome)
                    } else {
                        result.cancel(cancellation)
                    }
                }
                cancellation?.let { throw it }
            }
            result
        }
        return completion.await()
    }

    /** Host start retry: terminate/close this room but retain the shell route. */
    suspend fun prepareHostRetry(
        session: ProcessMultiplayerSession,
        reason: SessionEndReason = SessionEndReason.Cancelled,
    ): Result<Unit, NetError> {
        require(session.route.role == MultiplayerSessionRole.Host)
        return closeActive(
            session = session,
            reason = reason,
            retryAfterClose = true,
        )
    }

    /** Explicit final Leave. A failed peer credential revocation keeps recovery state alive. */
    suspend fun finalLeave(
        session: ProcessMultiplayerSession,
        reason: SessionEndReason,
    ): Result<Unit, NetError> = closeActive(
        session = session,
        reason = reason,
        retryAfterClose = false,
    )

    /**
     * Final Leave while no physical room exists (for example after a failed
     * post-admission start or a cold process-resume failure). A cold resume has
     * no retained [LocalRoom], so its transport-owned credential is discarded
     * through the injected ownership-safe transaction.
     */
    suspend fun discardRetainedRoute(route: MultiplayerSessionRoute): Result<Unit, NetError> {
        val completion = mutex.withLock {
            val retained = retainedRetryRoom
            val coldResumeNeedsDiscard = retained == null &&
                (_state.value as? ProcessMultiplayerState.Failed)?.let { failed ->
                    failed.route == route &&
                        failed.retryMode == MultiplayerOpenMode.Resume &&
                        route.role == MultiplayerSessionRole.Peer
                } == true
            if (
                (retained == null && !coldResumeNeedsDiscard) ||
                (retained != null && retained.route != route)
            ) {
                if (_state.value.routeOrNull == route) _state.value = ProcessMultiplayerState.Idle
                return Result.Success(Unit)
            }
            closing?.let { attempt ->
                return@withLock if (attempt.route == route) {
                    attempt.completion
                } else {
                    completed(Result.Failure(NetError.CommandInFlight))
                }
            }
            val result = CompletableDeferred<Result<Unit, NetError>>()
            val attempt = ClosingAttempt(
                route = route,
                session = null,
                finalExit = true,
                completion = result,
            )
            closing = attempt
            _state.value = ProcessMultiplayerState.Closing(route)
            processScope.launch {
                var cancellation: CancellationException? = null
                val discarded = try {
                    retained?.room?.discardRejoinCapability()
                        ?: route.resumeSelection?.let { discardSelectedMembership(it) }
                        ?: discardResumableSession()
                } catch (cancelled: CancellationException) {
                    cancellation = cancelled
                    Result.Failure(NetError.SessionSuspended)
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    Result.Failure(NetError.TransportFailure("membership discard failed"))
                }
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (closing === attempt) {
                            closing = null
                            if (discarded is Result.Success) {
                                retainedRetryRoom = null
                                _state.value = ProcessMultiplayerState.Idle
                            } else {
                                _state.value = ProcessMultiplayerState.Failed(
                                    route = route,
                                    error = (discarded as Result.Failure).error,
                                    retryMode = MultiplayerOpenMode.Resume,
                                )
                            }
                        }
                    }
                    if (cancellation == null) {
                        result.complete(discarded)
                    } else {
                        result.cancel(cancellation)
                    }
                }
                cancellation?.let { throw it }
            }
            result
        }
        return completion.await()
    }

    /**
     * Shell-level final exit for a route in any ownership state. In-flight room
     * creation is cancelled and joined; active rooms use the role-appropriate
     * final transaction; retained credentials are explicitly discarded.
     */
    suspend fun leaveRoute(
        route: MultiplayerSessionRoute,
        reason: SessionEndReason,
    ): Result<Unit, NetError> {
        val snapshot = mutex.withLock {
            when (val current = _state.value) {
                ProcessMultiplayerState.Idle -> LeaveSnapshot.Idle
                is ProcessMultiplayerState.Active -> if (current.session.route == route) {
                    LeaveSnapshot.Active(current.session)
                } else {
                    LeaveSnapshot.Conflict
                }
                is ProcessMultiplayerState.Opening -> if (current.route == route) {
                    val result = startLeaveDuringOpeningLocked(route, current.mode)
                    LeaveSnapshot.Closing(result, finalExit = true)
                } else {
                    LeaveSnapshot.Conflict
                }
                is ProcessMultiplayerState.Closing -> if (current.route == route) {
                    LeaveSnapshot.Closing(
                        completion = closing?.completion,
                        finalExit = closing?.finalExit == true,
                    )
                } else {
                    LeaveSnapshot.Conflict
                }
                is ProcessMultiplayerState.Retryable -> if (current.route == route) {
                    LeaveSnapshot.Retained
                } else {
                    LeaveSnapshot.Conflict
                }
                is ProcessMultiplayerState.Failed -> if (current.route == route) {
                    LeaveSnapshot.Retained
                } else {
                    LeaveSnapshot.Conflict
                }
            }
        }
        return when (snapshot) {
            LeaveSnapshot.Idle -> Result.Success(Unit)
            LeaveSnapshot.Conflict -> Result.Failure(NetError.AlreadyConnected)
            is LeaveSnapshot.Active -> finalLeave(snapshot.session, reason)
            LeaveSnapshot.Retained -> discardRetainedRoute(route)
            is LeaveSnapshot.Closing -> {
                val result = snapshot.completion?.await()
                    ?: Result.Failure(NetError.CommandInFlight)
                if (result is Result.Success && !snapshot.finalExit) {
                    leaveRoute(route, reason)
                } else {
                    result
                }
            }
        }
    }

    /** Removes a failed route that never acquired or retained a room. */
    suspend fun abandonFailedRoute(route: MultiplayerSessionRoute): Result<Unit, NetError> {
        val retained = mutex.withLock {
            val active = (_state.value as? ProcessMultiplayerState.Active)?.session
            if (active != null) return Result.Failure(NetError.AlreadyConnected)
            val current = _state.value.routeOrNull
            if (current != null && current != route) return Result.Failure(NetError.AlreadyConnected)
            retainedRetryRoom
        }
        return if (retained != null) {
            discardRetainedRoute(route)
        } else {
            mutex.withLock {
                if (_state.value.routeOrNull == route) _state.value = ProcessMultiplayerState.Idle
            }
            Result.Success(Unit)
        }
    }

    private fun startLeaveDuringOpeningLocked(
        route: MultiplayerSessionRoute,
        mode: MultiplayerOpenMode,
    ): CompletableDeferred<Result<Unit, NetError>> {
        val attempt = opening
        opening = null
        val retained = retainedRetryRoom?.takeIf { it.route == route }
        val needsCredentialDiscard = retained != null ||
            (mode == MultiplayerOpenMode.Resume && route.role == MultiplayerSessionRole.Peer)
        val result = CompletableDeferred<Result<Unit, NetError>>()
        val closeAttempt = ClosingAttempt(
            route = route,
            session = null,
            finalExit = true,
            completion = result,
        )
        closing = closeAttempt
        _state.value = ProcessMultiplayerState.Closing(route)
        processScope.launch {
            attempt?.completion?.cancel()
            val cleanup = withContext(NonCancellable) {
                attempt?.job?.cancelAndJoin()
                attempt?.cleanupCompletion?.await() ?: Result.Success(Unit)
            }
            var cancellation: CancellationException? = null
            val discarded = if (needsCredentialDiscard) {
                try {
                    retained?.room?.discardRejoinCapability()
                        ?: route.resumeSelection?.let { discardSelectedMembership(it) }
                        ?: discardResumableSession()
                } catch (cancelled: CancellationException) {
                    cancellation = cancelled
                    Result.Failure(NetError.SessionSuspended)
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    Result.Failure(NetError.TransportFailure("membership discard failed"))
                }
            } else {
                Result.Success(Unit)
            }
            val outcome = if (discarded is Result.Failure) discarded else cleanup
            withContext(NonCancellable) {
                mutex.withLock {
                    if (closing !== closeAttempt) return@withLock
                    closing = null
                    if (discarded is Result.Success) {
                        clearRetainedRetryRoomLocked(route)
                        _state.value = ProcessMultiplayerState.Idle
                    } else {
                        _state.value = ProcessMultiplayerState.Failed(
                            route = route,
                            error = (discarded as Result.Failure).error,
                            retryMode = MultiplayerOpenMode.Resume,
                        )
                    }
                }
                if (cancellation == null) {
                    result.complete(outcome)
                } else {
                    result.cancel(cancellation)
                }
            }
            cancellation?.let { throw it }
        }
        return result
    }

    private fun clearRetainedRetryRoomLocked(route: MultiplayerSessionRoute) {
        if (retainedRetryRoom?.route == route) retainedRetryRoom = null
    }

    private suspend fun closeActive(
        session: ProcessMultiplayerSession,
        reason: SessionEndReason,
        retryAfterClose: Boolean,
    ): Result<Unit, NetError> {
        val completion = mutex.withLock {
            closing?.let { attempt ->
                return@withLock if (attempt.session === session) {
                    attempt.completion
                } else {
                    completed(Result.Failure(NetError.CommandInFlight))
                }
            }
            val active = (_state.value as? ProcessMultiplayerState.Active)?.session
            if (active !== session) return Result.Failure(NetError.NotConnected)

            val result = CompletableDeferred<Result<Unit, NetError>>()
            val attempt = ClosingAttempt(
                route = session.route,
                session = session,
                finalExit = !retryAfterClose,
                completion = result,
            )
            closing = attempt
            _state.value = ProcessMultiplayerState.Closing(session.route)
            processScope.launch {
                var cancellation: CancellationException? = null
                val closed = try {
                    withContext(NonCancellable) {
                        closePhysicalSession(session, reason)
                    }
                } catch (cancelled: CancellationException) {
                    cancellation = cancelled
                    Result.Failure(NetError.SessionSuspended)
                }
                val shouldRelease =
                    closed is Result.Success || session.route.role == MultiplayerSessionRole.Host
                val released = if (shouldRelease) {
                    try {
                        session.closeRuntimeAndScope()
                    } catch (cancelled: CancellationException) {
                        cancellation = cancellation ?: cancelled
                        Result.Failure(NetError.SessionSuspended)
                    }
                } else {
                    Result.Success(Unit)
                }
                val outcome = if (closed is Result.Failure) closed else released
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (closing === attempt) {
                            closing = null
                            if (shouldRelease) {
                                _state.value = if (retryAfterClose) {
                                    ProcessMultiplayerState.Retryable(session.route, null)
                                } else {
                                    ProcessMultiplayerState.Idle
                                }
                            } else {
                                _state.value = ProcessMultiplayerState.Active(session)
                            }
                        }
                    }
                    if (cancellation == null) {
                        result.complete(outcome)
                    } else {
                        result.cancel(cancellation)
                    }
                }
                cancellation?.let { throw it }
            }
            result
        }
        return completion.await()
    }

    private suspend fun closePhysicalSession(
        session: ProcessMultiplayerSession,
        reason: SessionEndReason,
    ): Result<Unit, NetError> {
        return if (session.route.role == MultiplayerSessionRole.Peer) {
            try {
                session.room.finalLeave()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                Result.Failure(NetError.TransportFailure("final leave failed"))
            }
        } else {
            var failure: NetError? = null
            var cancellation: CancellationException? = null
            try {
                session.runtime.value?.terminate(reason)
            } catch (cancelled: CancellationException) {
                cancellation = cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                failure = NetError.TransportFailure("session termination failed")
            }
            try {
                session.room.leave()
            } catch (cancelled: CancellationException) {
                if (cancellation == null) cancellation = cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                if (failure == null) failure = NetError.TransportFailure("room close failed")
            }
            cancellation?.let { throw it }
            failure?.let { Result.Failure(it) } ?: Result.Success(Unit)
        }
    }

    private fun nextOpenMode(route: MultiplayerSessionRoute): MultiplayerOpenMode = when {
        route.role == MultiplayerSessionRole.Host -> MultiplayerOpenMode.Host
        retainedRetryRoom?.route == route -> MultiplayerOpenMode.Resume
        route.resumeExistingSession -> MultiplayerOpenMode.Resume
        else -> MultiplayerOpenMode.Join
    }

    private fun startOpeningLocked(
        route: MultiplayerSessionRoute,
        hostSeed: Long?,
        mode: MultiplayerOpenMode,
        openRoom: suspend (MultiplayerOpenMode) -> Result<LocalRoom, NetError>,
    ): CompletableDeferred<Result<ProcessMultiplayerSession, NetError>> {
        val completion = CompletableDeferred<Result<ProcessMultiplayerSession, NetError>>()
        val attempt = OpeningAttempt(route, mode, completion)
        opening = attempt
        _state.value = ProcessMultiplayerState.Opening(route, mode)
        attempt.job = processScope.launch {
            var opened: Result<LocalRoom, NetError>? = null
            var orphanCleanupAttempted = false
            var cleanupResult: Result<Unit, NetError> = Result.Success(Unit)
            try {
                opened = try {
                    openRoom(mode)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    Result.Failure(NetError.TransportFailure("room creation failed"))
                }

                var orphan: LocalRoom? = null
                mutex.withLock {
                    if (opening !== attempt) {
                        orphan = (opened as? Result.Success)?.data
                    } else {
                        opening = null
                        when (val result = checkNotNull(opened)) {
                            is Result.Success -> {
                                retainedRetryRoom = null
                                val session = ProcessMultiplayerSession(
                                    route = route,
                                    room = result.data,
                                    hostSeed = hostSeed,
                                    parentScope = processScope,
                                )
                                _state.value = ProcessMultiplayerState.Active(session)
                                session.watchForLifecycleExpiry {
                                    handleLifecycleExpiry(session)
                                }
                                completion.complete(Result.Success(session))
                            }

                            is Result.Failure -> {
                                _state.value = ProcessMultiplayerState.Failed(route, result.error, mode)
                                completion.complete(Result.Failure(result.error))
                            }
                        }
                    }
                }
                orphan?.let { room ->
                    orphanCleanupAttempted = true
                    cleanupResult = Result.Failure(NetError.SessionSuspended)
                    cleanupResult = closeOrphanRoom(room)
                }
            } catch (cancelled: CancellationException) {
                val orphan = (opened as? Result.Success)?.data
                if (orphan != null && !orphanCleanupAttempted) {
                    orphanCleanupAttempted = true
                    cleanupResult = Result.Failure(NetError.SessionSuspended)
                    cleanupResult = closeOrphanRoom(orphan)
                }
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (opening === attempt) {
                            opening = null
                            _state.value = ProcessMultiplayerState.Idle
                        }
                    }
                    completion.cancel(cancelled)
                }
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                val failure = Result.Failure(NetError.TransportFailure("room creation failed"))
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (opening === attempt) {
                            opening = null
                            _state.value = ProcessMultiplayerState.Failed(
                                route,
                                failure.error,
                                mode,
                            )
                        }
                    }
                    completion.complete(failure)
                }
            } finally {
                attempt.cleanupCompletion.complete(cleanupResult)
            }
        }.also { job ->
            // A DEFAULT launch may be cancelled before its body starts, in
            // which case its finally block is never entered. Leave must still
            // have a terminal cleanup result to await.
            job.invokeOnCompletion {
                attempt.cleanupCompletion.complete(Result.Success(Unit))
            }
        }
        return completion
    }

    private suspend fun closeOrphanRoom(room: LocalRoom): Result<Unit, NetError> =
        withContext(NonCancellable) {
            try {
                room.leave()
                Result.Success(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                Result.Failure(NetError.TransportFailure("orphan room close failed"))
            }
        }

    /** Claims and terminates only the exact active room that emitted expiry. */
    private suspend fun handleLifecycleExpiry(session: ProcessMultiplayerSession) {
        val attempt = mutex.withLock {
            val active = (_state.value as? ProcessMultiplayerState.Active)?.session
            if (active !== session || closing != null) return
            val completion = CompletableDeferred<Result<Unit, NetError>>()
            ClosingAttempt(
                route = session.route,
                session = session,
                finalExit = false,
                completion = completion,
            ).also { claimed ->
                closing = claimed
                _state.value = ProcessMultiplayerState.Closing(session.route)
            }
        }
        var cancellation: CancellationException? = null
        val released = try {
            session.closeRuntimeAndScope()
        } catch (cancelled: CancellationException) {
            cancellation = cancelled
            Result.Failure(NetError.SessionSuspended)
        }
        withContext(NonCancellable) {
            mutex.withLock {
                if (closing === attempt) {
                    closing = null
                    retainedRetryRoom = null
                    _state.value = ProcessMultiplayerState.Failed(
                        route = session.route,
                        error = (released as? Result.Failure)?.error ?: NetError.RejoinExpired,
                        retryMode = MultiplayerOpenMode.Resume,
                    )
                }
            }
            if (cancellation == null) {
                attempt.completion.complete(released)
            } else {
                attempt.completion.cancel(cancellation)
            }
        }
        cancellation?.let { throw it }
    }

    private class OpeningAttempt(
        val route: MultiplayerSessionRoute,
        val mode: MultiplayerOpenMode,
        val completion: CompletableDeferred<Result<ProcessMultiplayerSession, NetError>>,
    ) {
        var job: Job? = null
        val cleanupCompletion = CompletableDeferred<Result<Unit, NetError>>()
    }

    private data class ClosingAttempt(
        val route: MultiplayerSessionRoute,
        val session: ProcessMultiplayerSession?,
        val finalExit: Boolean,
        val completion: CompletableDeferred<Result<Unit, NetError>>,
    )

    private data class RetainedRetryRoom(
        val route: MultiplayerSessionRoute,
        val room: LocalRoom,
    )

    private sealed interface LeaveSnapshot {
        data object Idle : LeaveSnapshot
        data object Conflict : LeaveSnapshot
        data class Active(val session: ProcessMultiplayerSession) : LeaveSnapshot
        data class Closing(
            val completion: CompletableDeferred<Result<Unit, NetError>>?,
            val finalExit: Boolean,
        ) : LeaveSnapshot
        data object Retained : LeaveSnapshot
    }
}

private fun <T> completed(value: T): CompletableDeferred<T> =
    CompletableDeferred<T>().also { it.complete(value) }
